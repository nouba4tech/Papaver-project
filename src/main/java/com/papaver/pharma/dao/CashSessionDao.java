package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.CashSession;
import com.papaver.pharma.model.PaymentMethod;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Ouverture / cloture de caisse et recapitulatif des encaissements par mode de paiement.
 */
public class CashSessionDao {

    /** Ligne du recapitulatif par mode de paiement. */
    public static class PaymentLine {
        public PaymentMethod method;
        public int salesCount;
        /** CA net (apres remise), part assurance comprise. */
        public BigDecimal netRevenueBase = BigDecimal.ZERO;
        /** Part prise en charge par les assurances (a facturer). */
        public BigDecimal insuranceBase = BigDecimal.ZERO;
        /** Montant du par le patient (ce qui doit etre encaisse au comptoir). */
        public BigDecimal patientCollectedBase = BigDecimal.ZERO;
    }

    public static class SessionSummary {
        public CashSession session;
        public final List<PaymentLine> lines = new ArrayList<>();
        public int cancelledCount;
        public BigDecimal cancelledAmountBase = BigDecimal.ZERO;
        /** Fond de caisse + especes encaissees. */
        public BigDecimal expectedCashBase = BigDecimal.ZERO;
        public BigDecimal mixedAmountBase = BigDecimal.ZERO;

