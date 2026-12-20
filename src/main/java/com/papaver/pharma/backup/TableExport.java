package com.papaver.pharma.backup;

import com.healthmarketscience.jackcess.ColumnBuilder;
import com.healthmarketscience.jackcess.DataType;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.IndexBuilder;
import com.healthmarketscience.jackcess.Table;
import com.healthmarketscience.jackcess.TableBuilder;
import com.papaver.pharma.config.DatabaseConfig;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports pour travailler les donnees ailleurs : classeur Excel (une feuille par table)
 * et base Access. Les mots de passe et les photos n'y figurent pas.
 */
public final class TableExport {
    private static final Set<String> SKIPPED_TABLES = Set.of("medication_images");
    private static final Set<String> SKIPPED_COLUMNS = Set.of("password_hash");
    private static final int EXCEL_CELL_MAX = 32_000;

    private record Column(int index, String name, int type, int size, int scale) {
        boolean isInteger() {
            return type == Types.TINYINT || type == Types.SMALLINT || type == Types.INTEGER || type == Types.BIGINT;
        }

        boolean isDecimal() {
            return type == Types.DECIMAL || type == Types.NUMERIC || type == Types.DOUBLE || type == Types.FLOAT || type == Types.REAL;
        }

        boolean isDate() {
            return type == Types.DATE || type == Types.TIMESTAMP;
        }
    }

    private TableExport() {
    }

    private static List<String> tables(Connection conn) throws SQLException {
        return DatabaseBackup.tables(conn).stream().filter(t -> !SKIPPED_TABLES.contains(t)).toList();
    }

