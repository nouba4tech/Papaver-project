package com.papaver.pharma.ui;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductImagesTest {
    @Test
    void slugIgnoresAccentsAndSymbols() {
        assertEquals("doliprane-1000-mg", ProductImages.slug("Doliprane 1000 mg"));
        assertEquals("duphalac-10-g-15-ml", ProductImages.slug("Duphalac 10 g/15 ml"));
        assertEquals("rocephine-1-g", ProductImages.slug("Rocéphine 1 g"));
    }

    /** Chaque photo livree correspond a un produit du catalogue et figure dans les credits. */
    @Test
    void bundledPhotosMatchCatalogueAndCredits() throws Exception {
        Set<String> slugs;
        try (var in = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                getClass().getResourceAsStream("/catalogue/produits-types.csv")), StandardCharsets.UTF_8))) {
            slugs = in.lines().filter(l -> !l.startsWith("#"))
                    .map(l -> ProductImages.slug(l.split("\\|")[1])).collect(Collectors.toSet());
        }
        String credits = new String(Objects.requireNonNull(
                getClass().getResourceAsStream("/catalogue/images/CREDITS.txt")).readAllBytes(), StandardCharsets.UTF_8);
        for (String photo : Set.of("doliprane-1000-mg", "spasfon-80-mg", "duphalac-10-g-15-ml")) {
            assertTrue(slugs.contains(photo), photo + " absent du catalogue");
            assertNotNull(getClass().getResource("/catalogue/images/" + photo + ".jpg"), photo);
            assertTrue(credits.contains(photo + ".jpg"), photo + " sans credit");
        }
    }
}
