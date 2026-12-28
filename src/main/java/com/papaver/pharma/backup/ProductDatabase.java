package com.papaver.pharma.backup;

import com.papaver.pharma.config.DatabaseConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Base de produits a partager entre pharmacies : un fichier .zip contenant les produits, leurs photos et,
 * au choix, le stock. Contrairement a la sauvegarde complete, il ne contient ni patients, ni ventes, ni comptes.
 *
 * <p>L'import ajoute seulement : un produit deja present n'est jamais modifie, et le stock n'est pris que
 * pour un produit qui n'a encore aucun lot. Importer deux fois le meme fichier ne double donc rien.</p>
 */
public final class ProductDatabase {
    static final String PRODUCTS = "produits.csv";
    static final String STOCK = "stock.csv";
    private static final String PHOTOS = "photos/";
    private static final int MAX_ENTRY = 16 * 1024 * 1024;
    private static final long MAX_TOTAL = 300L * 1024 * 1024;

    private static final String[] COLUMNS = {"barcode", "commercial_name", "dci", "dosage", "form", "category",
            "therapeutic_class", "requires_prescription", "purchase_price_base", "selling_price_base",
            "min_stock_threshold", "units_per_box", "unit_selling_price_base", "zone_code", "shelf_number"};

    /** Ce qu'un import a reellement ajoute. */
    public record Report(int added, int alreadyThere, int lots, int photos) {
    }

    /** Import d'un tableur : ce qui a ete ajoute, et les lignes a completer a la main. */
    public record SheetReport(Report report, int withoutExpiry, int withoutPrice) {
    }

    private ProductDatabase() {
    }

