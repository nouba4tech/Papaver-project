package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.PaymentMethod;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Requetes de pilotage : ventes par mode de paiement, CA journalier, marges par produit, CA par vendeur.
 * Toutes les requetes ne prennent en compte que les ventes validees (non annulees).
 */
public class ReportDao {

    /** Filtre commun : periode inclusive, vendeur et caisse optionnels. */
    public record Filter(LocalDate from, LocalDate to, Long userId, String registerName) {
    }

    public record DayRow(LocalDate day, BigDecimal netRevenueBase, int salesCount) {
    }

    public record SellerRow(String sellerName, int salesCount, BigDecimal netRevenueBase) {
    }

    public record Option(Long id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public static class MarginRow {
        public long medicationId;
        public String medicationName;
        public int boxesSold;
        public int unitsSold;
        public BigDecimal revenueBase = BigDecimal.ZERO;
        public BigDecimal costBase = BigDecimal.ZERO;

        public BigDecimal marginBase() {
            return revenueBase.subtract(costBase);
        }

        /** Taux de marge en % du chiffre d'affaires. */
        public BigDecimal marginRatePercent() {
            if (revenueBase.signum() == 0) {
                return BigDecimal.ZERO;
            }
            return marginBase().multiply(BigDecimal.valueOf(100)).divide(revenueBase, 1, RoundingMode.HALF_UP);
        }
    }

    public static class SaleRow {
        public String receiptNumber;
        public LocalDateTime soldAt;
        public String sellerName;
        public String registerName;
        public String patientName;
        public String insuranceName;
        public PaymentMethod paymentMethod;
        public String mobileMoneyOperator;
        public BigDecimal subtotalBase;
        public BigDecimal discountBase;
        public BigDecimal insuranceBase;
        public BigDecimal patientDueBase;
        public String status;
    }

    private String where(Filter f, String alias) {
        StringBuilder sb = new StringBuilder(" WHERE " + alias + ".status = 'VALIDEE' AND " + alias + ".sold_at >= ? AND " + alias + ".sold_at < ?");
        if (f.userId() != null) {
            sb.append(" AND ").append(alias).append(".user_id = ?");
        }
        if (f.registerName() != null && !f.registerName().isBlank()) {
            sb.append(" AND ").append(alias).append(".cash_session_id IN (SELECT id FROM cash_sessions WHERE register_name = ?)");
        }
        return sb.toString();
    }

    private int bind(PreparedStatement ps, Filter f, int start) throws SQLException {
        int i = start;
        ps.setTimestamp(i++, Timestamp.valueOf(f.from().atStartOfDay()));
        ps.setTimestamp(i++, Timestamp.valueOf(f.to().plusDays(1).atStartOfDay()));
        if (f.userId() != null) {
            ps.setLong(i++, f.userId());
        }
        if (f.registerName() != null && !f.registerName().isBlank()) {
            ps.setString(i++, f.registerName());
        }
        return i;
    }

    public List<CashSessionDao.PaymentLine> paymentBreakdown(Filter f) throws SQLException {
        String sql = """
                SELECT s.payment_method, COUNT(*) AS cnt,
                       COALESCE(SUM(s.subtotal_base - s.discount_base), 0) AS net,
                       COALESCE(SUM(s.insurance_covered_base), 0) AS ins,
                       COALESCE(SUM(s.patient_due_base), 0) AS due
                FROM sales s""" + where(f, "s") + " GROUP BY s.payment_method ORDER BY net DESC";
        List<CashSessionDao.PaymentLine> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, f, 1);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    CashSessionDao.PaymentLine l = new CashSessionDao.PaymentLine();
                    l.method = PaymentMethod.valueOf(rs.getString("payment_method"));
                    l.salesCount = rs.getInt("cnt");
                    l.netRevenueBase = rs.getBigDecimal("net");
                    l.insuranceBase = rs.getBigDecimal("ins");
                    l.patientCollectedBase = rs.getBigDecimal("due");
                    list.add(l);
                }
            }
        }
        return list;
    }

    /** CA net par jour ; les jours sans vente sont completes a zero. */
    public List<DayRow> dailyRevenue(Filter f) throws SQLException {
        String sql = "SELECT DATE(s.sold_at) AS d, COALESCE(SUM(s.subtotal_base - s.discount_base), 0) AS net, COUNT(*) AS cnt FROM sales s"
                + where(f, "s") + " GROUP BY DATE(s.sold_at)";
        java.util.Map<LocalDate, DayRow> byDay = new java.util.HashMap<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, f, 1);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Date d = rs.getDate("d");
                    byDay.put(d.toLocalDate(), new DayRow(d.toLocalDate(), rs.getBigDecimal("net"), rs.getInt("cnt")));
                }
            }
        }
        List<DayRow> list = new ArrayList<>();
        for (LocalDate d = f.from(); !d.isAfter(f.to()); d = d.plusDays(1)) {
            list.add(byDay.getOrDefault(d, new DayRow(d, BigDecimal.ZERO, 0)));
        }
        return list;
    }

    /**
     * Marge par produit : CA des lignes (avant remise globale du ticket) moins cout d'achat des lots vendus.
     * Pour les ventes anterieures a l'enregistrement du cout, le cout est estime depuis le lot ou le prix d'achat.
     */
    public List<MarginRow> margins(Filter f) throws SQLException {
        String sql = """
                SELECT si.medication_id, MAX(si.medication_name_snapshot) AS name,
                       COALESCE(SUM(CASE WHEN si.sale_unit = 'UNITE' THEN 0 ELSE COALESCE(si.sold_quantity, si.quantity) END), 0) AS boxes,
                       COALESCE(SUM(CASE WHEN si.sale_unit = 'UNITE' THEN COALESCE(si.sold_quantity, si.quantity) ELSE 0 END), 0) AS units,
                       COALESCE(SUM(si.line_total_base), 0) AS revenue,
                       COALESCE(SUM(COALESCE(si.cost_total_base,
                           si.quantity * COALESCE(b.unit_cost_base, m.purchase_price_base) / GREATEST(m.units_per_box, 1))), 0) AS cost
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                JOIN medications m ON m.id = si.medication_id
                LEFT JOIN stock_batches b ON b.id = si.batch_id""" + where(f, "s") + """
                 GROUP BY si.medication_id
                 ORDER BY (COALESCE(SUM(si.line_total_base), 0) - COALESCE(SUM(COALESCE(si.cost_total_base,
                           si.quantity * COALESCE(b.unit_cost_base, m.purchase_price_base) / GREATEST(m.units_per_box, 1))), 0)) DESC
                """;
        List<MarginRow> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, f, 1);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MarginRow r = new MarginRow();
                    r.medicationId = rs.getLong("medication_id");
                    r.medicationName = rs.getString("name");
                    r.boxesSold = rs.getInt("boxes");
                    r.unitsSold = rs.getInt("units");
                    r.revenueBase = rs.getBigDecimal("revenue").setScale(2, RoundingMode.HALF_UP);
                    r.costBase = rs.getBigDecimal("cost").setScale(2, RoundingMode.HALF_UP);
                    list.add(r);
                }
            }
        }
        return list;
    }

    public List<SellerRow> sellers(Filter f) throws SQLException {
        String sql = """
                SELECT COALESCE(u.full_name, 'Inconnu') AS seller, COUNT(*) AS cnt,
                       COALESCE(SUM(s.subtotal_base - s.discount_base), 0) AS net
                FROM sales s LEFT JOIN users u ON u.id = s.user_id""" + where(f, "s") + " GROUP BY s.user_id, u.full_name ORDER BY net DESC";
        List<SellerRow> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, f, 1);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new SellerRow(rs.getString("seller"), rs.getInt("cnt"), rs.getBigDecimal("net")));
                }
            }
        }
        return list;
    }

    /** Detail des ventes de la periode (validees et annulees) pour export. */
    public List<SaleRow> salesDetail(Filter f) throws SQLException {
        String w = where(f, "s").replace("s.status = 'VALIDEE' AND ", "");
        String sql = """
                SELECT s.receipt_number, s.sold_at, u.full_name AS seller, cs.register_name, p.full_name AS patient,
                       ip.name AS insurance, s.payment_method, s.mobile_money_operator, s.subtotal_base, s.discount_base,
                       s.insurance_covered_base, s.patient_due_base, s.status
                FROM sales s
                LEFT JOIN users u ON u.id = s.user_id
                LEFT JOIN cash_sessions cs ON cs.id = s.cash_session_id
                LEFT JOIN patients p ON p.id = s.patient_id
                LEFT JOIN insurance_providers ip ON ip.id = s.insurance_provider_id""" + w + " ORDER BY s.sold_at";
        List<SaleRow> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, f, 1);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SaleRow r = new SaleRow();
                    r.receiptNumber = rs.getString("receipt_number");
                    Timestamp ts = rs.getTimestamp("sold_at");
                    r.soldAt = ts != null ? ts.toLocalDateTime() : null;
                    r.sellerName = rs.getString("seller");
                    r.registerName = rs.getString("register_name");
                    r.patientName = rs.getString("patient");
                    r.insuranceName = rs.getString("insurance");
                    r.paymentMethod = PaymentMethod.valueOf(rs.getString("payment_method"));
                    r.mobileMoneyOperator = rs.getString("mobile_money_operator");
                    r.subtotalBase = rs.getBigDecimal("subtotal_base");
                    r.discountBase = rs.getBigDecimal("discount_base");
                    r.insuranceBase = rs.getBigDecimal("insurance_covered_base");
                    r.patientDueBase = rs.getBigDecimal("patient_due_base");
                    r.status = rs.getString("status");
                    list.add(r);
                }
            }
        }
        return list;
    }

    public List<Option> userOptions() throws SQLException {
        List<Option> list = new ArrayList<>();
        list.add(new Option(null, "Tous les employes"));
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT id, full_name FROM users ORDER BY full_name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Option(rs.getLong(1), rs.getString(2)));
            }
        }
        return list;
    }

    public List<String> registerNames() throws SQLException {
        List<String> list = new ArrayList<>();
        list.add("Toutes les caisses");
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT DISTINCT register_name FROM cash_sessions ORDER BY register_name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(rs.getString(1));
            }
        }
        return list;
    }
}
