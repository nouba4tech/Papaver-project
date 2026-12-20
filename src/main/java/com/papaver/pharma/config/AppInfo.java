package com.papaver.pharma.config;

import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/** Version de l'application et coordonnees du support (papaver.properties). */
public final class AppInfo {

    private static final Properties PROPS = new Properties();

    static {
        try (InputStream in = AppInfo.class.getResourceAsStream("/papaver.properties")) {
            if (in != null) {
                PROPS.load(in);
            }
        } catch (Exception ignored) {
            // valeurs par defaut
        }
    }

    private AppInfo() {
    }

    /** Version injectee par l'installateur (-Dpapaver.version) ; "dev" en developpement. */
    public static String version() {
        return System.getProperty("papaver.version", "dev");
    }

    public static boolean isInstalledBuild() {
        return !"dev".equals(version());
    }

    /** Depot GitHub ou sont publiees les versions (owner/nom). */
    public static String updateRepository() {
        return PROPS.getProperty("update.repository", "nouba4tech/Papaver-project").trim();
    }

    public static String supportPhone() {
        return PROPS.getProperty("support.phone", "").trim();
    }

    public static String supportEmail() {
        return PROPS.getProperty("support.email", "").trim();
    }

    /** Numeros WhatsApp au format international, tels qu'affiches (liste vide = aucun bouton). */
    public static List<String> supportWhatsapp() {
        return Arrays.stream(PROPS.getProperty("support.whatsapp", "").split(","))
                .map(String::trim)
                .filter(n -> !n.isEmpty())
                .toList();
    }

    /** Ligne de contact du support, prete a afficher. */
    public static String supportContactLine() {
        String phone = supportPhone();
        String email = supportEmail();
        if (phone.isEmpty() && email.isEmpty()) {
            return "Contactez votre fournisseur Papaver-Pharma.";
        }
        StringBuilder sb = new StringBuilder("Contactez le support");
        if (!phone.isEmpty()) {
            sb.append(" au ").append(phone);
        }
        if (!email.isEmpty()) {
            sb.append(phone.isEmpty() ? " : " : " ou ").append(email);
        }
        sb.append('.');
        return sb.toString();
    }
}
