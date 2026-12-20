package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.AuthStatus;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.StockBatch;
import com.papaver.pharma.model.StorageZone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class MedicationAndBatchDao {
    private static final String SELECT_MEDICATION = """
                SELECT m.id, m.barcode, m.commercial_name, m.dci, m.dosage, m.form,
                       m.category, m.therapeutic_class, m.requires_prescription,
                       m.purchase_price_base, m.selling_price_base, m.min_stock_threshold, m.active,
                       m.units_per_box, m.unit_selling_price_base,
                       COALESCE(SUM(CASE WHEN b.quantity_remaining > 0 AND b.expiry_date > CURDATE() THEN b.quantity_remaining ELSE 0 END), 0) AS avail_stock,
                       COALESCE(SUM(CASE WHEN b.quantity_remaining > 0 AND b.expiry_date > CURDATE() THEN FLOOR(b.quantity_remaining / GREATEST(m.units_per_box, 1)) ELSE 0 END), 0) AS avail_boxes,
                       MIN(CASE WHEN b.quantity_remaining > 0 AND b.expiry_date > CURDATE() THEN b.expiry_date ELSE NULL END) AS nearest_expiry,
                       m.zone_code, m.shelf_number, z.name AS zone_name, z.color AS zone_color,
                       COUNT(b.id) AS batch_count,
                       COALESCE((SELECT UNIX_TIMESTAMP(i.updated_at) FROM medication_images i WHERE i.medication_id = m.id), 0) AS photo_version
                FROM medications m
                LEFT JOIN stock_batches b ON b.medication_id = m.id
                LEFT JOIN storage_zones z ON z.code = m.zone_code
            """;

    public List<Medication> searchMedications(String query, boolean activeOnly) throws SQLException {
        String filter = query == null ? "" : query.trim();
        String sql = SELECT_MEDICATION + """
                WHERE (? = 0 OR m.active = 1)
                  AND (? = '' OR m.commercial_name LIKE ? OR m.dci LIKE ? OR m.barcode = ? OR m.category LIKE ?
                       OR z.name LIKE ? OR CONCAT(m.zone_code, '-', LPAD(m.shelf_number, 2, '0')) = ?)
                GROUP BY m.id
                ORDER BY m.commercial_name
                """;
        List<Medication> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            String like = "%" + filter + "%";
            ps.setInt(1, activeOnly ? 1 : 0);
            ps.setString(2, filter);
            ps.setString(3, like);
            ps.setString(4, like);
            ps.setString(5, filter);
            ps.setString(6, like);
            ps.setString(7, like);
            ps.setString(8, filter);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapMedication(rs));
                }
            }
        }
        return list;
    }

    public List<Medication> findEquivalentsByDci(String dci, long excludeMedicationId) throws SQLException {
        String sql = SELECT_MEDICATION + """
                WHERE m.active = 1 AND m.dci = ? AND m.id <> ?
                GROUP BY m.id
                HAVING avail_stock > 0
                ORDER BY m.selling_price_base ASC
                """;
        List<Medication> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dci);
            ps.setLong(2, excludeMedicationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapMedication(rs));
                }
            }
        }
        return list;
    }

    public List<StorageZone> findZones() throws SQLException {
        List<StorageZone> zones = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT code, name, color FROM storage_zones ORDER BY code");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                zones.add(new StorageZone(rs.getString(1), rs.getString(2), rs.getString(3)));
            }
        }
        return zones;
    }

    public Optional<byte[]> findPhoto(long medicationId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT image FROM medication_images WHERE medication_id = ?")) {
            ps.setLong(1, medicationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getBytes(1)) : Optional.empty();
            }
        }
    }

    public void savePhoto(long medicationId, byte[] jpeg) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO medication_images (medication_id, image) VALUES (?, ?) ON DUPLICATE KEY UPDATE image = VALUES(image)")) {
            ps.setLong(1, medicationId);
            ps.setBytes(2, jpeg);
            ps.executeUpdate();
        }
    }

    public void deletePhoto(long medicationId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM medication_images WHERE medication_id = ?")) {
            ps.setLong(1, medicationId);
            ps.executeUpdate();
        }
    }

    public Optional<Medication> findByBarcode(String barcode) throws SQLException {
        if (barcode == null || barcode.isBlank()) {
            return Optional.empty();
        }
        String sql = SELECT_MEDICATION + """
                WHERE m.barcode = ? AND m.active = 1
                GROUP BY m.id
                """;
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, barcode.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapMedication(rs));
                }
            }
        }
        return Optional.empty();
    }

    public Medication saveMedication(Medication m) throws SQLException {
        String cleanBarcode = (m.getBarcode() != null && !m.getBarcode().isBlank()) ? m.getBarcode().trim() : null;
        if (m.getId() == 0) {
            String sql = """
                    INSERT INTO medications (barcode, commercial_name, dci, dosage, form, category,
                        therapeutic_class, requires_prescription, purchase_price_base, selling_price_base, min_stock_threshold, active,
                        units_per_box, unit_selling_price_base, zone_code, shelf_number)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindMedication(ps, m, cleanBarcode);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        m.setId(keys.getLong(1));
                    }
                }
            }
        } else {
            String sql = """
                    UPDATE medications
                    SET barcode = ?, commercial_name = ?, dci = ?, dosage = ?, form = ?, category = ?,
                        therapeutic_class = ?, requires_prescription = ?, purchase_price_base = ?,
                        selling_price_base = ?, min_stock_threshold = ?, active = ?,
                        units_per_box = ?, unit_selling_price_base = ?, zone_code = ?, shelf_number = ?
                    WHERE id = ?
                    """;
            try (Connection conn = DatabaseConfig.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    rescaleStockIfUnitsPerBoxChanged(conn, m.getId(), m.getUnitsPerBox());
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        bindMedication(ps, m, cleanBarcode);
                        ps.setLong(17, m.getId());
                        ps.executeUpdate();
                    }
                    conn.commit();
                } catch (SQLException e) {
                    conn.rollback();
                    throw e;
                }
            }
        }
        return m;
    }

    public List<StockBatch> findBatches(Long medicationId, boolean includeEmpty) throws SQLException {
        String sql = """
                SELECT b.id, b.medication_id, m.commercial_name AS med_name, b.supplier_id, s.name AS supplier_name,
                       b.batch_number, b.auth_verification_code, b.auth_status, b.expiry_date,
                       b.initial_quantity, b.quantity_remaining, b.unit_cost_base, b.received_at, m.units_per_box
                FROM stock_batches b
                JOIN medications m ON m.id = b.medication_id
                LEFT JOIN suppliers s ON s.id = b.supplier_id
                WHERE (? IS NULL OR b.medication_id = ?)
                  AND (? = 1 OR b.quantity_remaining > 0)
                ORDER BY b.expiry_date ASC, b.id ASC
                """;
        List<StockBatch> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (medicationId == null) {
                ps.setNull(1, Types.BIGINT);
                ps.setNull(2, Types.BIGINT);
            } else {
                ps.setLong(1, medicationId);
                ps.setLong(2, medicationId);
            }
            ps.setInt(3, includeEmpty ? 1 : 0);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapBatch(rs));
                }
            }
        }
        return list;
    }

    public StockBatch createBatch(StockBatch batch) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            return createBatchWithConnection(conn, batch);
        }
    }

    public StockBatch createBatchWithConnection(Connection conn, StockBatch batch) throws SQLException {
        String sql = """
                INSERT INTO stock_batches (medication_id, supplier_id, batch_number, auth_verification_code,
                    auth_status, expiry_date, initial_quantity, quantity_remaining, unit_cost_base)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, batch.getMedicationId());
            if (batch.getSupplierId() != null) {
                ps.setLong(2, batch.getSupplierId());
            } else {
                ps.setNull(2, Types.BIGINT);
            }
            ps.setString(3, batch.getBatchNumber());
            ps.setString(4, batch.getAuthVerificationCode());
            ps.setString(5, batch.getAuthStatus().name());
            ps.setDate(6, Date.valueOf(batch.getExpiryDate()));
            ps.setInt(7, batch.getInitialQuantity());
            ps.setInt(8, batch.getQuantityRemaining());
            ps.setBigDecimal(9, batch.getUnitCostBase());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    batch.setId(keys.getLong(1));
                }
            }
        }
        return batch;
    }

    public void updateBatchAuthStatus(long batchId, AuthStatus status, String verificationCode) throws SQLException {
        String sql = "UPDATE stock_batches SET auth_status = ?, auth_verification_code = ? WHERE id = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, verificationCode);
            ps.setLong(3, batchId);
            ps.executeUpdate();
        }
    }

    private void bindMedication(PreparedStatement ps, Medication m, String cleanBarcode) throws SQLException {
        if (cleanBarcode != null) {
            ps.setString(1, cleanBarcode);
        } else {
            ps.setNull(1, Types.VARCHAR);
        }
        ps.setString(2, m.getCommercialName());
        ps.setString(3, m.getDci());
        ps.setString(4, m.getDosage());
        ps.setString(5, m.getForm());
        ps.setString(6, m.getCategory());
        ps.setString(7, m.getTherapeuticClass());
        ps.setBoolean(8, m.isRequiresPrescription());
        ps.setBigDecimal(9, m.getPurchasePriceBase());
        ps.setBigDecimal(10, m.getSellingPriceBase());
        ps.setInt(11, m.getMinStockThreshold());
        ps.setBoolean(12, m.isActive());
        ps.setInt(13, Math.max(1, m.getUnitsPerBox()));
        if (m.getUnitSellingPriceBase() != null && m.getUnitSellingPriceBase().signum() > 0) {
            ps.setBigDecimal(14, m.getUnitSellingPriceBase());
        } else {
            ps.setNull(14, Types.DECIMAL);
        }
        ps.setString(15, m.getZoneCode());
        ps.setObject(16, m.getShelfNumber(), Types.INTEGER);
    }

    /**
     * Le stock des lots est tenu en unites de stock. Si le conditionnement (unites par boite) change,
     * on convertit les quantites des lots existants pour conserver le meme nombre de boites.
     */
    private void rescaleStockIfUnitsPerBoxChanged(Connection conn, long medicationId, int newUnits) throws SQLException {
        int oldUnits;
        try (PreparedStatement ps = conn.prepareStatement("SELECT units_per_box FROM medications WHERE id = ? FOR UPDATE")) {
            ps.setLong(1, medicationId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return;
                }
                oldUnits = Math.max(1, rs.getInt(1));
            }
        }
        int target = Math.max(1, newUnits);
        if (oldUnits == target) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT COUNT(*) FROM stock_batches
                WHERE medication_id = ? AND (MOD(quantity_remaining * ?, ?) <> 0 OR MOD(initial_quantity * ?, ?) <> 0)
                """)) {
            ps.setLong(1, medicationId);
            ps.setInt(2, target);
            ps.setInt(3, oldUnits);
            ps.setInt(4, target);
            ps.setInt(5, oldUnits);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) > 0) {
                    throw new SQLException("Impossible de changer le conditionnement : certains lots contiennent des boites entamees. "
                            + "Faites d'abord un ajustement d'inventaire.");
                }
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE stock_batches
                SET quantity_remaining = quantity_remaining * ? DIV ?, initial_quantity = initial_quantity * ? DIV ?
                WHERE medication_id = ?
                """)) {
            ps.setInt(1, target);
            ps.setInt(2, oldUnits);
            ps.setInt(3, target);
            ps.setInt(4, oldUnits);
            ps.setLong(5, medicationId);
            ps.executeUpdate();
        }
    }

    private Medication mapMedication(ResultSet rs) throws SQLException {
        Medication m = new Medication();
        m.setId(rs.getLong("id"));
        m.setBarcode(rs.getString("barcode"));
        m.setCommercialName(rs.getString("commercial_name"));
        m.setDci(rs.getString("dci"));
        m.setDosage(rs.getString("dosage"));
        m.setForm(rs.getString("form"));
        m.setCategory(rs.getString("category"));
        m.setTherapeuticClass(rs.getString("therapeutic_class"));
        m.setRequiresPrescription(rs.getBoolean("requires_prescription"));
        m.setPurchasePriceBase(rs.getBigDecimal("purchase_price_base"));
        m.setSellingPriceBase(rs.getBigDecimal("selling_price_base"));
        m.setMinStockThreshold(rs.getInt("min_stock_threshold"));
        m.setActive(rs.getBoolean("active"));
        m.setUnitsPerBox(rs.getInt("units_per_box"));
        m.setUnitSellingPriceBase(rs.getBigDecimal("unit_selling_price_base"));
        m.setAvailableStock(rs.getInt("avail_stock"));
        m.setAvailableBoxes(rs.getInt("avail_boxes"));
        Date expiry = rs.getDate("nearest_expiry");
        m.setNearestExpiry(expiry != null ? expiry.toLocalDate() : null);
        m.setZoneCode(rs.getString("zone_code"));
        m.setShelfNumber(rs.getObject("shelf_number", Integer.class));
        m.setZoneName(rs.getString("zone_name"));
        m.setZoneColor(rs.getString("zone_color"));
        m.setPhotoVersion(rs.getLong("photo_version"));
        m.setEverStocked(rs.getInt("batch_count") > 0);
        return m;
    }

    private StockBatch mapBatch(ResultSet rs) throws SQLException {
        StockBatch b = new StockBatch();
        b.setId(rs.getLong("id"));
        b.setMedicationId(rs.getLong("medication_id"));
        b.setMedicationName(rs.getString("med_name"));
        long supId = rs.getLong("supplier_id");
        b.setSupplierId(rs.wasNull() ? null : supId);
        b.setSupplierName(rs.getString("supplier_name"));
        b.setBatchNumber(rs.getString("batch_number"));
        b.setAuthVerificationCode(rs.getString("auth_verification_code"));
        b.setAuthStatus(AuthStatus.valueOf(rs.getString("auth_status")));
        Date exp = rs.getDate("expiry_date");
        b.setExpiryDate(exp != null ? exp.toLocalDate() : null);
        b.setInitialQuantity(rs.getInt("initial_quantity"));
        b.setQuantityRemaining(rs.getInt("quantity_remaining"));
        b.setUnitCostBase(rs.getBigDecimal("unit_cost_base"));
        b.setUnitsPerBox(rs.getInt("units_per_box"));
        Timestamp ts = rs.getTimestamp("received_at");
        b.setReceivedAt(ts != null ? ts.toLocalDateTime() : null);
        return b;
    }

    // ===================== Inventaire physique & ajustements =====================

    public static class AdjustmentRow {
        public long id;
        public LocalDateTime createdAt;
        public String medicationName;
        public String batchNumber;
        public int unitsPerBox = 1;
        public int quantityBefore;
        public int quantityAfter;
        public int difference;
        public BigDecimal valueDifferenceBase = BigDecimal.ZERO;
        public String reason;
        public String notes;
        public String inventoryRef;
        public String username;
    }

    /** Ligne de comptage d'inventaire : quantite comptee (en unites de stock) pour un lot. */
    public record CountLine(long batchId, int countedUnits) {
    }

    /** Ajuste un lot a la quantite comptee. Retourne l'ecart (compte - theorique) en unites de stock. */
    public int adjustBatchQuantity(long batchId, int countedUnits, String reason, String notes,
                                   String inventoryRef, Long userId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int diff = adjustBatchWithConnection(conn, batchId, countedUnits, reason, notes, inventoryRef, userId);
                conn.commit();
                return diff;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Valide un inventaire complet en une seule transaction. Retourne le nombre de lots corriges. */
    public int applyInventory(List<CountLine> lines, String inventoryRef, Long userId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int changed = 0;
                for (CountLine line : lines) {
                    if (adjustBatchWithConnection(conn, line.batchId(), line.countedUnits(),
                            "Inventaire physique", null, inventoryRef, userId) != 0) {
                        changed++;
                    }
                }
                conn.commit();
                return changed;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    private int adjustBatchWithConnection(Connection conn, long batchId, int countedUnits, String reason, String notes,
                                          String inventoryRef, Long userId) throws SQLException {
        if (countedUnits < 0) {
            throw new SQLException("La quantite comptee ne peut pas etre negative.");
        }
        long medId;
        int before;
        BigDecimal unitCost;
        int upb;
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT b.medication_id, b.quantity_remaining, b.unit_cost_base, m.units_per_box
                FROM stock_batches b JOIN medications m ON m.id = b.medication_id
                WHERE b.id = ? FOR UPDATE
                """)) {
            ps.setLong(1, batchId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Lot introuvable: " + batchId);
                }
                medId = rs.getLong(1);
                before = rs.getInt(2);
                unitCost = rs.getBigDecimal(3);
                upb = Math.max(1, rs.getInt(4));
            }
        }
        int diff = countedUnits - before;
        if (diff == 0) {
            return 0;
        }
        try (PreparedStatement ps = conn.prepareStatement("UPDATE stock_batches SET quantity_remaining = ? WHERE id = ?")) {
            ps.setInt(1, countedUnits);
            ps.setLong(2, batchId);
            ps.executeUpdate();
        }
        BigDecimal valueDiff = (unitCost != null ? unitCost : BigDecimal.ZERO)
                .multiply(BigDecimal.valueOf(diff))
                .divide(BigDecimal.valueOf(upb), 2, RoundingMode.HALF_UP);
        try (PreparedStatement ps = conn.prepareStatement("""
                INSERT INTO stock_adjustments (batch_id, medication_id, user_id, inventory_ref, quantity_before,
                    quantity_after, difference, value_difference_base, reason, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            ps.setLong(1, batchId);
            ps.setLong(2, medId);
            if (userId != null) {
                ps.setLong(3, userId);
            } else {
                ps.setNull(3, Types.BIGINT);
            }
            ps.setString(4, inventoryRef);
            ps.setInt(5, before);
            ps.setInt(6, countedUnits);
            ps.setInt(7, diff);
            ps.setBigDecimal(8, valueDiff);
            ps.setString(9, reason);
            ps.setString(10, notes);
            ps.executeUpdate();
        }
        return diff;
    }

    public List<AdjustmentRow> findAdjustments(int limit) throws SQLException {
        String sql = """
                SELECT a.id, a.created_at, m.commercial_name, b.batch_number, m.units_per_box, a.quantity_before,
                       a.quantity_after, a.difference, a.value_difference_base, a.reason, a.notes, a.inventory_ref,
                       u.username
                FROM stock_adjustments a
                JOIN medications m ON m.id = a.medication_id
                JOIN stock_batches b ON b.id = a.batch_id
                LEFT JOIN users u ON u.id = a.user_id
                ORDER BY a.created_at DESC, a.id DESC
                LIMIT ?
                """;
        List<AdjustmentRow> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AdjustmentRow r = new AdjustmentRow();
                    r.id = rs.getLong(1);
                    Timestamp ts = rs.getTimestamp(2);
                    r.createdAt = ts != null ? ts.toLocalDateTime() : null;
                    r.medicationName = rs.getString(3);
                    r.batchNumber = rs.getString(4);
                    r.unitsPerBox = Math.max(1, rs.getInt(5));
                    r.quantityBefore = rs.getInt(6);
                    r.quantityAfter = rs.getInt(7);
                    r.difference = rs.getInt(8);
                    r.valueDifferenceBase = rs.getBigDecimal(9);
                    r.reason = rs.getString(10);
                    r.notes = rs.getString(11);
                    r.inventoryRef = rs.getString(12);
                    r.username = rs.getString(13);
                    list.add(r);
                }
            }
        }
        return list;
    }

    /** Valeur du stock vendable (lots non expires) au cout d'achat. */
    public BigDecimal computeStockValueBase() throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(b.quantity_remaining * b.unit_cost_base / GREATEST(m.units_per_box, 1)), 0)
                FROM stock_batches b JOIN medications m ON m.id = b.medication_id
                WHERE b.quantity_remaining > 0 AND b.expiry_date > CURDATE()
                """;
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getBigDecimal(1).setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        }
    }
}
