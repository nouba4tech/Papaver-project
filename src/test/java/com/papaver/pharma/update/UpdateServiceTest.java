package com.papaver.pharma.update;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateServiceTest {
    @Test
    void comparesVersionsNumerically() {
        assertTrue(UpdateService.compareVersions("1.10.0", "1.9.3") > 0);
        assertTrue(UpdateService.compareVersions("1.1", "1.1.1") < 0);
        assertEquals(0, UpdateService.compareVersions("2.0.0", "2.0"));
        assertTrue(UpdateService.compareVersions("1.2.0", "dev") > 0);
    }
}
