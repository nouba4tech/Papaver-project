package com.papaver.pharma.license;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LicenseServiceTest {

    @TempDir
    Path dir;
    private Preferences prefs;
    private static final LocalDate DAY0 = LocalDate.of(2027, 1, 1);
    private static final LocalDate EXPIRY = LocalDate.of(2028, 1, 10);

    @BeforeEach
    void setUp() {
        prefs = Preferences.userRoot().node("com/papaver/pharma/test-" + UUID.randomUUID());
    }

    @AfterEach
    void tearDown() throws Exception {
        prefs.removeNode();
    }

    private LicenseService service() {
        return new LicenseService(prefs, dir.resolve("licence.properties"), "AAAA-BBBB-CCCC",
                (code, machine) -> LicenseCodec.normalize("BON-CODE").equals(LicenseCodec.normalize(code)) ? Optional.of(EXPIRY) : Optional.empty());
    }

    @Test
    void trialLasts15DaysThenBlocks() {
        LicenseService s = service();
        LicenseService.Status first = s.status(DAY0);
        assertEquals(LicenseService.Kind.TRIAL, first.kind());
        assertEquals(15, first.daysLeft());
        assertEquals(1, s.status(DAY0.plusDays(14)).daysLeft());
        assertTrue(s.status(DAY0.plusDays(15)).isBlocked());
        assertEquals(LicenseService.Kind.TRIAL_EXPIRED, s.status(DAY0.plusDays(15)).kind());
    }

    @Test
    void trialSurvivesLossOfOneStore() throws Exception {
        service().status(DAY0);
        prefs.clear();
        assertEquals(LicenseService.Kind.TRIAL_EXPIRED, service().status(DAY0.plusDays(20)).kind());
        Files.delete(dir.resolve("licence.properties"));
        assertEquals(LicenseService.Kind.TRIAL_EXPIRED, service().status(DAY0.plusDays(21)).kind());
    }

    @Test
    void clockRollbackIsDetected() {
        LicenseService s = service();
        s.status(DAY0);
        s.status(DAY0.plusDays(10));
        assertEquals(LicenseService.Kind.CLOCK_TAMPERED, s.status(DAY0.plusDays(3)).kind());
    }

    @Test
    void activationGivesOneYearThenExpires() {
        LicenseService s = service();
        s.status(DAY0);
        assertTrue(s.activate("mauvais", DAY0.plusDays(20)).isEmpty());
        assertEquals(EXPIRY, s.activate("BON-CODE", DAY0.plusDays(20)).orElseThrow());

        LicenseService.Status active = s.status(DAY0.plusDays(20));
        assertEquals(LicenseService.Kind.ACTIVE, active.kind());
        assertFalse(active.needsBanner());
        assertTrue(s.status(EXPIRY.minusDays(10)).needsBanner());
        assertEquals(LicenseService.Kind.LICENSE_EXPIRED, s.status(EXPIRY.plusDays(1)).kind());
    }
}