    private static List<Column> columns(ResultSetMetaData meta) throws SQLException {
        List<Column> list = new ArrayList<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            if (!SKIPPED_COLUMNS.contains(meta.getColumnName(i))) {
                list.add(new Column(i, meta.getColumnName(i), meta.getColumnType(i), meta.getPrecision(i), meta.getScale(i)));
            }
        }
        return list;
    }

    private static Connection open() throws SQLException {
        Connection conn = DatabaseConfig.openDirect(DatabaseConfig.loadSettings().getDatabase());
        DatabaseBackup.beginSnapshot(conn);
        try (Statement st = conn.createStatement()) {
            st.execute("SET SESSION time_zone = SYSTEM"); // heures locales, lisibles par l'utilisateur
        }
        return conn;
    }

    // ------------------------------------------------------------------ Excel

    public static void exportExcel(Path target) throws SQLException, IOException {
        DatabaseBackup.writeAtomically(target, tmp -> {
            try (Connection conn = open(); ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(tmp))) {
                List<String> tables = tables(conn);
                Writer out = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
                String head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
                String main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
                String rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
                String pkg = "http://schemas.openxmlformats.org/package/2006/";
                String mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.";

                StringBuilder types = new StringBuilder(head + "<Types xmlns=\"" + pkg + "content-types\">"
                        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + mime + "sheet.main+xml\"/>"
                        + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + mime + "styles+xml\"/>");
                StringBuilder sheets = new StringBuilder();
                StringBuilder rels = new StringBuilder();
                for (int i = 1; i <= tables.size(); i++) {
                    types.append("<Override PartName=\"/xl/worksheets/sheet").append(i).append(".xml\" ContentType=\"")
                            .append(mime).append("worksheet+xml\"/>");
                    String name = tables.get(i - 1);
                    sheets.append("<sheet name=\"").append(xml(name.substring(0, Math.min(31, name.length()))))
                            .append("\" sheetId=\"").append(i).append("\" r:id=\"rId").append(i).append("\"/>");
                    rels.append("<Relationship Id=\"rId").append(i).append("\" Type=\"").append(rel)
                            .append("/worksheet\" Target=\"worksheets/sheet").append(i).append(".xml\"/>");
                }
                entry(zip, out, "[Content_Types].xml", types + "</Types>");
                entry(zip, out, "_rels/.rels", head + "<Relationships xmlns=\"" + pkg + "relationships\"><Relationship Id=\"rId1\" Type=\""
                        + rel + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
                entry(zip, out, "xl/workbook.xml", head + "<workbook xmlns=\"" + main + "\" xmlns:r=\"" + rel + "\"><sheets>"
                        + sheets + "</sheets></workbook>");
                entry(zip, out, "xl/_rels/workbook.xml.rels", head + "<Relationships xmlns=\"" + pkg + "relationships\">" + rels
                        + "<Relationship Id=\"rIdStyles\" Type=\"" + rel + "/styles\" Target=\"styles.xml\"/></Relationships>");
                entry(zip, out, "xl/styles.xml", head + "<styleSheet xmlns=\"" + main + "\">"
                        + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                        + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                        + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                        + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                        + "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                        + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/></cellXfs></styleSheet>");
                for (int i = 0; i < tables.size(); i++) {
                    zip.putNextEntry(new ZipEntry("xl/worksheets/sheet" + (i + 1) + ".xml"));
                    out.write(head + "<worksheet xmlns=\"" + main + "\">");
                    writeSheet(conn, tables.get(i), out);
                    out.write("</worksheet>");
                    out.flush();
                    zip.closeEntry();
                }
            }
        });
    }

    private static void entry(ZipOutputStream zip, Writer out, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        out.write(content);
        out.flush();
        zip.closeEntry();
    }

    private static void writeSheet(Connection conn, String table, Writer out) throws SQLException, IOException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM `" + table + "`")) {
            List<Column> columns = columns(rs.getMetaData());
            out.write("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>"
                    + "</sheetView></sheetViews><cols><col min=\"1\" max=\"" + columns.size() + "\" width=\"20\" customWidth=\"1\"/></cols><sheetData><row>");
            for (Column c : columns) {
                out.write("<c t=\"inlineStr\" s=\"1\"><is><t>" + xml(c.name) + "</t></is></c>");
            }
            out.write("</row>");
            while (rs.next()) {
                out.write("<row>");
                for (Column c : columns) {
                    String v = rs.getString(c.index);
                    if (v == null) {
                        out.write("<c/>");
                    } else if (c.isInteger() || c.isDecimal()) {
                        out.write("<c><v>" + v + "</v></c>");
                    } else {
                        out.write("<c t=\"inlineStr\"><is><t xml:space=\"preserve\">"
                                + xml(v.substring(0, Math.min(EXCEL_CELL_MAX, v.length()))) + "</t></is></c>");
                    }
                }
                out.write("</row>");
            }
            out.write("</sheetData>");
        }
    }

    private static String xml(String s) {
        return s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", "")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ------------------------------------------------------------------ Access

    public static void exportAccess(Path target) throws SQLException, IOException {
        DatabaseBackup.writeAtomically(target, tmp -> {
            try (Connection conn = open(); Database db = DatabaseBuilder.create(Database.FileFormat.V2010, tmp.toFile())) {
                for (String name : tables(conn)) {
                    try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM `" + name + "`")) {
                        List<Column> columns = columns(rs.getMetaData());
                        Table table = createTable(conn, db, name, columns);
                        List<Object[]> rows = new ArrayList<>();
                        while (rs.next()) {
                            Object[] row = new Object[columns.size()];
                            for (int i = 0; i < row.length; i++) {
                                row[i] = value(rs, columns.get(i));
                            }
                            rows.add(row);
                            if (rows.size() == 500) {
                                table.addRows(rows);
                                rows.clear();
                            }
                        }
                        table.addRows(rows);
                    }
                }
            }
        });
    }

    private static Table createTable(Connection conn, Database db, String name, List<Column> columns) throws SQLException, IOException {
        TableBuilder builder = new TableBuilder(name);
        for (Column c : columns) {
            ColumnBuilder col = new ColumnBuilder(c.name);
            if (c.isInteger()) {
                col.setType(DataType.LONG);
            } else if (c.type == Types.DECIMAL || c.type == Types.NUMERIC) {
                col.setType(DataType.NUMERIC).setPrecision(Math.min(28, c.size)).setScale(c.scale);
            } else if (c.isDecimal()) {
                col.setType(DataType.DOUBLE);
            } else if (c.isDate()) {
                col.setType(DataType.SHORT_DATE_TIME);
            } else if (c.size > 0 && c.size <= 255) {
                col.setType(DataType.TEXT).setLengthInUnits(255);
            } else {
                col.setType(DataType.MEMO);
            }
            builder.addColumn(col);
        }
        List<String> key = new ArrayList<>();
        try (ResultSet rs = conn.getMetaData().getPrimaryKeys(conn.getCatalog(), null, name)) {
            while (rs.next()) {
                key.add(rs.getString("COLUMN_NAME"));
            }
        }
        if (!key.isEmpty()) {
            builder.addIndex(new IndexBuilder(IndexBuilder.PRIMARY_KEY_NAME).addColumns(key.toArray(new String[0])).setPrimaryKey());
        }
        return builder.toTable(db);
    }

    private static Object value(ResultSet rs, Column c) throws SQLException {
        if (c.isInteger()) {
            long v = rs.getLong(c.index);
            return rs.wasNull() ? null : v;
        }
        if (c.isDecimal()) {
            return rs.getBigDecimal(c.index);
        }
        if (c.isDate()) {
            String s = rs.getString(c.index);
            return s == null ? null : LocalDateTime.parse(s.length() == 10 ? s + "T00:00:00" : s.replace(' ', 'T'));
        }
        return rs.getString(c.index);
    }
}
