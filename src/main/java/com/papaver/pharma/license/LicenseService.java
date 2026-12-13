package com.papaver.pharma.license;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Properties;
import java.util.function.BiFunction;
import java.util.prefs.Preferences;

/**
 * Essai gratuit de 15 jours, puis licence annuelle activee par un code du support.
 *
 * <p>La date de premiere utilisation est gardee a deux endroits (registre Windows
 * et fichier du profil) : desinstaller / reinstaller ne relance pas l'essai.
 * Un recul de l'horloge du PC est detecte.</p>
 */
public final class LicenseService {
    private static final Logger LOG = LoggerFactory.getLogger(LicenseService.class);

    public static final int TRIAL_DAYS = 15;
    /** Alerte de renouvellement affichee ce nombre de jours avant la fin de licence. */
    public static final int RENEWAL_WARNING_DAYS = 30;

    private static final String K_FIRST_RUN = "firstRunEpochDay";
    private static final String K_LAST_SEEN = "lastSeenEpochDay";
    private static final String K_CODE = "activationCode";

    public enum Kind { TRIAL, ACTIVE, TRIAL_EXPIRED, LICENSE_EXPIRED, CLOCK_TAMPERED }

    /** Etat de la licence a un instant donne. */
    public record Status(Kind kind, int daysLeft, LocalDate expiry) {
        public boolean isBlocked() {
            return kind == Kind.TRIAL_EXPIRED || kind == Kind.LICENSE_EXPIRED || kind == Kind.CLOCK_TAMPERED;
        }

        /** Faut-il afficher le bandeau (essai en cours, ou licence bientot a renouveler) ? */
        public boolean needsBanner() {
            return kind == Kind.TRIAL || (kind == Kind.ACTIVE && daysLeft <= RENEWAL_WARNING_DAYS);
        }
    }

    private final Preferences prefs;
    private final Path file;
    private final String machineId;
    private final BiFunction<String, String, Optional<LocalDate>> verifier;

    public LicenseService() {
        this(Preferences.userRoot().node("com/papaver/pharma/licence"),
                Path.of(System.getProperty("user.home"), ".papaver-pharma", "licence.properties"),
                MachineId.get(), LicenseCodec::verify);
    }

    LicenseService(Preferences prefs, Path file, String machineId,
                   BiFunction<String, String, Optional<LocalDate>> verifier) {
        this.prefs = prefs;
        this.file = file;
        this.machineId = machineId;
        this.verifier = verifier;
    }

    public String machineId() {
        return machineId;
    }

    public Status status() {
        return status(LocalDate.now());
    }

    synchronized Status status(LocalDate today) {
        Properties fileProps = readFile();
        long now = today.toEpochDay();

        long firstRun = min(prefs.getLong(K_FIRST_RUN, Long.MAX_VALUE), parseLong(fileProps.getProperty(K_FIRST_RUN)));
        if (firstRun == Long.MAX_VALUE) {
            firstRun = now;
        }
        long lastSeen = Math.max(prefs.getLong(K_LAST_SEEN, Long.MIN_VALUE), parseLongOr(fileProps.getProperty(K_LAST_SEEN), Long.MIN_VALUE));

        // Horloge reculee de plus d'un jour : on bloque jusqu'a correction de la date.
        boolean tampered = lastSeen != Long.MIN_VALUE && now < lastSeen - 1;
        persist(firstRun, tampered ? lastSeen : Math.max(now, lastSeen), storedCode(fileProps));
        if (tampered) {
            return new Status(Kind.CLOCK_TAMPERED, 0, null);
        }

        String code = storedCode(fileProps);
        if (code != null) {
            Optional<LocalDate> expiry = verifier.apply(code, machineId);
            if (expiry.isPresent()) {
                int left = (int) ChronoUnit.DAYS.between(today, expiry.get());
                if (left >= 0) {
                    return new Status(Kind.ACTIVE, left, expiry.get());
                }
                return new Status(Kind.LICENSE_EXPIRED, 0, expiry.get());
            }
        }

        int trialLeft = (int) (TRIAL_DAYS - (now - firstRun));
        if (trialLeft > 0) {
            return new Status(Kind.TRIAL, trialLeft, LocalDate.ofEpochDay(firstRun + TRIAL_DAYS));
        }
        return new Status(Kind.TRIAL_EXPIRED, 0, LocalDate.ofEpochDay(firstRun + TRIAL_DAYS));
    }

    /**
     * Enregistre un code s'il est valide pour ce poste et pas deja expire.
     * @return la date de fin de licence, ou vide si le code est refuse.
     */
    public Optional<LocalDate> activate(String code) {
        return activate(code, LocalDate.now());
    }

    synchronized Optional<LocalDate> activate(String code, LocalDate today) {
        Optional<LocalDate> expiry = verifier.apply(code, machineId);
        if (expiry.isEmpty() || expiry.get().isBefore(today)) {
            return Optional.empty();
        }
        Properties fileProps = readFile();
        long firstRun = min(prefs.getLong(K_FIRST_RUN, Long.MAX_VALUE), parseLong(fileProps.getProperty(K_FIRST_RUN)));
        if (firstRun == Long.MAX_VALUE) {
            firstRun = today.toEpochDay();
        }
        long lastSeen = Math.max(today.toEpochDay(), prefs.getLong(K_LAST_SEEN, Long.MIN_VALUE));
        persist(firstRun, lastSeen, LicenseCodec.normalize(code));
        LOG.info("Licence activee jusqu'au {}", expiry.get());
        return expiry;
    }

    private String storedCode(Properties fileProps) {
        String code = prefs.get(K_CODE, null);
        if (code == null || code.isBlank()) {
            code = fileProps.getProperty(K_CODE);
        }
        return code == null || code.isBlank() ? null : code;
    }

    private void persist(long firstRun, long lastSeen, String code) {
        prefs.putLong(K_FIRST_RUN, firstRun);
        prefs.putLong(K_LAST_SEEN, lastSeen);
        if (code != null) {
            prefs.put(K_CODE, code);
        }
        try {
            prefs.flush();
        } catch (Exception e) {
            LOG.warn("Ecriture licence (registre) impossible: {}", e.getMessage());
        }
        Properties p = new Properties();
        p.setProperty(K_FIRST_RUN, Long.toString(firstRun));
        p.setProperty(K_LAST_SEEN, Long.toString(lastSeen));
        if (code != null) {
            p.setProperty(K_CODE, code);
        }
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "Papaver-Pharma");
            }
        } catch (Exception e) {
            LOG.warn("Ecriture licence (fichier) impossible: {}", e.getMessage());
        }
    }

    private Properties readFile() {
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (Exception e) {
                LOG.warn("Lecture licence (fichier) impossible: {}", e.getMessage());
            }
        }
        return p;
    }

    private static long min(long a, long b) {
        return Math.min(a, b);
    }

    private static long parseLong(String s) {
        return parseLongOr(s, Long.MAX_VALUE);
    }

    private static long parseLongOr(String s, long fallback) {
        try {
            return s == null ? fallback : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
