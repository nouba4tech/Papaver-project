package com.papaver.pharma.service;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.PasswordHasher;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.dao.UserDao;
import com.papaver.pharma.model.Role;
import com.papaver.pharma.model.User;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

public class AuthService {
    private final UserDao userDao = new UserDao();
    private final SaleAndAuditDao auditDao = new SaleAndAuditDao();

    public Optional<User> authenticate(String username, String rawPassword) throws SQLException {
        if (username == null || username.isBlank() || rawPassword == null) {
            return Optional.empty();
        }
        Optional<User> opt = userDao.findByUsername(username.trim());
        if (opt.isEmpty()) {
            return Optional.empty();
        }
        User user = opt.get();
        if (!user.isActive() || !PasswordHasher.verify(rawPassword, user.getPasswordHash())) {
            return Optional.empty();
        }
        AppSession.setCurrentUser(user);
        auditDao.recordAuditLog(user.getId(), user.getUsername(), "LOGIN", "USER",
                String.valueOf(user.getId()), "Connexion reussie");
        return Optional.of(user);
    }

    // ------------------------------------------------------------------ mots de passe

    /** Mots de passe des anciens comptes d'exemple : publics, donc a remplacer. */
    private static final Set<String> EXAMPLE_PASSWORDS = Set.of("admin123", "pharma123", "caisse123", "stock123");
    private static final int MIN_PASSWORD_LENGTH = 8;

    public static boolean isExamplePassword(String rawPassword) {
        return EXAMPLE_PASSWORDS.contains(rawPassword);
    }

    /** Vrai si la base n'a encore aucun compte (premier lancement). */
    public boolean needsFirstAdmin() throws SQLException {
        return userDao.findAll().isEmpty();
    }

    public void createFirstAdmin(String fullName, String username, String rawPassword) throws SQLException {
        if (fullName.isBlank() || username.isBlank()) {
            throw new IllegalArgumentException("Indiquez votre nom et un identifiant.");
        }
        checkNewPassword(rawPassword);
        if (!needsFirstAdmin()) {
            throw new IllegalArgumentException("Un compte existe déjà : connectez-vous.");
        }
        User admin = new User();
        admin.setFullName(fullName.trim());
        admin.setUsername(username.trim());
        admin.setPasswordHash(PasswordHasher.hash(rawPassword));
        admin.setRole(Role.ADMIN);
        admin.setActive(true);
        userDao.create(admin);
    }

    public void changePassword(User user, String rawPassword) throws SQLException {
        checkNewPassword(rawPassword);
        String hash = PasswordHasher.hash(rawPassword);
        userDao.updatePasswordHash(user.getId(), hash);
        user.setPasswordHash(hash);
        auditDao.recordAuditLog(user.getId(), user.getUsername(), "CHANGE_PASSWORD", "USER",
                String.valueOf(user.getId()), "Mot de passe d'exemple remplace");
    }

    static void checkNewPassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < MIN_PASSWORD_LENGTH || rawPassword.isBlank()) {
            throw new IllegalArgumentException("Choisissez un mot de passe d'au moins " + MIN_PASSWORD_LENGTH + " caractères.");
        }
        if (isExamplePassword(rawPassword)) {
            throw new IllegalArgumentException("Ce mot de passe est un exemple connu : choisissez-en un autre.");
        }
    }

    // ------------------------------------------------------------------ droits par role
    //
    // ADMIN               tout
    // PHARMACIEN          tout sauf les parametres et les utilisateurs
    // CAISSIER            vente, caisse, patients ; stocks et rapports en lecture
    // GESTIONNAIRE_STOCK  stocks et grossistes ; rapports en lecture
    // CONSULTATION        tableau de bord, rapports et stocks en lecture

    private static boolean hasRole(User user, Role... roles) {
        return user != null && Arrays.asList(roles).contains(user.getRole());
    }

    /** Encaisser, tenir une caisse, gerer les patients, revoir les tickets. */
    public static boolean canSell(User user) {
        return hasRole(user, Role.ADMIN, Role.PHARMACIEN, Role.CAISSIER);
    }

    public static boolean canManageInventory(User user) {
        return hasRole(user, Role.ADMIN, Role.PHARMACIEN, Role.GESTIONNAIRE_STOCK);
    }

    /** Marges, valeur du stock, journal d'audit, assurances et facturation tiers-payant. */
    public static boolean canManageFinance(User user) {
        return hasRole(user, Role.ADMIN, Role.PHARMACIEN);
    }

    public static boolean canCancelSales(User user) {
        return hasRole(user, Role.ADMIN, Role.PHARMACIEN);
    }

    /** Parametres de l'officine, devises et comptes utilisateurs. */
    public static boolean canManageSettings(User user) {
        return hasRole(user, Role.ADMIN);
    }
}
