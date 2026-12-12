package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Facturation du tiers-payant : bordereaux par assureur/mutuelle, suivi des remboursements recus.
 */
public class InsuranceClaimDao {

    public static class Claim {
        public long id;
        public String claimNumber;
        public long insuranceProviderId;
        public String insuranceName;
        public LocalDate periodStart;
        public LocalDate periodEnd;
        public int salesCount;
        public BigDecimal totalClaimedBase = BigDecimal.ZERO;
        public BigDecimal totalPaidBase = BigDecimal.ZERO;
        public String status;
        public String notes;
        public LocalDateTime createdAt;
        public String createdBy;

        public BigDecimal remainingBase() {
            return totalClaimedBase.subtract(totalPaidBase).max(BigDecimal.ZERO);
        }

        public String statusLabel() {
            return switch (status) {
                case "PAYE" -> "Paye";
                case "PAYE_PARTIEL" -> "Paye partiellement";
                default -> "Emis - en attente";
            };
        }
    }

    /** Vente prise en charge (ligne de bordereau). */
    public static class ClaimLine {
        public long saleId;
        public String receiptNumber;
        public LocalDateTime soldAt;
        public String patientName;
        public String policyNumber;
        public BigDecimal netBase;
        public BigDecimal insuranceBase;
        public BigDecimal patientShareBase;
    }

    public static class Payment {
        public long id;
        public BigDecimal amountBase;
        public LocalDate paidOn;
        public String reference;
        public String userName;
    }

    /** Solde par organisme : non facture, facture non paye, deja rembourse. */
    public static class Balance {
        public long insuranceProviderId;
        public String insuranceName;
        public BigDecimal unbilledBase = BigDecimal.ZERO;
        public int unbilledCount;
        public BigDecimal billedOutstandingBase = BigDecimal.ZERO;
        public BigDecimal paidBase = BigDecimal.ZERO;
    }

    private static final String UNBILLED_WHERE = """
             WHERE s.insurance_provider_id = ? AND s.status = 'VALIDEE' AND s.insurance_covered_base > 0
               AND s.insurance_claim_id IS NULL AND s.sold_at >= ? AND s.sold_at < ?
            """;

