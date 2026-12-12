package com.papaver.pharma.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    @Test
    void hashesAndVerifiesPasswordsWithUniqueSalt() {
        String h1 = PasswordHasher.hash("admin123");
        String h2 = PasswordHasher.hash("admin123");

        assertNotEquals(h1, h2);
        assertTrue(PasswordHasher.verify("admin123", h1));
        assertTrue(PasswordHasher.verify("admin123", h2));
        assertFalse(PasswordHasher.verify("wrong", h1));
    }
}
