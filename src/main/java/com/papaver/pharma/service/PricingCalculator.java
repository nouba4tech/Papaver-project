package com.papaver.pharma.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Calculs comptables purs du Point de Vente (sous-total, remise, tiers-payant assurance, reste patient, monnaie).
 */
public final class PricingCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record Breakdown(
            BigDecimal subtotalBase,
            BigDecimal discountBase,
            BigDecimal netAfterDiscountBase,
            BigDecimal insuranceCoveredBase,
            BigDecimal patientDueBase,
            BigDecimal changeDueBase
    ) {
    }

    private PricingCalculator() {
    }

    public static Breakdown compute(
            BigDecimal subtotalBase,
            BigDecimal discountBase,
            BigDecimal coveragePercent,
            BigDecimal amountPaidBase) {

        BigDecimal safeSubtotal = nonNegative(subtotalBase);
        BigDecimal safeDiscount = nonNegative(discountBase).min(safeSubtotal);
        BigDecimal net = safeSubtotal.subtract(safeDiscount);

        BigDecimal safeCoverage = nonNegative(coveragePercent).min(HUNDRED);
        BigDecimal insuranceCovered = net.multiply(safeCoverage)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);

        BigDecimal patientDue = net.subtract(insuranceCovered).max(BigDecimal.ZERO);
        BigDecimal paid = nonNegative(amountPaidBase);
        BigDecimal changeDue = paid.subtract(patientDue).max(BigDecimal.ZERO);

        return new Breakdown(safeSubtotal, safeDiscount, net, insuranceCovered, patientDue, changeDue);
    }

    private static BigDecimal nonNegative(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        return value;
    }
}
