package com.papaver.pharma.backup;

import com.papaver.pharma.config.DatabaseConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Sauvegarde complete de la base en .sql, et remplacement de la base par un fichier .sql.
 *
 * <p>L'import est d'abord joue dans une base provisoire : un fichier illisible ou etranger a
 * Papaver-Pharma est refuse sans que la base en service soit touchee. La base en service est
 * ensuite sauvegardee, puis remplacee ; en cas d'echec, cette sauvegarde est remise en place.</p>
 */
public final class DatabaseBackup {
    private static final Logger LOG = LoggerFactory.getLogger(DatabaseBackup.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Set<String> REQUIRED_TABLES = Set.of(
            "users", "medications", "stock_batches", "sales", "sale_items", "currencies", "pharmacy_settings");
    private static final int INSERT_MAX_CHARS = 500_000;

    private static final String TABLE_NAME = "(?:`[^`]+`|\\w+)(?!\\s*\\.)";
    private static final Pattern ALLOWED = Pattern.compile("(?is)^(?:"
            + "DROP\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?" + TABLE_NAME + "\\s*$"
            + "|CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?" + TABLE_NAME + "\\s*\\(.*"
            + "|INSERT\\s+(?:IGNORE\\s+)?INTO\\s+" + TABLE_NAME + "\\s*[(V].*"
            + "|ALTER\\s+TABLE\\s+" + TABLE_NAME + "\\s+(?:ADD|MODIFY)\\s.*"
            + "|SET\\s+(?:NAMES|SQL_MODE|TIME_ZONE|FOREIGN_KEY_CHECKS|UNIQUE_CHECKS|character_set_client)\\b.*)");
    /** Instructions courantes de mysqldump / phpMyAdmin, sans effet utile ici. */
    private static final Pattern IGNORED = Pattern.compile("(?is)^(?:"
            + "/\\*!.*|CREATE\\s+DATABASE\\b.*|USE\\s.*|LOCK\\s+TABLES\\b.*|UNLOCK\\s+TABLES\\s*"
            + "|START\\s+TRANSACTION\\s*|COMMIT\\s*|SET\\s+(?:@|AUTOCOMMIT).*)");

    private DatabaseBackup() {
    }

    // ------------------------------------------------------------------ export .sql

    public static void exportSql(Path target) throws SQLException, IOException {
        writeAtomically(target, tmp -> {
            try (Connection conn = DatabaseConfig.openDirect(DatabaseConfig.loadSettings().getDatabase());
                 BufferedWriter out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                beginSnapshot(conn);
                out.write("-- Papaver-Pharma : sauvegarde complete du "
                        + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) + "\n"
                        + "-- Ce fichier contient des donnees de patients : conservez-le en lieu sur.\n"
                        + "SET NAMES utf8mb4;\nSET TIME_ZONE = '+00:00';\nSET SQL_MODE = 'NO_AUTO_VALUE_ON_ZERO';\n"
                        + "SET FOREIGN_KEY_CHECKS = 0;\n");
                for (String table : tables(conn)) {
                    exportTable(conn, table, out);
                }
                out.write("\nSET FOREIGN_KEY_CHECKS = 1;\n");
            }
        });
    }

