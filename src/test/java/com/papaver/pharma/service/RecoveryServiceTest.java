package com.papaver.pharma.service;

import com.papaver.pharma.model.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecoveryServiceTest {

    @Test
    void comparesEmailAndIdNumberWithoutCaseOrSeparators() {
        assertEquals("a@b.td", RecoveryService.normalizeEmail("  A@B.td "));
        assertEquals("AB12345", RecoveryService.normalizeIdNumber("ab 12-345"));
    }

    @Test
    void requiresEmailIdNumberAndPhoto() {
        byte[] photo = {1};
        assertDoesNotThrow(() -> RecoveryService.check("a@b.td", "AB12345", photo));
        assertThrows(IllegalArgumentException.class, () -> RecoveryService.check("ab.td", "AB12345", photo));
        assertThrows(IllegalArgumentException.class, () -> RecoveryService.check("a@b.td", "12", photo));
        assertThrows(IllegalArgumentException.class, () -> RecoveryService.check("a@b.td", "AB12345", null));
    }

    @Test
    void nobodyElseBecomesAdministrator() {
        assertThrows(IllegalArgumentException.class, () -> AuthService.checkNewRole(null, Role.ADMIN));
        assertThrows(IllegalArgumentException.class, () -> AuthService.checkNewRole(Role.PHARMACIEN, Role.ADMIN));
        assertDoesNotThrow(() -> AuthService.checkNewRole(Role.ADMIN, Role.ADMIN));
    }
}