    public List<ClaimLine> findUnbilledSales(long insuranceId, LocalDate from, LocalDate to) throws SQLException {
        String sql = lineSelect() + UNBILLED_WHERE + " ORDER BY s.sold_at";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, insuranceId);
            ps.setTimestamp(2, Timestamp.valueOf(from.atStartOfDay()));
            ps.setTimestamp(3, Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
            return readLines(ps);
        }
    }

    public List<ClaimLine> findClaimLines(long claimId) throws SQLException {
        String sql = lineSelect() + " WHERE s.insurance_claim_id = ? ORDER BY s.sold_at";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, claimId);
            return readLines(ps);
        }
    }

    private String lineSelect() {
        return """
                SELECT s.id, s.receipt_number, s.sold_at, p.full_name AS patient, p.policy_number,
                       (s.subtotal_base - s.discount_base) AS net, s.insurance_covered_base, s.patient_due_base
                FROM sales s
                LEFT JOIN patients p ON p.id = s.patient_id
                """;
    }

    private List<ClaimLine> readLines(PreparedStatement ps) throws SQLException {
        List<ClaimLine> list = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ClaimLine l = new ClaimLine();
                l.saleId = rs.getLong("id");
                l.receiptNumber = rs.getString("receipt_number");
                Timestamp ts = rs.getTimestamp("sold_at");
                l.soldAt = ts != null ? ts.toLocalDateTime() : null;
                l.patientName = rs.getString("patient");
                l.policyNumber = rs.getString("policy_number");
                l.netBase = rs.getBigDecimal("net");
                l.insuranceBase = rs.getBigDecimal("insurance_covered_base");
                l.patientShareBase = rs.getBigDecimal("patient_due_base");
                list.add(l);
            }
        }
        return list;
    }

    /** Cree un bordereau regroupant toutes les ventes non facturees de l'organisme sur la periode. */
    public Claim createClaim(long insuranceId, LocalDate from, LocalDate to, String notes, Long userId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String code;
                try (PreparedStatement ps = conn.prepareStatement("SELECT code FROM insurance_providers WHERE id = ?")) {
                    ps.setLong(1, insuranceId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Organisme introuvable.");
                        }
                        code = rs.getString(1);
                    }
                }
                int count;
                BigDecimal total;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT COUNT(*), COALESCE(SUM(s.insurance_covered_base), 0) FROM sales s" + UNBILLED_WHERE + " FOR UPDATE")) {
                    ps.setLong(1, insuranceId);
                    ps.setTimestamp(2, Timestamp.valueOf(from.atStartOfDay()));
                    ps.setTimestamp(3, Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        count = rs.getInt(1);
                        total = rs.getBigDecimal(2);
                    }
                }
                if (count == 0) {
                    throw new SQLException("Aucune vente a facturer pour cet organisme sur la periode.");
                }
                String number = "BRD-" + code.toUpperCase().replaceAll("[^A-Z0-9]", "") + "-"
                        + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                long claimId;
                try (PreparedStatement ps = conn.prepareStatement("""
                        INSERT INTO insurance_claims (claim_number, insurance_provider_id, period_start, period_end,
                            sales_count, total_claimed_base, notes, created_by_user_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, number);
                    ps.setLong(2, insuranceId);
                    ps.setDate(3, Date.valueOf(from));
                    ps.setDate(4, Date.valueOf(to));
                    ps.setInt(5, count);
                    ps.setBigDecimal(6, total);
                    ps.setString(7, notes);
                    if (userId != null) {
                        ps.setLong(8, userId);
                    } else {
                        ps.setNull(8, Types.BIGINT);
                    }
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        claimId = keys.getLong(1);
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE sales s SET s.insurance_claim_id = ?" + UNBILLED_WHERE)) {
                    ps.setLong(1, claimId);
                    ps.setLong(2, insuranceId);
                    ps.setTimestamp(3, Timestamp.valueOf(from.atStartOfDay()));
                    ps.setTimestamp(4, Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
                    ps.executeUpdate();
                }
                conn.commit();
                return findClaim(claimId);
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Annule un bordereau sans paiement : les ventes redeviennent facturables. */
    public void cancelClaim(long claimId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement("SELECT total_paid_base FROM insurance_claims WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, claimId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Bordereau introuvable.");
                        }
                        if (rs.getBigDecimal(1).signum() > 0) {
                            throw new SQLException("Ce bordereau a deja recu un paiement : il ne peut plus etre annule.");
                        }
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement("UPDATE sales SET insurance_claim_id = NULL WHERE insurance_claim_id = ?")) {
                    ps.setLong(1, claimId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM insurance_claims WHERE id = ?")) {
                    ps.setLong(1, claimId);
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Enregistre un remboursement recu ; met a jour le statut du bordereau. */
    public Claim recordPayment(long claimId, BigDecimal amountBase, LocalDate paidOn, String reference, Long userId) throws SQLException {
        if (amountBase == null || amountBase.signum() <= 0) {
            throw new SQLException("Le montant du remboursement doit etre positif.");
        }
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                BigDecimal claimed;
                BigDecimal paid;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT total_claimed_base, total_paid_base FROM insurance_claims WHERE id = ? FOR UPDATE")) {
                    ps.setLong(1, claimId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Bordereau introuvable.");
                        }
                        claimed = rs.getBigDecimal(1);
                        paid = rs.getBigDecimal(2);
                    }
                }
                if (paid.add(amountBase).compareTo(claimed) > 0) {
                    throw new SQLException("Le montant depasse le reste a percevoir sur ce bordereau.");
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO insurance_payments (claim_id, amount_base, paid_on, reference, user_id) VALUES (?, ?, ?, ?, ?)")) {
                    ps.setLong(1, claimId);
                    ps.setBigDecimal(2, amountBase);
                    ps.setDate(3, Date.valueOf(paidOn != null ? paidOn : LocalDate.now()));
                    ps.setString(4, reference);
                    if (userId != null) {
                        ps.setLong(5, userId);
                    } else {
                        ps.setNull(5, Types.BIGINT);
                    }
                    ps.executeUpdate();
                }
                BigDecimal newPaid = paid.add(amountBase);
                String status = newPaid.compareTo(claimed) >= 0 ? "PAYE" : "PAYE_PARTIEL";
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE insurance_claims SET total_paid_base = ?, status = ? WHERE id = ?")) {
                    ps.setBigDecimal(1, newPaid);
                    ps.setString(2, status);
                    ps.setLong(3, claimId);
                    ps.executeUpdate();
                }
                conn.commit();
                return findClaim(claimId);
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    public List<Claim> findClaims(Long insuranceIdOrNull) throws SQLException {
        String sql = claimSelect() + (insuranceIdOrNull != null ? " WHERE c.insurance_provider_id = ?" : "")
                + " ORDER BY c.created_at DESC";
        List<Claim> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (insuranceIdOrNull != null) {
                ps.setLong(1, insuranceIdOrNull);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapClaim(rs));
                }
            }
        }
        return list;
    }

    public Claim findClaim(long id) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(claimSelect() + " WHERE c.id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Bordereau introuvable.");
                }
                return mapClaim(rs);
            }
        }
    }

    public List<Payment> findPayments(long claimId) throws SQLException {
        List<Payment> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     SELECT ip.id, ip.amount_base, ip.paid_on, ip.reference, u.full_name
                     FROM insurance_payments ip LEFT JOIN users u ON u.id = ip.user_id
                     WHERE ip.claim_id = ? ORDER BY ip.paid_on, ip.id
                     """)) {
            ps.setLong(1, claimId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Payment p = new Payment();
                    p.id = rs.getLong(1);
                    p.amountBase = rs.getBigDecimal(2);
                    p.paidOn = rs.getDate(3).toLocalDate();
                    p.reference = rs.getString(4);
                    p.userName = rs.getString(5);
                    list.add(p);
                }
            }
        }
        return list;
    }

    public List<Balance> findBalances() throws SQLException {
        String sql = """
                SELECT ip.id, ip.name,
                       COALESCE((SELECT SUM(s.insurance_covered_base) FROM sales s
                                 WHERE s.insurance_provider_id = ip.id AND s.status = 'VALIDEE'
                                   AND s.insurance_covered_base > 0 AND s.insurance_claim_id IS NULL), 0) AS unbilled,
                       (SELECT COUNT(*) FROM sales s
                                 WHERE s.insurance_provider_id = ip.id AND s.status = 'VALIDEE'
                                   AND s.insurance_covered_base > 0 AND s.insurance_claim_id IS NULL) AS unbilled_cnt,
                       COALESCE((SELECT SUM(c.total_claimed_base - c.total_paid_base) FROM insurance_claims c
                                 WHERE c.insurance_provider_id = ip.id), 0) AS outstanding,
                       COALESCE((SELECT SUM(c.total_paid_base) FROM insurance_claims c
                                 WHERE c.insurance_provider_id = ip.id), 0) AS paid
                FROM insurance_providers ip
                ORDER BY ip.name
                """;
        List<Balance> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Balance b = new Balance();
                b.insuranceProviderId = rs.getLong(1);
                b.insuranceName = rs.getString(2);
                b.unbilledBase = rs.getBigDecimal(3);
                b.unbilledCount = rs.getInt(4);
                b.billedOutstandingBase = rs.getBigDecimal(5);
                b.paidBase = rs.getBigDecimal(6);
                list.add(b);
            }
        }
        return list;
    }

    private String claimSelect() {
        return """
                SELECT c.*, ip.name AS insurance_name, u.full_name AS creator
                FROM insurance_claims c
                JOIN insurance_providers ip ON ip.id = c.insurance_provider_id
                LEFT JOIN users u ON u.id = c.created_by_user_id
                """;
    }

    private Claim mapClaim(ResultSet rs) throws SQLException {
        Claim c = new Claim();
        c.id = rs.getLong("id");
        c.claimNumber = rs.getString("claim_number");
        c.insuranceProviderId = rs.getLong("insurance_provider_id");
        c.insuranceName = rs.getString("insurance_name");
        c.periodStart = rs.getDate("period_start").toLocalDate();
        c.periodEnd = rs.getDate("period_end").toLocalDate();
        c.salesCount = rs.getInt("sales_count");
        c.totalClaimedBase = rs.getBigDecimal("total_claimed_base");
        c.totalPaidBase = rs.getBigDecimal("total_paid_base");
        c.status = rs.getString("status");
        c.notes = rs.getString("notes");
        Timestamp ts = rs.getTimestamp("created_at");
        c.createdAt = ts != null ? ts.toLocalDateTime() : null;
        c.createdBy = rs.getString("creator");
        return c;
    }
}
