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
