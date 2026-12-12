package com.papaver.pharma.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PricingCalculatorTest {

    @Test
    void computesInsuranceAndPatientDueCorrectly() {
        PricingCalculator.Breakdown b = PricingCalculator.compute(
                new BigDecimal("10000"),
                new BigDecimal("1000"),
                new BigDecimal("80"),
                new BigDecimal("2000")
        );

        assertEquals(new BigDecimal("10000"), b.subtotalBase());
        assertEquals(new BigDecimal("1000"), b.discountBase());
        assertEquals(new BigDecimal("9000"), b.netAfterDiscountBase());
        assertEquals(new BigDecimal("7200.00"), b.insuranceCoveredBase());
        assertEquals(new BigDecimal("1800.00"), b.patientDueBase());
        assertEquals(new BigDecimal("200.00"), b.changeDueBase());
    }

    @Test
    void clampsDiscountAndCoverageWithinBounds() {
        PricingCalculator.Breakdown b = PricingCalculator.compute(
                new BigDecimal("5000"),
                new BigDecimal("99999"),
                new BigDecimal("150"),
                new BigDecimal("500")
        );

        assertEquals(new BigDecimal("5000"), b.discountBase());
        assertEquals(BigDecimal.ZERO, b.netAfterDiscountBase());
        assertEquals(new BigDecimal("0.00"), b.insuranceCoveredBase());
        assertEquals(new BigDecimal("0.00"), b.patientDueBase());
        assertEquals(new BigDecimal("500.00"), b.changeDueBase());
    }
}
