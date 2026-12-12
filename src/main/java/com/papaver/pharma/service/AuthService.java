package com.papaver.pharma.service;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.PasswordHasher;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.dao.UserDao;
import com.papaver.pharma.model.Role;
import com.papaver.pharma.model.User;

import java.sql.SQLException;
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

    public static boolean canManageInventory(User user) {
        return user != null && (user.getRole() == Role.ADMIN
                || user.getRole() == Role.PHARMACIEN
                || user.getRole() == Role.GESTIONNAIRE_STOCK);
    }

    public static boolean canManageSettings(User user) {
        return user != null && (user.getRole() == Role.ADMIN || user.getRole() == Role.PHARMACIEN);
    }

    public static boolean canCancelSales(User user) {
        return user != null && (user.getRole() == Role.ADMIN || user.getRole() == Role.PHARMACIEN);
    }
}
