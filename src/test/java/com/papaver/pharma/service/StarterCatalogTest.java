package com.papaver.pharma.service;

import org.junit.jupiter.api.Test;

import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarterCatalogTest {
    @Test
    void tenProductsInEachOfTheTenZones() {
        var products = StarterCatalog.products();
        var byZone = products.stream().collect(Collectors.groupingBy(StarterCatalog.Product::zone));
        assertEquals("ABCDEFGHIJ", String.join("", byZone.keySet().stream().sorted().toList()));
        byZone.values().forEach(l -> assertEquals(10, l.stream().map(StarterCatalog.Product::shelf).distinct().count()));
        assertEquals(100, products.stream().map(StarterCatalog.Product::name).distinct().count());
        assertTrue(products.stream().allMatch(p -> p.price().signum() > 0 && !p.dci().isBlank() && !p.form().isBlank()));
    }
}
