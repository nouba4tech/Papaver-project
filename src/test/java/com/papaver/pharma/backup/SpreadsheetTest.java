package com.papaver.pharma.backup;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SpreadsheetTest {

    @Test
    void readsColumnsInAnyOrderAndDoesNotInventExpiryDates() throws IOException {
        var rows = Spreadsheet.csv(("Liste de la pharmacie\nPrix de vente;Désignation;Qté;Date de péremption\n"
                + "1 500 FCFA;\"Produit; A\";10;12/2027\n;Produit B;5;\n").getBytes(StandardCharsets.UTF_8));
        var content = Spreadsheet.content(rows);
        assertEquals(2, content.products().size());
        assertEquals("Produit; A", content.products().get(0).get("commercial_name"));
        assertEquals("1500.00", content.products().get(0).get("selling_price_base"));
        assertEquals("2027-12-31", content.lots().values().iterator().next().get(0).get("expiry_date"));
        assertEquals(1, content.lots().size());
        assertEquals(1, content.withoutExpiry());
        assertEquals(1, content.withoutPrice());
    }

    @Test
    void understandsExcelDatesAndRefusesBadNumbers() {
        assertEquals(LocalDate.of(2027, 1, 1), Spreadsheet.date("46388"));
        assertThrows(IOException.class, () -> Spreadsheet.amount("abc", "2"));
        assertThrows(IOException.class, () -> Spreadsheet.content(Spreadsheet.csv("a;b\n1;2".getBytes())));
    }
}