    /**
     * Fichier Excel (.xlsx) ou CSV d'une pharmacie. Le stock n'est pris qu'avec une date de peremption :
     * on n'en invente pas. Les prix du fichier remplacent ceux d'un produit qui n'a encore aucun lot.
     */
    public static SheetReport importSpreadsheet(Path file) throws SQLException, IOException {
        Spreadsheet.Content sheet = Spreadsheet.products(file);
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Report report = add(conn, sheet.products(), sheet.lots(), Map.of(), true);
                conn.commit();
                return new SheetReport(report, sheet.withoutExpiry(), sheet.withoutPrice());
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw new SQLException("Import annulé, rien n'a été modifié : " + e.getMessage(), e);
            }
        }
    }

    public static void export(Path target, boolean withStock) throws SQLException, IOException {
        Path draft = Files.createTempFile(target.toAbsolutePath().getParent(), "produits", ".part");
        try {
            try (Connection conn = DatabaseConfig.getConnection();
                 ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(draft), StandardCharsets.UTF_8)) {
                List<String[]> rows = new ArrayList<>();
                List<Long> ids = new ArrayList<>();
                String[] header = new String[COLUMNS.length + 1];
                header[0] = "ref";
                System.arraycopy(COLUMNS, 0, header, 1, COLUMNS.length);
                rows.add(header);
                try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(
                        "SELECT id, " + String.join(", ", COLUMNS) + " FROM medications WHERE active = 1 ORDER BY commercial_name")) {
                    while (rs.next()) {
                        String[] row = new String[header.length];
                        ids.add(rs.getLong(1));
                        for (int i = 0; i < row.length; i++) {
                            String v = rs.getString(i + 1);
                            row[i] = v == null ? "" : v;
                        }
                        rows.add(row);
                    }
                }
                put(zip, PRODUCTS, Csv.write(rows).getBytes(StandardCharsets.UTF_8));

                try (PreparedStatement ps = conn.prepareStatement("SELECT image FROM medication_images WHERE medication_id = ?")) {
                    for (long id : ids) {
                        ps.setLong(1, id);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) {
                                put(zip, PHOTOS + id + ".jpg", rs.getBytes(1));
                            }
                        }
                    }
                }
                if (withStock) {
                    List<String[]> lots = new ArrayList<>();
                    lots.add(new String[]{"ref", "batch_number", "expiry_date", "quantity", "unit_cost_base"});
                    try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("""
                            SELECT b.medication_id, b.batch_number, b.expiry_date, b.quantity_remaining, b.unit_cost_base
                            FROM stock_batches b JOIN medications m ON m.id = b.medication_id
                            WHERE m.active = 1 AND b.quantity_remaining > 0 ORDER BY b.medication_id, b.expiry_date
                            """)) {
                        while (rs.next()) {
                            lots.add(new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)});
                        }
                    }
                    put(zip, STOCK, Csv.write(lots).getBytes(StandardCharsets.UTF_8));
                }
            }
            Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(draft);
        }
    }

    /** Fichier vide a remplir dans Excel, avec une ligne d'exemple. */
    public static void writeTemplate(Path target) throws IOException {
        Files.writeString(target, "\uFEFF" + Spreadsheet.TEMPLATE_HEADER + "\r\n"
                + "Exemple 500 mg;Paracetamol;500 mg;Comprimé;Douleurs et fièvre;;800;1250;24;31/12/2028;LOT-01\r\n",
                StandardCharsets.UTF_8);
    }

    /** Vrai si le fichier contient aussi du stock. */
    public static boolean hasStock(Path file) throws IOException {
        return read(file).containsKey(STOCK);
    }

    /** Ajoute les produits du fichier, tout ou rien. */
    public static Report importZip(Path file, boolean withStock) throws SQLException, IOException {
        Map<String, byte[]> entries = read(file);
        if (!entries.containsKey(PRODUCTS)) {
            throw new IOException("Ce fichier n'est pas une base de produits IddoPharm.");
        }
        List<Map<String, String>> products = Csv.records(text(entries.get(PRODUCTS)));
        Map<String, List<Map<String, String>>> lots = new HashMap<>();
        if (withStock && entries.containsKey(STOCK)) {
            for (Map<String, String> lot : Csv.records(text(entries.get(STOCK)))) {
                lots.computeIfAbsent(lot.get("ref"), k -> new ArrayList<>()).add(lot);
            }
        }
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Report report = add(conn, products, lots, entries, false);
                conn.commit();
                return report;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw new SQLException("Import annulé, rien n'a été modifié : " + e.getMessage(), e);
            }
        }
    }

    private static Report add(Connection conn, List<Map<String, String>> products,
                              Map<String, List<Map<String, String>>> lots, Map<String, byte[]> entries,
                              boolean updatePrices) throws SQLException {
        Map<String, Long> byBarcode = new HashMap<>();
        Map<String, Long> byName = new HashMap<>();
        Map<String, String> zones = new HashMap<>();
        Map<String, Long> byNameOnly = new HashMap<>();
        try (Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT id, barcode, commercial_name, dosage FROM medications")) {
                while (rs.next()) {
                    if (rs.getString(2) != null) {
                        byBarcode.put(rs.getString(2), rs.getLong(1));
                    }
                    byName.put(key(rs.getString(3), rs.getString(4)), rs.getLong(1));
                    byNameOnly.put(key(rs.getString(3), null), rs.getLong(1));
                }
            }
            try (ResultSet rs = st.executeQuery("SELECT code, name FROM storage_zones")) {
                while (rs.next()) {
                    zones.put(rs.getString(1), rs.getString(2));
                }
            }
        }
        int added = 0;
        int existing = 0;
        int lotCount = 0;
        int photos = 0;
        String insert = "INSERT INTO medications (" + String.join(", ", COLUMNS) + ") VALUES ("
                + "?, ".repeat(COLUMNS.length - 1) + "?)";
        for (Map<String, String> p : products) {
            String barcode = p.getOrDefault("barcode", "").trim();
            String name = p.getOrDefault("commercial_name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            Long id = barcode.isEmpty() ? null : byBarcode.get(barcode);
            if (id == null) {
                id = byName.get(key(name, p.get("dosage")));
            }
            if (id == null && p.getOrDefault("dosage", "").isBlank()) {
                id = byNameOnly.get(key(name, null));
            }
            if (id == null) {
                try (PreparedStatement ps = conn.prepareStatement(insert, Statement.RETURN_GENERATED_KEYS)) {
                    for (int i = 0; i < COLUMNS.length; i++) {
                        String v = p.getOrDefault(COLUMNS[i], "");
                        if (COLUMNS[i].equals("zone_code") && !zones.containsKey(v)) {
                            v = "";
                        }
                        if (v.isEmpty() && !COLUMNS[i].equals("dci")) {
                            ps.setNull(i + 1, Types.VARCHAR);
                        } else {
                            ps.setString(i + 1, v);
                        }
                    }
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getLong(1);
                    }
                }
                if (!barcode.isEmpty()) {
                    byBarcode.put(barcode, id);
                }
                byName.put(key(name, p.get("dosage")), id);
                byNameOnly.put(key(name, null), id);
                added++;
            } else {
                existing++;
                if (updatePrices) {
                    setPrices(conn, id, p);
                }
            }
            byte[] photo = entries.get(PHOTOS + p.get("ref") + ".jpg");
            if (photo != null) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT IGNORE INTO medication_images (medication_id, image) VALUES (?, ?)")) {
                    ps.setLong(1, id);
                    ps.setBytes(2, photo);
                    photos += ps.executeUpdate();
                }
            }
            List<Map<String, String>> productLots = lots.get(p.get("ref"));
            if (productLots != null && canReceive(conn, id, p.get("units_per_box"))) {
                lotCount += addLots(conn, id, productLots);
            }
        }
        return new Report(added, existing, lotCount, photos);
    }

    private static void setPrices(Connection conn, long id, Map<String, String> p) throws SQLException {
        for (String column : new String[]{"selling_price_base", "purchase_price_base"}) {
            String value = p.getOrDefault(column, "");
            if (value.isEmpty() || new BigDecimal(value).signum() <= 0) {
                continue;
            }
            try (PreparedStatement ps = conn.prepareStatement("UPDATE medications SET " + column + " = ? WHERE id = ? "
                    + "AND NOT EXISTS (SELECT 1 FROM stock_batches b WHERE b.medication_id = medications.id)")) {
                ps.setBigDecimal(1, new BigDecimal(value));
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        }
    }

    /** Stock seulement pour un produit sans aucun lot, et avec le meme nombre d'unites par boite. */
    private static boolean canReceive(Connection conn, long id, String unitsPerBox) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT m.units_per_box, (SELECT COUNT(*) FROM stock_batches b WHERE b.medication_id = m.id)
                FROM medications m WHERE m.id = ?
                """)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(2) == 0 && String.valueOf(rs.getInt(1)).equals(unitsPerBox);
            }
        }
    }

    /** Les lots recus sont a verifier : personne ne les a encore controles dans cette officine. */
    private static int addLots(Connection conn, long id, List<Map<String, String>> lots) throws SQLException {
        int count = 0;
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO stock_batches (medication_id, batch_number, auth_status, expiry_date,
                    initial_quantity, quantity_remaining, unit_cost_base)
                VALUES (?, ?, 'A_VERIFIER', ?, ?, ?, ?)
                """)) {
            for (Map<String, String> lot : lots) {
                int quantity = Integer.parseInt(lot.get("quantity"));
                if (quantity <= 0) {
                    continue;
                }
                ps.setLong(1, id);
                ps.setString(2, lot.get("batch_number"));
                ps.setDate(3, Date.valueOf(lot.get("expiry_date")));
                ps.setInt(4, quantity);
                ps.setInt(5, quantity);
                ps.setBigDecimal(6, new BigDecimal(lot.get("unit_cost_base")));
                count += ps.executeUpdate();
            }
        }
        return count;
    }

    private static String key(String name, String dosage) {
        return (name.trim() + "|" + (dosage == null ? "" : dosage.trim())).toLowerCase(Locale.ROOT);
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    /** Lu en memoire, rien n'est extrait sur le disque ; les tailles sont bornees. */
    private static Map<String, byte[]> read(Path file) throws IOException {
        Map<String, byte[]> entries = new HashMap<>();
        long total = 0;
        try (InputStream raw = Files.newInputStream(file);
             ZipInputStream zip = new ZipInputStream(raw, StandardCharsets.UTF_8)) {
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[64 * 1024];
                for (int n = zip.read(buffer); n > 0; n = zip.read(buffer)) {
                    out.write(buffer, 0, n);
                    total += n;
                    if (out.size() > MAX_ENTRY || total > MAX_TOTAL) {
                        throw new IOException("Fichier trop volumineux pour une base de produits.");
                    }
                }
                entries.put(e.getName(), out.toByteArray());
            }
        }
        return entries;
    }

    private static String text(byte[] bytes) {
        String s = new String(bytes, StandardCharsets.UTF_8);
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    /** CSV a point-virgule (celui qu'Excel ouvre en francais), tous les champs entre guillemets. */
    static final class Csv {
        static String write(List<String[]> rows) {
            StringBuilder s = new StringBuilder("\uFEFF");
            for (String[] row : rows) {
                for (int i = 0; i < row.length; i++) {
                    s.append(i == 0 ? "\"" : ";\"").append(row[i] == null ? "" : row[i].replace("\"", "\"\"")).append('"');
                }
                s.append("\r\n");
            }
            return s.toString();
        }

        static List<Map<String, String>> records(String text) {
            List<List<String>> rows = new ArrayList<>();
            List<String> row = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (quoted) {
                    if (c != '"') {
                        field.append(c);
                    } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else if (c == '"') {
                    quoted = true;
                } else if (c == ';') {
                    row.add(field.toString());
                    field.setLength(0);
                } else if (c == '\n') {
                    row.add(field.toString());
                    field.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                } else if (c != '\r') {
                    field.append(c);
                }
            }
            if (field.length() > 0 || !row.isEmpty()) {
                row.add(field.toString());
                rows.add(row);
            }
            List<Map<String, String>> records = new ArrayList<>();
            for (int r = 1; r < rows.size(); r++) {
                Map<String, String> record = new HashMap<>();
                for (int i = 0; i < rows.get(0).size() && i < rows.get(r).size(); i++) {
                    record.put(rows.get(0).get(i), rows.get(r).get(i));
                }
                records.add(record);
            }
            return records;
        }
    }
}
