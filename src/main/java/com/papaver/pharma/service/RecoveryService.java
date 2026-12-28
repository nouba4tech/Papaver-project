package com.papaver.pharma.service;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.config.PasswordHasher;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.dao.UserDao;
import com.papaver.pharma.model.Role;
import com.papaver.pharma.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Mot de passe administrateur oublie : identifiant, e-mail et numero de CNI doivent correspondre a
 * ceux enregistres. La photo de la CNI est conservee comme preuve, elle n'est pas comparee.
 * Apres plusieurs erreurs, la recuperation est bloquee un moment.
 */
public class RecoveryService {
    static final int MAX_ATTEMPTS = 5;
    static final long LOCK_MILLIS = 15 * 60_000L;
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}");
    private static final String NO_MATCH = "Ces informations ne correspondent pas à celles du compte administrateur.";

    private final UserDao userDao = new UserDao();
    private final SaleAndAuditDao auditDao = new SaleAndAuditDao();

    static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Le numero de CNI se compare sans espaces, tirets ni casse. */
    static String normalizeIdNumber(String number) {
        return number == null ? "" : number.replaceAll("[^\\p{L}\\p{Nd}]", "").toUpperCase(Locale.ROOT);
    }

    /** A verifier avant de creer le compte, pour ne pas creer un compte sans recuperation. */
    public static void check(String email, String idNumber, byte[] idPhoto) {
        if (!EMAIL.matcher(normalizeEmail(email)).matches()) {
            throw new IllegalArgumentException("Indiquez une adresse e-mail valide.");
        }
        if (normalizeIdNumber(idNumber).length() < 5) {
            throw new IllegalArgumentException("Indiquez le numéro de votre CNI (5 caractères au moins).");
        }
        if (idPhoto == null || idPhoto.length == 0) {
            throw new IllegalArgumentException("Ajoutez la photo de votre CNI.");
        }
    }

    public boolean isConfigured(long userId) throws SQLException {
        try (Connection c = DatabaseConfig.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT 1 FROM admin_recovery WHERE user_id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void save(String username, String email, String idNumber, byte[] idPhoto) throws SQLException {
        check(email, idNumber, idPhoto);
        User admin = userDao.findByUsername(username.trim())
                .filter(u -> u.getRole() == Role.ADMIN)
                .orElseThrow(() -> new IllegalArgumentException("Réservé au compte administrateur."));
        String sql = "REPLACE INTO admin_recovery (user_id, email_hash, id_number_hash, id_photo) VALUES (?, ?, ?, ?)";
        try (Connection c = DatabaseConfig.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, admin.getId());
            ps.setString(2, PasswordHasher.hash(normalizeEmail(email)));
            ps.setString(3, PasswordHasher.hash(normalizeIdNumber(idNumber)));
            ps.setBytes(4, idPhoto);
            ps.executeUpdate();
        }
        auditDao.recordAuditLog(admin.getId(), admin.getUsername(), "SET_RECOVERY", "USER",
                String.valueOf(admin.getId()), "Informations de recuperation enregistrees");
    }

    public void resetPassword(String username, String email, String idNumber, byte[] idPhoto, String newPassword)
            throws SQLException {
        check(email, idNumber, idPhoto);
        AuthService.checkNewPassword(newPassword);
        User admin = userDao.findByUsername(username == null ? "" : username.trim())
                .filter(u -> u.isActive() && u.getRole() == Role.ADMIN)
                .orElseThrow(() -> new IllegalArgumentException(NO_MATCH));

        String emailHash;
        String idHash;
        int failed;
        long lockedUntil;
        try (Connection c = DatabaseConfig.getConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT email_hash, id_number_hash, failed_attempts, locked_until FROM admin_recovery WHERE user_id = ?")) {
            ps.setLong(1, admin.getId());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException("Aucune information de récupération n'a été enregistrée "
                            + "pour ce compte. Contactez le support.");
                }
                emailHash = rs.getString(1);
                idHash = rs.getString(2);
                failed = rs.getInt(3);
                lockedUntil = rs.getLong(4);
            }
        }
        long now = System.currentTimeMillis();
        if (lockedUntil > now) {
            throw new IllegalArgumentException("Trop d'essais : réessayez dans "
                    + ((lockedUntil - now) / 60_000 + 1) + " minute(s).");
        }
        boolean emailOk = PasswordHasher.verify(normalizeEmail(email), emailHash);
        boolean idOk = PasswordHasher.verify(normalizeIdNumber(idNumber), idHash);
        if (!emailOk || !idOk) {
            failed++;
            try (Connection c = DatabaseConfig.getConnection(); PreparedStatement ps = c.prepareStatement(
                    "UPDATE admin_recovery SET failed_attempts = ?, locked_until = ? WHERE user_id = ?")) {
                ps.setInt(1, failed >= MAX_ATTEMPTS ? 0 : failed);
                ps.setLong(2, failed >= MAX_ATTEMPTS ? now + LOCK_MILLIS : 0);
                ps.setLong(3, admin.getId());
                ps.executeUpdate();
            }
            auditDao.recordAuditLog(admin.getId(), admin.getUsername(), "RECOVERY_FAILED", "USER",
                    String.valueOf(admin.getId()), "Recuperation de mot de passe refusee");
            throw new IllegalArgumentException(NO_MATCH);
        }
        userDao.updatePasswordHash(admin.getId(), PasswordHasher.hash(newPassword));
        try (Connection c = DatabaseConfig.getConnection(); PreparedStatement ps = c.prepareStatement(
                "UPDATE admin_recovery SET failed_attempts = 0, locked_until = 0, last_recovery_photo = ? WHERE user_id = ?")) {
            ps.setBytes(1, idPhoto);
            ps.setLong(2, admin.getId());
            ps.executeUpdate();
        }
        auditDao.recordAuditLog(admin.getId(), admin.getUsername(), "RECOVER_PASSWORD", "USER",
                String.valueOf(admin.getId()), "Mot de passe reinitialise avec e-mail et CNI");
    }
}
