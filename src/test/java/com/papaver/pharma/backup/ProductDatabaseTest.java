package com.papaver.pharma.backup;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProductDatabaseTest {
    @Test
    void csvKeepsSeparatorsQuotesAndLineBreaks() {
        String awkward = "Sirop \"enfant\" ; 100 ml\nsans sucre";
        String csv = ProductDatabase.Csv.write(List.of(new String[]{"ref", "commercial_name"}, new String[]{"1", awkward}));

        var records = ProductDatabase.Csv.records(csv.substring(1));

        assertEquals(1, records.size());
        assertEquals("1", records.get(0).get("ref"));
        assertEquals(awkward, records.get(0).get("commercial_name"));
    }
}