        public BigDecimal totalNet() {
            return lines.stream().map(l -> l.netRevenueBase).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public BigDecimal totalCollected() {
            return lines.stream().map(l -> l.patientCollectedBase).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public BigDecimal totalInsurance() {
            return lines.stream().map(l -> l.insuranceBase).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public int totalCount() {
            return lines.stream().mapToInt(l -> l.salesCount).sum();
        }
    }

    private static final String SELECT_SESSION = """
            SELECT cs.*, u.full_name AS user_name, cu.full_name AS closer_name
            FROM cash_sessions cs
            LEFT JOIN users u ON u.id = cs.user_id
            LEFT JOIN users cu ON cu.id = cs.closed_by_user_id
            """;

    public Optional<CashSession> findOpenSessionForUser(long userId) throws SQLException {
        String sql = SELECT_SESSION + " WHERE cs.status = 'OUVERTE' AND cs.user_id = ? ORDER BY cs.opened_at DESC LIMIT 1";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Optional<CashSession> findById(long id) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_SESSION + " WHERE cs.id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public List<CashSession> findSessions(int limit) throws SQLException {
        List<CashSession> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_SESSION + " ORDER BY cs.opened_at DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        }
        return list;
    }

    public CashSession openSession(String registerName, BigDecimal openingFloatBase, long userId) throws SQLException {
        String register = (registerName == null || registerName.isBlank()) ? "Caisse 1" : registerName.trim();
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement("""
                        SELECT cs.register_name, u.full_name, cs.user_id
                        FROM cash_sessions cs LEFT JOIN users u ON u.id = cs.user_id
                        WHERE cs.status = 'OUVERTE' AND (cs.user_id = ? OR cs.register_name = ?)
                        FOR UPDATE
                        """)) {
                    ps.setLong(1, userId);
                    ps.setString(2, register);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            if (rs.getLong("user_id") == userId) {
                                throw new SQLException("Vous avez deja une caisse ouverte (" + rs.getString("register_name") + ").");
                            }
                            throw new SQLException("La " + register + " est deja ouverte par " + rs.getString("full_name")
                                    + ". Choisissez une autre caisse ou faites-la cloturer.");
                        }
                    }
                }
                long id;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO cash_sessions (register_name, user_id, opening_float_base, status) VALUES (?, ?, ?, 'OUVERTE')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, register);
                    ps.setLong(2, userId);
                    ps.setBigDecimal(3, openingFloatBase != null ? openingFloatBase : BigDecimal.ZERO);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getLong(1);
                    }
                }
                conn.commit();
                return findById(id).orElseThrow();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    public SessionSummary computeSummary(long sessionId) throws SQLException {
        SessionSummary summary = new SessionSummary();
        summary.session = findById(sessionId).orElseThrow(() -> new SQLException("Session de caisse introuvable"));
        try (Connection conn = DatabaseConfig.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT payment_method, COUNT(*) AS cnt,
                           COALESCE(SUM(subtotal_base - discount_base), 0) AS net,
                           COALESCE(SUM(insurance_covered_base), 0) AS ins,
                           COALESCE(SUM(patient_due_base), 0) AS due
                    FROM sales
                    WHERE cash_session_id = ? AND status = 'VALIDEE'
                    GROUP BY payment_method
                    ORDER BY payment_method
                    """)) {
                ps.setLong(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        PaymentLine l = new PaymentLine();
                        l.method = PaymentMethod.valueOf(rs.getString("payment_method"));
                        l.salesCount = rs.getInt("cnt");
                        l.netRevenueBase = rs.getBigDecimal("net");
                        l.insuranceBase = rs.getBigDecimal("ins");
                        l.patientCollectedBase = rs.getBigDecimal("due");
                        summary.lines.add(l);
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT COUNT(*), COALESCE(SUM(subtotal_base - discount_base), 0)
                    FROM sales WHERE cash_session_id = ? AND status = 'ANNULEE'
                    """)) {
                ps.setLong(1, sessionId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        summary.cancelledCount = rs.getInt(1);
                        summary.cancelledAmountBase = rs.getBigDecimal(2);
                    }
                }
            }
        }
        BigDecimal cash = summary.lines.stream()
                .filter(l -> l.method == PaymentMethod.ESPECES)
                .map(l -> l.patientCollectedBase)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        summary.mixedAmountBase = summary.lines.stream()
                .filter(l -> l.method == PaymentMethod.MIXTE)
                .map(l -> l.patientCollectedBase)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        summary.expectedCashBase = summary.session.getOpeningFloatBase().add(cash);
        return summary;
    }

    /** Cloture la caisse : enregistre le montant compte, calcule l'ecart avec le theorique. */
    public CashSession closeSession(long sessionId, BigDecimal countedCashBase, String notes, Long closerUserId) throws SQLException {
        SessionSummary summary = computeSummary(sessionId);
        if (!summary.session.isOpen()) {
            throw new SQLException("Cette caisse est deja cloturee.");
        }
        BigDecimal counted = countedCashBase != null ? countedCashBase : BigDecimal.ZERO;
        BigDecimal diff = counted.subtract(summary.expectedCashBase);
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                     UPDATE cash_sessions
                     SET status = 'CLOTUREE', closed_at = CURRENT_TIMESTAMP, closed_by_user_id = ?,
                         expected_cash_base = ?, counted_cash_base = ?, difference_base = ?, notes = ?
                     WHERE id = ? AND status = 'OUVERTE'
                     """)) {
            if (closerUserId != null) {
                ps.setLong(1, closerUserId);
            } else {
                ps.setNull(1, Types.BIGINT);
            }
            ps.setBigDecimal(2, summary.expectedCashBase);
            ps.setBigDecimal(3, counted);
            ps.setBigDecimal(4, diff);
            ps.setString(5, notes);
            ps.setLong(6, sessionId);
            if (ps.executeUpdate() == 0) {
                throw new SQLException("Cloture impossible : la caisse n'est plus ouverte.");
            }
        }
        return findById(sessionId).orElseThrow();
    }

    private CashSession map(ResultSet rs) throws SQLException {
        CashSession s = new CashSession();
        s.setId(rs.getLong("id"));
        s.setRegisterName(rs.getString("register_name"));
        long uid = rs.getLong("user_id");
        s.setUserId(rs.wasNull() ? null : uid);
        s.setUserName(rs.getString("user_name"));
        Timestamp opened = rs.getTimestamp("opened_at");
        s.setOpenedAt(opened != null ? opened.toLocalDateTime() : null);
        s.setOpeningFloatBase(rs.getBigDecimal("opening_float_base"));
        Timestamp closed = rs.getTimestamp("closed_at");
        s.setClosedAt(closed != null ? closed.toLocalDateTime() : null);
        s.setClosedByName(rs.getString("closer_name"));
        s.setExpectedCashBase(rs.getBigDecimal("expected_cash_base"));
        s.setCountedCashBase(rs.getBigDecimal("counted_cash_base"));
        s.setDifferenceBase(rs.getBigDecimal("difference_base"));
        s.setNotes(rs.getString("notes"));
        s.setStatus(CashSession.Status.valueOf(rs.getString("status")));
        return s;
    }
}