    private static void exportTable(Connection conn, String table, Writer out) throws SQLException, IOException {
        String name = "`" + table + "`";
        out.write("\nDROP TABLE IF EXISTS " + name + ";\n");
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SHOW CREATE TABLE " + name)) {
            rs.next();
            out.write(rs.getString(2) + ";\n");
        }
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM " + name)) {
            ResultSetMetaData meta = rs.getMetaData();
            List<String> columns = new ArrayList<>();
            for (int c = 1; c <= meta.getColumnCount(); c++) {
                columns.add("`" + meta.getColumnName(c) + "`");
            }
            String head = "INSERT INTO " + name + " (" + String.join(", ", columns) + ") VALUES\n";
            StringBuilder sql = new StringBuilder();
            while (rs.next()) {
                sql.append(sql.isEmpty() ? head : ",\n").append('(');
                for (int c = 1; c <= columns.size(); c++) {
                    sql.append(c > 1 ? ", " : "").append(literal(rs, c, meta.getColumnType(c)));
                }
                sql.append(')');
                if (sql.length() > INSERT_MAX_CHARS) {
                    out.append(sql).append(";\n");
                    sql.setLength(0);
                }
            }
            if (!sql.isEmpty()) {
                out.append(sql).append(";\n");
            }
        }
    }

    private static String literal(ResultSet rs, int column, int type) throws SQLException {
        switch (type) {
            case Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB, Types.BIT -> {
                byte[] b = rs.getBytes(column);
                return b == null ? "NULL" : b.length == 0 ? "''" : "0x" + HexFormat.of().formatHex(b);
            }
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT, Types.DECIMAL, Types.NUMERIC,
                 Types.FLOAT, Types.REAL, Types.DOUBLE -> {
                String n = rs.getString(column);
                return n == null ? "NULL" : n;
            }
            default -> {
                String s = rs.getString(column);
                return s == null ? "NULL" : quote(s);
            }
        }
    }

    static String quote(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "''").replace("\n", "\\n").replace("\r", "\\r")
                .replace("\0", "\\0").replace("\u001A", "\\Z") + "'";
    }

    /** Toutes les tables sont lues au meme instant, meme si des ventes sont en cours. */
    static void beginSnapshot(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("SET SESSION time_zone = '+00:00'");
            st.execute("SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ");
            st.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY");
        }
    }

    static List<String> tables(Connection conn) throws SQLException {
        List<String> names = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SHOW FULL TABLES WHERE Table_type = 'BASE TABLE'")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    // ------------------------------------------------------------------ import .sql

    /**
     * Remplace toutes les donnees par celles du fichier.
     * @return la sauvegarde automatique de l'ancienne base
     */
    public static Path importSql(Path source) throws SQLException, IOException {
        List<String> statements = checkedStatements(Files.readString(source, StandardCharsets.UTF_8));
        rehearse(statements);

        Path safety = DatabaseConfig.getAppDir().resolve("sauvegardes")
                .resolve("avant-import-" + LocalDateTime.now().format(STAMP) + ".sql");
        Files.createDirectories(safety.getParent());
        exportSql(safety);

        String database = DatabaseConfig.loadSettings().getDatabase();
        DatabaseConfig.close();
        try {
            replaceContent(database, statements);
            DatabaseConfig.initializeSchemaAndSeed(); // met a niveau une sauvegarde plus ancienne
        } catch (SQLException e) {
            LOG.error("Import interrompu, remise en place de {}", safety, e);
            DatabaseConfig.close();
            replaceContent(database, checkedStatements(Files.readString(safety, StandardCharsets.UTF_8)));
            throw new SQLException("L'import a échoué, vos données d'avant ont été remises en place. Détail : "
                    + e.getMessage(), e);
        }
        LOG.info("Base remplacee par {} (ancienne base : {})", source, safety);
        return safety;
    }

    /** Joue le fichier dans une base provisoire et verifie que c'est bien une base Papaver-Pharma utilisable. */
    private static void rehearse(List<String> statements) throws SQLException {
        String staging = "papaver_import_" + LocalDateTime.now().format(STAMP).replace('-', '_');
        try (Connection conn = DatabaseConfig.openDirect(staging); Statement st = conn.createStatement()) {
            try {
                for (String sql : statements) {
                    st.execute(sql);
                }
                if (!tables(conn).containsAll(REQUIRED_TABLES)) {
                    throw new SQLException("Ce fichier n'est pas une sauvegarde de Papaver-Pharma.");
                }
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND active = 1")) {
                    rs.next();
                    if (rs.getInt(1) == 0) {
                        throw new SQLException("Cette base n'a aucun administrateur actif : personne ne pourrait la gérer.");
                    }
                }
            } finally {
                st.execute("DROP DATABASE `" + staging + "`");
            }
        }
    }

    private static void replaceContent(String database, List<String> statements) throws SQLException {
        try (Connection conn = DatabaseConfig.openDirect(database); Statement st = conn.createStatement()) {
            st.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String table : tables(conn)) {
                st.execute("DROP TABLE `" + table + "`");
            }
            for (String sql : statements) {
                st.execute(sql);
            }
        }
    }

    /** Decoupe le fichier et n'accepte que ce qui cree ou remplit des tables. */
    static List<String> checkedStatements(String script) throws SQLException {
        List<String> accepted = new ArrayList<>();
        for (String sql : split(script)) {
            if (ALLOWED.matcher(sql).matches()) {
                accepted.add(sql);
            } else if (!IGNORED.matcher(sql).matches()) {
                throw new SQLException("Instruction non autorisée dans ce fichier : "
                        + sql.substring(0, Math.min(80, sql.length())).replace('\n', ' '));
            }
        }
        if (accepted.isEmpty()) {
            throw new SQLException("Ce fichier ne contient aucune donnée SQL.");
        }
        return accepted;
    }

    /** Coupe sur les points-virgules, sauf dans les textes et les commentaires. */
    static List<String> split(String script) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int n = script.length();
        int i = script.startsWith("\uFEFF") ? 1 : 0;
        while (i < n) {
            char c = script.charAt(i);
            char next = i + 1 < n ? script.charAt(i + 1) : '\0';
            if (c == '\'' || c == '"' || c == '`') {
                int end = i + 1;
                while (end < n && script.charAt(end) != c) {
                    end += script.charAt(end) == '\\' && c != '`' ? 2 : 1;
                }
                end = Math.min(n, end + 1);
                cur.append(script, i, end);
                i = end;
            } else if (c == '#' || (c == '-' && next == '-' && (i + 2 >= n || Character.isWhitespace(script.charAt(i + 2))))) {
                int end = script.indexOf('\n', i);
                i = end < 0 ? n : end;
            } else if (c == '/' && next == '*') {
                int end = script.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                if (i + 2 < n && script.charAt(i + 2) == '!') {
                    cur.append(script, i, end);
                }
                i = end;
            } else if (c == ';') {
                addStatement(out, cur);
                i++;
            } else {
                cur.append(c);
                i++;
            }
        }
        addStatement(out, cur);
        return out;
    }

    private static void addStatement(List<String> out, StringBuilder cur) {
        String sql = cur.toString().trim();
        if (!sql.isEmpty()) {
            out.add(sql);
        }
        cur.setLength(0);
    }

    // ------------------------------------------------------------------ fichiers

    interface FileWriterTask {
        void write(Path tmp) throws SQLException, IOException;
    }

    /** Ecrit a cote puis renomme : un export interrompu n'ecrase jamais une bonne sauvegarde. */
    static void writeAtomically(Path target, FileWriterTask task) throws SQLException, IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".partiel");
        try {
            task.write(tmp);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
