package com.papaver.pharma.service;

import com.papaver.pharma.model.Role;
import com.papaver.pharma.model.User;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AuthServiceTest {

    @Test
    void newPasswordsMustBeLongAndNotTheExamples() {
        for (String bad : new String[]{null, "", "court", "        ", "admin123", "caisse123"}) {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> AuthService.checkNewPassword(bad));
        }
        AuthService.checkNewPassword("Pavot-2027");
    }

    private static Set<Role> allowed(Predicate<User> right) {
        return Arrays.stream(Role.values()).filter(r -> {
            User u = new User();
            u.setRole(r);
            return right.test(u);
        }).collect(Collectors.toCollection(() -> EnumSet.noneOf(Role.class)));
    }

    @Test
    void eachRoleOnlyGetsItsOwnRights() {
        assertEquals(EnumSet.of(Role.ADMIN, Role.PHARMACIEN, Role.CAISSIER), allowed(AuthService::canSell));
        assertEquals(EnumSet.of(Role.ADMIN, Role.PHARMACIEN, Role.GESTIONNAIRE_STOCK), allowed(AuthService::canManageInventory));
        assertEquals(EnumSet.of(Role.ADMIN, Role.PHARMACIEN), allowed(AuthService::canManageFinance));
        assertEquals(EnumSet.of(Role.ADMIN, Role.PHARMACIEN), allowed(AuthService::canCancelSales));
        assertEquals(EnumSet.of(Role.ADMIN), allowed(AuthService::canManageSettings));
        assertFalse(AuthService.canSell(null));
    }
}
