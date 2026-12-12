package com.papaver.pharma.service;

import com.papaver.pharma.model.Currency;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrencyServiceTest {

    private final CurrencyService service = new CurrencyService();

    @Test
    void convertsBetweenBaseAndTargetCurrencies() {
        Currency mad = new Currency("MAD", "Dirham Marocain", "MAD", new BigDecimal("0.016500"), 2, true);
        BigDecimal converted = service.convertFromBase(new BigDecimal("10000"), mad);
        assertEquals(new BigDecimal("165.00"), converted);

        BigDecimal back = service.convertToBase(new BigDecimal("165.00"), mad);
        assertEquals(new BigDecimal("10000.00"), back);
    }

    @Test
    void formatsZeroDecimalCurrencyCleanly() {
        Currency xof = new Currency("XOF", "Franc CFA", "FCFA", BigDecimal.ONE, 0, true);
        String formatted = service.formatBase(new BigDecimal("1450"), xof);
        assertTrue(formatted.endsWith("FCFA"));
        assertTrue(formatted.contains("450"));
    }
}
