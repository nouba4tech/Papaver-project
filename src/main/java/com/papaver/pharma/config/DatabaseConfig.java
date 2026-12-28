package com.papaver.pharma.config;

import com.papaver.pharma.service.StarterCatalog;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * Gestionnaire central de connexion MySQL (HikariCP) et d'initialisation du schéma.
 */
public final class DatabaseConfig {
    private static final Logger LOG = LoggerFactory.getLogger(DatabaseConfig.class);
    private static final Path APP_DIR = Path.of(System.getProperty("user.home"), ".papaver-pharma");
    private static final Path OVERRIDE_CONFIG_PATH = APP_DIR.resolve("db.properties");

    private static HikariDataSource dataSource;
    private static DbSettings currentSettings;

    private DatabaseConfig() {
    }

    public static class DbSettings {
        private String host = "127.0.0.1";
        private int port = 3306;
        private String database = "papaver_pharma";
        private String user = "root";
        private String password = "";
        private boolean autoInit = true;
        private boolean local;

        public String getHost() { return host; }
        public void setHost(String host) { this.host = host; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getDatabase() { return database; }
        public void setDatabase(String database) { this.database = database; }
        public String getUser() { return user; }
        public void setUser(String user) { this.user = user; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        /** Vrai si ce poste utilise la base livree avec l'application (voir LocalDatabase). */
        public boolean isLocal() { return local; }
        public void setLocal(boolean local) { this.local = local; }
        public boolean isAutoInit() { return autoInit; }
        public void setAutoInit(boolean autoInit) { this.autoInit = autoInit; }

        public String toJdbcUrl() {
            return toJdbcUrl(database);
        }

        String toJdbcUrl(String database) {
            return "jdbc:mysql://" + host + ":" + port + "/" + database
                    + "?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=UTF-8"
                    + "&allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=UTC";
        }
    }

    public static Path getAppDir() {
        return APP_DIR;
    }

    /** Vrai si une connexion a deja ete choisie sur ce poste (fichier ou variables d'environnement). */
    static boolean isConfigured() {
        return Files.exists(OVERRIDE_CONFIG_PATH)
                || System.getenv("PAPAVER_DB_HOST") != null || System.getenv("PAPAVER_DB_PORT") != null;
    }

    public static synchronized DbSettings loadSettings() {
        if (currentSettings != null) {
            return currentSettings;
        }
        Properties props = new Properties();
        try (InputStream in = DatabaseConfig.class.getResourceAsStream("/papaver.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException e) {
            LOG.warn("Impossible de charger papaver.properties par defaut", e);
        }

        if (Files.exists(OVERRIDE_CONFIG_PATH)) {
            try (InputStream in = Files.newInputStream(OVERRIDE_CONFIG_PATH)) {
                props.load(in);
            } catch (IOException e) {
                LOG.warn("Impossible de charger {}", OVERRIDE_CONFIG_PATH, e);
            }
        }

        DbSettings settings = new DbSettings();
        settings.setHost(envOrProp("PAPAVER_DB_HOST", props.getProperty("db.host", "127.0.0.1")));
        settings.setPort(Integer.parseInt(envOrProp("PAPAVER_DB_PORT", props.getProperty("db.port", "3306"))));
        settings.setDatabase(envOrProp("PAPAVER_DB_NAME", props.getProperty("db.name", "papaver_pharma")));
        settings.setUser(envOrProp("PAPAVER_DB_USER", props.getProperty("db.user", "root")));
        settings.setPassword(envOrProp("PAPAVER_DB_PASS", props.getProperty("db.password", "")));
        settings.setAutoInit(Boolean.parseBoolean(props.getProperty("db.autoInit", "true")));
        settings.setLocal(Boolean.parseBoolean(props.getProperty("db.local", "false")));
        currentSettings = settings;
        return settings;
    }

    public static synchronized void saveSettings(DbSettings settings) throws IOException {
        Files.createDirectories(APP_DIR);
        Properties props = new Properties();
        props.setProperty("db.host", settings.getHost());
        props.setProperty("db.port", String.valueOf(settings.getPort()));
        props.setProperty("db.name", settings.getDatabase());
        props.setProperty("db.user", settings.getUser());
        props.setProperty("db.password", settings.getPassword() != null ? settings.getPassword() : "");
        props.setProperty("db.autoInit", String.valueOf(settings.isAutoInit()));
        props.setProperty("db.local", String.valueOf(settings.isLocal()));
        try (OutputStream out = Files.newOutputStream(OVERRIDE_CONFIG_PATH)) {
            props.store(out, "IddoPharm MySQL configuration");
        }
        currentSettings = settings;
        reinitializePool();
    }

    public static synchronized void reinitializePool() {
        close();
        getDataSource();
    }

    public static synchronized HikariDataSource getDataSource() {
        if (dataSource == null || dataSource.isClosed()) {
            DbSettings settings = loadSettings();
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(settings.toJdbcUrl());
            config.setUsername(settings.getUser());
            config.setPassword(settings.getPassword());
            config.setMaximumPoolSize(10);
            config.setMinimumIdle(2);
            config.setConnectionTimeout(4000);
            config.setInitializationFailTimeout(-1);
            config.setPoolName("PapaverHikariPool");
            dataSource = new HikariDataSource(config);
        }
        return dataSource;
    }

    public static Connection getConnection() throws SQLException {
        if (AppSession.isForceOfflineMode()) {
            throw new SQLException("Mode hors-ligne active manuellement");
        }
        return getDataSource().getConnection();
    }

    /** Connexion hors du pool, vers une base donnee du meme serveur (sauvegarde et import). */
    public static Connection openDirect(String database) throws SQLException {
        DbSettings settings = loadSettings();
        return DriverManager.getConnection(settings.toJdbcUrl(database) + "&tinyInt1isBit=false",
                settings.getUser(), settings.getPassword());
    }

    public static boolean isDatabaseReachable() {
        if (AppSession.isForceOfflineMode()) {
            return false;
        }
        try (Connection conn = getDataSource().getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("SELECT 1");
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    public static void initializeSchemaAndSeed() throws SQLException {
        DbSettings settings = loadSettings();
        if (!settings.isAutoInit()) {
            return;
        }
        try (Connection conn = getDataSource().getConnection()) {
            executeSqlScript(conn, "/db/schema.sql");
            applyColumnMigrations(conn);
            boolean newDatabase = isEmpty(conn, "pharmacy_settings");
            executeSqlScript(conn, "/db/seed.sql");
            renameOldDefaults(conn);
            if (newDatabase) {
                // base neuve : on peut travailler tout de suite, les 100 produits sont deja la (sans stock)
                StarterCatalog.install();
            }
        }
    }

    private static boolean isEmpty(Connection conn, String table) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT 1 FROM " + table + " LIMIT 1")) {
            return !rs.next();
        }
    }

    /** L'application a change de nom : on remplace les valeurs d'origine, pas celles saisies par l'officine. */
    private static void renameOldDefaults(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("UPDATE pharmacy_settings SET pharmacy_name = 'IddoPharm' "
                    + "WHERE pharmacy_name = 'PHARMACIE PAPAVER - Dr NGUEYANOUBA K. IDDO'");
            st.executeUpdate("UPDATE pharmacy_settings SET tax_id = '' WHERE tax_id = 'Pharmacie Papaver'");
        }
    }

    /**
     * Ajoute les colonnes introduites apres la premiere version sur les bases deja installees
     * (CREATE TABLE IF NOT EXISTS ne modifie pas une table existante).
     */
    private static void applyColumnMigrations(Connection conn) throws SQLException {
        addColumnIfMissing(conn, "medications", "units_per_box", "INT NOT NULL DEFAULT 1");
        addColumnIfMissing(conn, "medications", "unit_selling_price_base", "DECIMAL(14, 2) NULL");
        addColumnIfMissing(conn, "sales", "cash_session_id", "BIGINT NULL");
        addColumnIfMissing(conn, "sales", "insurance_claim_id", "BIGINT NULL");
        addColumnIfMissing(conn, "sale_items", "sale_unit", "VARCHAR(10) NOT NULL DEFAULT 'BOITE'");
        addColumnIfMissing(conn, "sale_items", "sold_quantity", "INT NULL");
        addColumnIfMissing(conn, "sale_items", "cost_total_base", "DECIMAL(14, 2) NULL");
        addColumnIfMissing(conn, "pharmacy_settings", "stock_alert_threshold", "INT NOT NULL DEFAULT 5");
        addColumnIfMissing(conn, "medications", "zone_code", "VARCHAR(4) NULL");
        addColumnIfMissing(conn, "medications", "shelf_number", "INT NULL");
        addConsultationRoleIfMissing(conn);
    }

    private static void addConsultationRoleIfMissing(Connection conn) throws SQLException {
        String check = "SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'role'";
        try (Statement stmt = conn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery(check)) {
                if (!rs.next() || rs.getString(1).contains("'CONSULTATION'")) {
                    return;
                }
            }
            stmt.execute("ALTER TABLE users MODIFY COLUMN role "
                    + "ENUM('ADMIN', 'PHARMACIEN', 'CAISSIER', 'GESTIONNAIRE_STOCK', 'CONSULTATION') NOT NULL");
        }
        LOG.info("Migration: role CONSULTATION ajoute");
    }

    private static void addColumnIfMissing(Connection conn, String table, String column, String ddl) throws SQLException {
        String check = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(check)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) > 0) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + ddl);
        }
        LOG.info("Migration: colonne {}.{} ajoutee", table, column);
    }

    private static void executeSqlScript(Connection conn, String resourcePath) throws SQLException {
        String rawSql;
        try (InputStream in = DatabaseConfig.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new SQLException("Script SQL introuvable: " + resourcePath);
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                rawSql = reader.lines()
                        .filter(line -> !line.trim().startsWith("--"))
                        .collect(Collectors.joining("\n"));
            }
        } catch (IOException e) {
            throw new SQLException("Lecture script SQL impossible: " + resourcePath, e);
        }

        for (String statementSql : rawSql.split(";")) {
            String trimmed = statementSql.trim();
            if (!trimmed.isEmpty()) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(trimmed);
                }
            }
        }
    }

    private static String envOrProp(String envKey, String propVal) {
        String env = System.getenv(envKey);
        return (env != null && !env.isBlank()) ? env : propVal;
    }

    public static synchronized void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            dataSource = null;
        }
    }
}
