package com.papaver.pharma.config;

import com.papaver.pharma.model.Currency;
import com.papaver.pharma.model.PharmacySettings;
import com.papaver.pharma.model.User;

import java.math.BigDecimal;

/**
 * Contexte de session courant (utilisateur connecté, devise active, mode hors-ligne simulé/réel).
 */
public final class AppSession {
    private static User currentUser;
    private static Currency activeCurrency;
    private static PharmacySettings pharmacySettings;
    private static boolean forceOfflineMode = false;
    private static Long currentCashSessionId;
    private static String currentRegisterName;

    private AppSession() {
    }

    public static Long getCurrentCashSessionId() { return currentCashSessionId; }
    public static String getCurrentRegisterName() { return currentRegisterName; }
    public static void setCurrentCashSession(Long sessionId, String registerName) {
        currentCashSessionId = sessionId;
        currentRegisterName = registerName;
    }

    public static User getCurrentUser() {
        return currentUser;
    }

    public static void setCurrentUser(User user) {
        currentUser = user;
    }

    public static Currency getActiveCurrency() {
        if (activeCurrency == null) {
            return new Currency("XOF", "Franc CFA BCEAO", "FCFA", BigDecimal.ONE, 0, true);
        }
        return activeCurrency;
    }

    public static void setActiveCurrency(Currency currency) {
        activeCurrency = currency;
    }

    public static PharmacySettings getPharmacySettings() {
        if (pharmacySettings == null) {
            PharmacySettings fallback = new PharmacySettings();
            fallback.setPharmacyName("PHARMACIE PAPAVER - Dr NGUEYANOUBA K. IDDO");
            fallback.setAddress("Qtier Ardep-Djoumal, Avenue Goukouni Weddeye");
            fallback.setPhone("63 52 16 49 - 30 39 30 27");
            fallback.setDefaultCurrencyCode("XAF");
            fallback.setReceiptFooter("Merci de votre confiance.");
            return fallback;
        }
        return pharmacySettings;
    }

    public static void setPharmacySettings(PharmacySettings settings) {
        pharmacySettings = settings;
    }

    public static boolean isForceOfflineMode() {
        return forceOfflineMode;
    }

    public static void setForceOfflineMode(boolean forceOffline) {
        forceOfflineMode = forceOffline;
    }

    public static void clear() {
        currentUser = null;
        currentCashSessionId = null;
        currentRegisterName = null;
    }
}
