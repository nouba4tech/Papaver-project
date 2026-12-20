package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.AuditLog;
import com.papaver.pharma.model.PaymentMethod;
import com.papaver.pharma.model.Sale;
import com.papaver.pharma.model.SaleItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SaleAndAuditDao {

    public static class SaleLineRequest {
        private final long medicationId;
        private final String medicationName;
        private final int quantity;
        private final BigDecimal unitPriceBase;
        private final boolean unitSale;

        public SaleLineRequest(long medicationId, String medicationName, int quantity, BigDecimal unitPriceBase) {
            this(medicationId, medicationName, quantity, unitPriceBase, false);
        }

        /**
         * @param quantity      quantite dans l'unite de vente (boites, ou unites si unitSale)
         * @param unitPriceBase prix d'une boite, ou d'une unite si unitSale
         */
        public SaleLineRequest(long medicationId, String medicationName, int quantity, BigDecimal unitPriceBase, boolean unitSale) {
            this.medicationId = medicationId;
            this.medicationName = medicationName;
            this.quantity = quantity;
            this.unitPriceBase = unitPriceBase;
            this.unitSale = unitSale;
        }

        public long getMedicationId() { return medicationId; }
        public String getMedicationName() { return medicationName; }
        public int getQuantity() { return quantity; }
        public BigDecimal getUnitPriceBase() { return unitPriceBase; }
        public boolean isUnitSale() { return unitSale; }
    }

    public static class DashboardStats {
        private BigDecimal todayRevenueBase = BigDecimal.ZERO;
        private BigDecimal monthRevenueBase = BigDecimal.ZERO;
        private BigDecimal todayInsuranceClaimBase = BigDecimal.ZERO;
        private int todaySalesCount;
        private int lowStockCount;
        private int expiringSoonCount;
        private int expiredWithStockCount;
        private final Map<String, BigDecimal> revenueByPaymentMethod = new LinkedHashMap<>();

        public BigDecimal getTodayRevenueBase() { return todayRevenueBase; }
        public void setTodayRevenueBase(BigDecimal todayRevenueBase) { this.todayRevenueBase = todayRevenueBase; }
        public BigDecimal getMonthRevenueBase() { return monthRevenueBase; }
        public void setMonthRevenueBase(BigDecimal monthRevenueBase) { this.monthRevenueBase = monthRevenueBase; }
        public BigDecimal getTodayInsuranceClaimBase() { return todayInsuranceClaimBase; }
        public void setTodayInsuranceClaimBase(BigDecimal todayInsuranceClaimBase) { this.todayInsuranceClaimBase = todayInsuranceClaimBase; }
        public int getTodaySalesCount() { return todaySalesCount; }
        public void setTodaySalesCount(int todaySalesCount) { this.todaySalesCount = todaySalesCount; }
        public int getLowStockCount() { return lowStockCount; }
        public void setLowStockCount(int lowStockCount) { this.lowStockCount = lowStockCount; }
        public int getExpiringSoonCount() { return expiringSoonCount; }
        public void setExpiringSoonCount(int expiringSoonCount) { this.expiringSoonCount = expiringSoonCount; }
        public int getExpiredWithStockCount() { return expiredWithStockCount; }
        public void setExpiredWithStockCount(int expiredWithStockCount) { this.expiredWithStockCount = expiredWithStockCount; }
        public Map<String, BigDecimal> getRevenueByPaymentMethod() { return revenueByPaymentMethod; }
    }

    /**
     * Enregistre une vente en base MySQL dans une transaction ACID avec deduction FEFO des lots.
     */
    public Sale persistSaleWithFefo(Sale sale, List<SaleLineRequest> requestedLines) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (sale.getClientTxUuid() != null && !sale.getClientTxUuid().isBlank()) {
                    Long existingId = findSaleIdByClientUuid(conn, sale.getClientTxUuid());
                    if (existingId != null) {
                        conn.rollback();
                        sale.setId(existingId);
                        return sale;
                    }
                }

                String insertSaleSql = """
                        INSERT INTO sales (receipt_number, client_tx_uuid, user_id, patient_id, insurance_provider_id,
                            currency_code, exchange_rate_used, subtotal_base, discount_base, insurance_covered_base,
                            patient_due_base, amount_paid_base, change_due_base, payment_method,
                            mobile_money_operator, payment_reference, status, synced_from_offline, sold_at, cash_session_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """;
                try (PreparedStatement ps = conn.prepareStatement(insertSaleSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, sale.getReceiptNumber());
                    ps.setString(2, sale.getClientTxUuid());
                    setNullableLong(ps, 3, sale.getUserId());
                    setNullableLong(ps, 4, sale.getPatientId());
                    setNullableLong(ps, 5, sale.getInsuranceProviderId());
                    ps.setString(6, sale.getCurrencyCode());
                    ps.setBigDecimal(7, sale.getExchangeRateUsed());
                    ps.setBigDecimal(8, sale.getSubtotalBase());
                    ps.setBigDecimal(9, sale.getDiscountBase());
                    ps.setBigDecimal(10, sale.getInsuranceCoveredBase());
                    ps.setBigDecimal(11, sale.getPatientDueBase());
                    ps.setBigDecimal(12, sale.getAmountPaidBase());
                    ps.setBigDecimal(13, sale.getChangeDueBase());
                    ps.setString(14, sale.getPaymentMethod().name());
                    ps.setString(15, sale.getMobileMoneyOperator());
                    ps.setString(16, sale.getPaymentReference());
                    ps.setString(17, sale.getStatus().name());
                    ps.setBoolean(18, sale.isSyncedFromOffline());
                    LocalDateTime soldAt = sale.getSoldAt() != null ? sale.getSoldAt() : LocalDateTime.now();
                    sale.setSoldAt(soldAt);
                    ps.setTimestamp(19, Timestamp.valueOf(soldAt));
                    setNullableLong(ps, 20, sale.getCashSessionId());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            sale.setId(keys.getLong(1));
                        }
                    }
                }

                List<SaleItem> savedItems = new ArrayList<>();
                for (SaleLineRequest line : requestedLines) {
                    List<SaleItem> slices = deductStockFefo(conn, sale.getId(), line, sale.isSyncedFromOffline());
                    savedItems.addAll(slices);
                }
                sale.setItems(savedItems);

                conn.commit();
                return sale;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /**
     * Deduction FEFO. Le stock des lots est en unites de stock (units_per_box unites par boite).
     * - Vente a la boite : on ne preleve que des boites entieres dans un lot (pas de boite composee de 2 lots).
     * - Vente a l'unite : on preleve les unites dans l'ordre des peremptions.
     * sale_items.quantity = unites de stock deduites (pour la remise en stock), sold_quantity = quantite vendue.
     */
    private List<SaleItem> deductStockFefo(Connection conn, long saleId, SaleLineRequest line, boolean allowFallbackIfOffline)
            throws SQLException {
        int upb = 1;
        BigDecimal fallbackBoxCost = BigDecimal.ZERO;
        try (PreparedStatement ps = conn.prepareStatement("SELECT units_per_box, purchase_price_base FROM medications WHERE id = ?")) {
            ps.setLong(1, line.getMedicationId());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    upb = Math.max(1, rs.getInt(1));
                    fallbackBoxCost = rs.getBigDecimal(2) != null ? rs.getBigDecimal(2) : BigDecimal.ZERO;
                }
            }
        }
        boolean byUnit = line.isUnitSale() && upb > 1;
        int stockUnitsPerSoldUnit = byUnit ? 1 : upb;

        String selectBatchesSql = """
                SELECT id, batch_number, quantity_remaining, unit_cost_base
                FROM stock_batches
                WHERE medication_id = ? AND quantity_remaining > 0 AND expiry_date > CURDATE()
                ORDER BY expiry_date ASC, id ASC
                FOR UPDATE
                """;
        int remainingToSell = line.getQuantity();
        List<SaleItem> slices = new ArrayList<>();

        try (PreparedStatement ps = conn.prepareStatement(selectBatchesSql)) {
            ps.setLong(1, line.getMedicationId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next() && remainingToSell > 0) {
                    long batchId = rs.getLong("id");
                    String batchNumber = rs.getString("batch_number");
                    int availableUnits = rs.getInt("quantity_remaining");
                    BigDecimal boxCost = rs.getBigDecimal("unit_cost_base");
                    int availableSoldUnits = availableUnits / stockUnitsPerSoldUnit;
                    int take = Math.min(availableSoldUnits, remainingToSell);
                    if (take <= 0) {
                        continue;
                    }
                    int stockUnits = take * stockUnitsPerSoldUnit;

                    try (PreparedStatement ups = conn.prepareStatement(
                            "UPDATE stock_batches SET quantity_remaining = quantity_remaining - ? WHERE id = ?")) {
                        ups.setInt(1, stockUnits);
                        ups.setLong(2, batchId);
                        ups.executeUpdate();
                    }

                    BigDecimal cost = costOf(boxCost, stockUnits, upb);
                    SaleItem item = insertSaleItem(conn, saleId, line.getMedicationId(), batchId,
                            line.getMedicationName(), batchNumber, stockUnits, take, byUnit,
                            line.getUnitPriceBase(), cost);
                    slices.add(item);
                    remainingToSell -= take;
                }
            }
        }

        if (remainingToSell > 0) {
            if (allowFallbackIfOffline) {
                // Lors d'une synchro differee apres coupure reseau, on enregistre l'ecart sans bloquer la remontee comptable.
                int stockUnits = remainingToSell * stockUnitsPerSoldUnit;
                SaleItem item = insertSaleItem(conn, saleId, line.getMedicationId(), null,
                        line.getMedicationName(), "SYNC-HORS-LIGNE", stockUnits, remainingToSell, byUnit,
                        line.getUnitPriceBase(), costOf(fallbackBoxCost, stockUnits, upb));
                slices.add(item);
            } else {
                throw new SQLException("Stock non expire insuffisant pour " + line.getMedicationName()
                        + " (manquant: " + remainingToSell + (byUnit ? " unite(s)" : " boite(s)") + ")");
            }
        }
        return slices;
    }

    private static BigDecimal costOf(BigDecimal boxCost, int stockUnits, int upb) {
        BigDecimal c = boxCost != null ? boxCost : BigDecimal.ZERO;
        return c.multiply(BigDecimal.valueOf(stockUnits)).divide(BigDecimal.valueOf(Math.max(1, upb)), 2, RoundingMode.HALF_UP);
    }

    private SaleItem insertSaleItem(Connection conn, long saleId, long medId, Long batchId,
                                    String medName, String batchNumber, int stockUnits, int soldQty, boolean byUnit,
                                    BigDecimal unitPriceBase, BigDecimal costTotal) throws SQLException {
        BigDecimal lineTotal = unitPriceBase.multiply(BigDecimal.valueOf(soldQty));
        String sql = """
                INSERT INTO sale_items (sale_id, medication_id, batch_id, medication_name_snapshot,
                    batch_number_snapshot, quantity, unit_price_base, line_total_base, sale_unit, sold_quantity, cost_total_base)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        SaleItem item = new SaleItem();
        item.setSaleId(saleId);
        item.setMedicationId(medId);
        item.setBatchId(batchId);
        item.setMedicationNameSnapshot(medName);
        item.setBatchNumberSnapshot(batchNumber);
        item.setQuantity(stockUnits);
        item.setSoldQuantity(soldQty);
        item.setSaleUnit(byUnit ? "UNITE" : "BOITE");
        item.setUnitPriceBase(unitPriceBase);
        item.setLineTotalBase(lineTotal);
        item.setCostTotalBase(costTotal);

        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, saleId);
            ps.setLong(2, medId);
            setNullableLong(ps, 3, batchId);
            ps.setString(4, medName);
            ps.setString(5, batchNumber);
            ps.setInt(6, stockUnits);
            ps.setBigDecimal(7, unitPriceBase);
            ps.setBigDecimal(8, lineTotal);
            ps.setString(9, item.getSaleUnit());
            ps.setInt(10, soldQty);
            ps.setBigDecimal(11, costTotal);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    item.setId(keys.getLong(1));
                }
            }
        }
        return item;
    }

    public void cancelSaleAndRestoreStock(long saleId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String statusSql = "SELECT status, insurance_claim_id FROM sales WHERE id = ? FOR UPDATE";
                try (PreparedStatement ps = conn.prepareStatement(statusSql)) {
                    ps.setLong(1, saleId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Vente introuvable: " + saleId);
                        }
                        if ("ANNULEE".equals(rs.getString("status"))) {
                            throw new SQLException("Cette vente est deja annulee.");
                        }
                        rs.getLong("insurance_claim_id");
                        if (!rs.wasNull()) {
                            throw new SQLException("Cette vente figure sur un bordereau assureur deja emis. "
                                    + "Annulez d'abord le bordereau dans Patients & Assurances > Facturation.");
                        }
                    }
                }

                List<SaleItem> items = findSaleItems(conn, saleId);
                for (SaleItem item : items) {
                    if (item.getBatchId() != null) {
                        try (PreparedStatement ups = conn.prepareStatement(
                                "UPDATE stock_batches SET quantity_remaining = quantity_remaining + ? WHERE id = ?")) {
                            ups.setInt(1, item.getQuantity());
                            ups.setLong(2, item.getBatchId());
                            ups.executeUpdate();
                        }
                    }
                }

                try (PreparedStatement ups = conn.prepareStatement("UPDATE sales SET status = 'ANNULEE' WHERE id = ?")) {
                    ups.setLong(1, saleId);
                    ups.executeUpdate();
                }

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    public List<Sale> findRecentSales(int limit) throws SQLException {
        String sql = """
                SELECT s.*, u.full_name AS seller_name, p.full_name AS patient_name, ip.name AS insurance_name
                FROM sales s
                LEFT JOIN users u ON u.id = s.user_id
                LEFT JOIN patients p ON p.id = s.patient_id
                LEFT JOIN insurance_providers ip ON ip.id = s.insurance_provider_id
                ORDER BY s.sold_at DESC
                LIMIT ?
                """;
        List<Sale> sales = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Sale sale = mapSale(rs);
                    sale.setItems(findSaleItems(conn, sale.getId()));
                    sales.add(sale);
                }
            }
        }
        return sales;
    }

    public DashboardStats loadDashboardStats() throws SQLException {
        DashboardStats stats = new DashboardStats();
        try (Connection conn = DatabaseConfig.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT
                        COALESCE(SUM(CASE WHEN DATE(sold_at) = CURDATE() AND status = 'VALIDEE' THEN subtotal_base - discount_base ELSE 0 END), 0) AS today_rev,
                        COALESCE(SUM(CASE WHEN YEAR(sold_at) = YEAR(CURDATE()) AND MONTH(sold_at) = MONTH(CURDATE()) AND status = 'VALIDEE' THEN subtotal_base - discount_base ELSE 0 END), 0) AS month_rev,
                        COALESCE(SUM(CASE WHEN DATE(sold_at) = CURDATE() AND status = 'VALIDEE' THEN insurance_covered_base ELSE 0 END), 0) AS today_ins,
                        COUNT(CASE WHEN DATE(sold_at) = CURDATE() AND status = 'VALIDEE' THEN 1 END) AS today_count
                    FROM sales
                    """);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    stats.setTodayRevenueBase(rs.getBigDecimal("today_rev"));
                    stats.setMonthRevenueBase(rs.getBigDecimal("month_rev"));
                    stats.setTodayInsuranceClaimBase(rs.getBigDecimal("today_ins"));
                    stats.setTodaySalesCount(rs.getInt("today_count"));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT COUNT(*) AS low_cnt FROM (
                        SELECT m.id, m.min_stock_threshold * GREATEST(m.units_per_box, 1) AS min_units,
                               COALESCE(SUM(CASE WHEN b.quantity_remaining > 0 AND b.expiry_date > CURDATE() THEN b.quantity_remaining ELSE 0 END), 0) AS avail
                        FROM medications m
                        LEFT JOIN stock_batches b ON b.medication_id = m.id
                        WHERE m.active = 1
                        GROUP BY m.id
                        HAVING avail <= min_units AND COUNT(b.id) > 0
                    ) t
                    """);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    stats.setLowStockCount(rs.getInt("low_cnt"));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT
                        COUNT(CASE WHEN quantity_remaining > 0 AND expiry_date > CURDATE() AND expiry_date <= DATE_ADD(CURDATE(), INTERVAL 90 DAY) THEN 1 END) AS soon_cnt,
                        COUNT(CASE WHEN quantity_remaining > 0 AND expiry_date <= CURDATE() THEN 1 END) AS exp_cnt
                    FROM stock_batches
                    """);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    stats.setExpiringSoonCount(rs.getInt("soon_cnt"));
                    stats.setExpiredWithStockCount(rs.getInt("exp_cnt"));
                }
            }

            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT payment_method, COALESCE(SUM(subtotal_base - discount_base), 0) AS total
                    FROM sales
                    WHERE status = 'VALIDEE' AND DATE(sold_at) = CURDATE()
                    GROUP BY payment_method
                    """);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    stats.getRevenueByPaymentMethod().put(rs.getString("payment_method"), rs.getBigDecimal("total"));
                }
            }
        }
        return stats;
    }

    public void recordAuditLog(Long userId, String username, String action, String entityType, String entityId, String details) {
        String sql = "INSERT INTO audit_logs (user_id, username, action, entity_type, entity_id, details) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            setNullableLong(ps, 1, userId);
            ps.setString(2, username != null ? username : "system");
            ps.setString(3, action);
            ps.setString(4, entityType);
            ps.setString(5, entityId);
            ps.setString(6, details);
            ps.executeUpdate();
        } catch (SQLException ignored) {
            // Audit best-effort en cas de coupure reseau
        }
    }

    public List<AuditLog> findRecentAuditLogs(int limit) throws SQLException {
        String sql = "SELECT id, user_id, username, action, entity_type, entity_id, details, created_at FROM audit_logs ORDER BY created_at DESC LIMIT ?";
        List<AuditLog> logs = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AuditLog a = new AuditLog();
                    a.setId(rs.getLong("id"));
                    long uid = rs.getLong("user_id");
                    a.setUserId(rs.wasNull() ? null : uid);
                    a.setUsername(rs.getString("username"));
                    a.setAction(rs.getString("action"));
                    a.setEntityType(rs.getString("entity_type"));
                    a.setEntityId(rs.getString("entity_id"));
                    a.setDetails(rs.getString("details"));
                    Timestamp ts = rs.getTimestamp("created_at");
                    a.setCreatedAt(ts != null ? ts.toLocalDateTime() : null);
                    logs.add(a);
                }
            }
        }
        return logs;
    }

    private Long findSaleIdByClientUuid(Connection conn, String uuid) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM sales WHERE client_tx_uuid = ?")) {
            ps.setString(1, uuid);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong("id") : null;
            }
        }
    }

    private List<SaleItem> findSaleItems(Connection conn, long saleId) throws SQLException {
        String sql = "SELECT id, sale_id, medication_id, batch_id, medication_name_snapshot, batch_number_snapshot, quantity, unit_price_base, line_total_base, sale_unit, sold_quantity, cost_total_base FROM sale_items WHERE sale_id = ?";
        List<SaleItem> items = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SaleItem item = new SaleItem();
                    item.setId(rs.getLong("id"));
                    item.setSaleId(rs.getLong("sale_id"));
                    item.setMedicationId(rs.getLong("medication_id"));
                    long bid = rs.getLong("batch_id");
                    item.setBatchId(rs.wasNull() ? null : bid);
                    item.setMedicationNameSnapshot(rs.getString("medication_name_snapshot"));
                    item.setBatchNumberSnapshot(rs.getString("batch_number_snapshot"));
                    item.setQuantity(rs.getInt("quantity"));
                    item.setUnitPriceBase(rs.getBigDecimal("unit_price_base"));
                    item.setLineTotalBase(rs.getBigDecimal("line_total_base"));
                    item.setSaleUnit(rs.getString("sale_unit"));
                    int sq = rs.getInt("sold_quantity");
                    item.setSoldQuantity(rs.wasNull() ? null : sq);
                    item.setCostTotalBase(rs.getBigDecimal("cost_total_base"));
                    items.add(item);
                }
            }
        }
        return items;
    }

    private Sale mapSale(ResultSet rs) throws SQLException {
        Sale s = new Sale();
        s.setId(rs.getLong("id"));
        s.setReceiptNumber(rs.getString("receipt_number"));
        s.setClientTxUuid(rs.getString("client_tx_uuid"));
        long uid = rs.getLong("user_id");
        s.setUserId(rs.wasNull() ? null : uid);
        s.setSellerName(rs.getString("seller_name"));
        long pid = rs.getLong("patient_id");
        s.setPatientId(rs.wasNull() ? null : pid);
        s.setPatientName(rs.getString("patient_name"));
        long ipid = rs.getLong("insurance_provider_id");
        s.setInsuranceProviderId(rs.wasNull() ? null : ipid);
        s.setInsuranceProviderName(rs.getString("insurance_name"));
        s.setCurrencyCode(rs.getString("currency_code"));
        s.setExchangeRateUsed(rs.getBigDecimal("exchange_rate_used"));
        s.setSubtotalBase(rs.getBigDecimal("subtotal_base"));
        s.setDiscountBase(rs.getBigDecimal("discount_base"));
        s.setInsuranceCoveredBase(rs.getBigDecimal("insurance_covered_base"));
        s.setPatientDueBase(rs.getBigDecimal("patient_due_base"));
        s.setAmountPaidBase(rs.getBigDecimal("amount_paid_base"));
        s.setChangeDueBase(rs.getBigDecimal("change_due_base"));
        s.setPaymentMethod(PaymentMethod.valueOf(rs.getString("payment_method")));
        s.setMobileMoneyOperator(rs.getString("mobile_money_operator"));
        s.setPaymentReference(rs.getString("payment_reference"));
        s.setStatus(Sale.Status.valueOf(rs.getString("status")));
        s.setSyncedFromOffline(rs.getBoolean("synced_from_offline"));
        Timestamp ts = rs.getTimestamp("sold_at");
        s.setSoldAt(ts != null ? ts.toLocalDateTime() : null);
        long csid = rs.getLong("cash_session_id");
        s.setCashSessionId(rs.wasNull() ? null : csid);
        long clid = rs.getLong("insurance_claim_id");
        s.setInsuranceClaimId(rs.wasNull() ? null : clid);
        return s;
    }

    private void setNullableLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value != null) {
            ps.setLong(index, value);
        } else {
            ps.setNull(index, Types.BIGINT);
        }
    }
}
