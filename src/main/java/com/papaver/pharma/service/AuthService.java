package com.papaver.pharma.service;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.PasswordHasher;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.dao.UserDao;
import com.papaver.pharma.model.Role;
import com.papaver.pharma.model.User;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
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

    /** Vrai si le compte a encore un mot de passe d'exemple public. */
    public static boolean hasExamplePassword(User user) {
        for (String p : EXAMPLE_PASSWORDS) {
            if (PasswordHasher.verify(p, user.getPasswordHash())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Premier lancement : aucun compte actif avec un vrai mot de passe. C'est le cas d'une base
     * neuve, mais aussi d'une base qui n'a encore que les anciens comptes d'exemple.
     */
    public boolean needsFirstAdmin() throws SQLException {
        return needsFirstAdmin(userDao.findAll());
    }

    static boolean needsFirstAdmin(List<User> users) {
        return users.stream().noneMatch(u -> u.isActive() && !hasExamplePassword(u));
    }

    /**
     * Cree l'unique administrateur du premier lancement. Les anciens comptes d'exemple sont
     * desactives (pas supprimes : l'historique des ventes reste) ; l'administrateur pourra les
     * reactiver avec un nouveau mot de passe dans Parametres > Equipe & Roles.
     */
    public void createFirstAdmin(String fullName, String username, String rawPassword) throws SQLException {
        if (fullName.isBlank() || username.isBlank()) {
            throw new IllegalArgumentException("Indiquez votre nom et un identifiant.");
        }
        checkNewPassword(rawPassword);
        List<User> users = userDao.findAll();
        if (!needsFirstAdmin(users)) {
            throw new IllegalArgumentException("Un compte existe déjà : connectez-vous.");
        }
        String login = username.trim();
        String hash = PasswordHasher.hash(rawPassword);
        Optional<User> existing = users.stream().filter(u -> u.getUsername().equalsIgnoreCase(login)).findFirst();
        long adminId;
        if (existing.isPresent()) {
            // ancien compte d'exemple ou desactive du meme nom : il devient l'administrateur
            adminId = existing.get().getId();
            userDao.updateRoleAndStatus(adminId, fullName.trim(), Role.ADMIN, true);
            userDao.updatePasswordHash(adminId, hash);
        } else {
            User admin = new User();
            admin.setFullName(fullName.trim());
            admin.setUsername(login);
            admin.setPasswordHash(hash);
            admin.setRole(Role.ADMIN);
            admin.setActive(true);
            adminId = userDao.create(admin).getId();
        }
        for (User u : users) {
            if (u.getId() != adminId && u.isActive()) {
                userDao.updateRoleAndStatus(u.getId(), u.getFullName(), u.getRole(), false);
            }
        }
        auditDao.recordAuditLog(adminId, login, "CREATE_ADMIN", "USER", String.valueOf(adminId),
                "Compte administrateur du premier lancement");
    }

    // ------------------------------------------------------------------ gestion de l'equipe

    /** Nouveau compte cree par l'administrateur. */
    public User createUser(String fullName, String username, String rawPassword, Role role) throws SQLException {
        if (fullName == null || fullName.isBlank() || username == null || username.isBlank()) {
            throw new IllegalArgumentException("Indiquez le nom complet et l'identifiant.");
        }
        if (!username.trim().matches("[A-Za-z0-9._-]{3,30}")) {
            throw new IllegalArgumentException("Identifiant : 3 à 30 caractères, lettres, chiffres, point, tiret ou souligné, sans espace.");
        }
        checkNewRole(null, role);
        checkNewPassword(rawPassword);
        if (userDao.findByUsername(username.trim()).isPresent()) {
            throw new IllegalArgumentException("L'identifiant « " + username.trim() + " » est déjà utilisé.");
        }
        User u = new User();
        u.setFullName(fullName.trim());
        u.setUsername(username.trim());
        u.setPasswordHash(PasswordHasher.hash(rawPassword));
        u.setRole(role);
        u.setActive(true);
        userDao.create(u);
        audit("CREATE_USER", u, "Compte cree (" + role.getLabel() + ")");
        return u;
    }

    /**
     * Modifie un compte. Il reste toujours au moins un administrateur actif ;
     * un mot de passe vide laisse l'ancien.
     */
    public void updateUser(User user, String fullName, Role role, boolean active, String newRawPassword) throws SQLException {
        checkNewRole(user.getRole(), role);
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Indiquez le nom complet.");
        }
        boolean losesAdmin = user.getRole() == Role.ADMIN && user.isActive() && (role != Role.ADMIN || !active);
        if (losesAdmin) {
            long otherAdmins = userDao.findAll().stream()
                    .filter(u -> u.getId() != user.getId() && u.isActive() && u.getRole() == Role.ADMIN).count();
            if (otherAdmins == 0) {
                throw new IllegalArgumentException("C'est le seul administrateur actif : nommez-en un autre avant.");
            }
        }
        boolean newPassword = newRawPassword != null && !newRawPassword.isEmpty();
        if (newPassword) {
            checkNewPassword(newRawPassword);
        }
        userDao.updateRoleAndStatus(user.getId(), fullName.trim(), role, active);
        if (newPassword) {
            userDao.updatePasswordHash(user.getId(), PasswordHasher.hash(newRawPassword));
        }
        audit("UPDATE_USER", user, role.getLabel() + (active ? ", actif" : ", desactive")
                + (newPassword ? ", nouveau mot de passe" : ""));
    }

    /** Un seul administrateur : celui du premier lancement. Personne d'autre ne le devient ensuite. */
    static void checkNewRole(Role current, Role wanted) {
        if (wanted == Role.ADMIN && current != Role.ADMIN) {
            throw new IllegalArgumentException("Il n'y a qu'un compte administrateur : choisissez un autre rôle.");
        }
    }

    private void audit(String action, User target, String details) throws SQLException {
        User me = AppSession.getCurrentUser();
        auditDao.recordAuditLog(me != null ? me.getId() : null, me != null ? me.getUsername() : null,
                action, "USER", String.valueOf(target.getId()), target.getUsername() + " : " + details);
    }

    public void changePassword(User user, String rawPassword) throws SQLException {
        checkNewPassword(rawPassword);
        String hash = PasswordHasher.hash(rawPassword);
        userDao.updatePasswordHash(user.getId(), hash);
        user.setPasswordHash(hash);
        auditDao.recordAuditLog(user.getId(), user.getUsername(), "CHANGE_PASSWORD", "USER",
                String.valueOf(user.getId()), "Mot de passe d'exemple remplace");
    }

    public static void checkNewPassword(String rawPassword) {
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
