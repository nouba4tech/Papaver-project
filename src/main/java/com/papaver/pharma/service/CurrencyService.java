package com.papaver.pharma.service;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.model.Currency;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;

public class CurrencyService {

    public BigDecimal convertFromBase(BigDecimal baseAmount, Currency target) {
        if (baseAmount == null) {
            return BigDecimal.ZERO;
        }
        if (target == null || target.getExchangeRateToBase() == null) {
            return baseAmount;
        }
        return baseAmount.multiply(target.getExchangeRateToBase())
                .setScale(target.getDecimalPlaces(), RoundingMode.HALF_UP);
    }

    public BigDecimal convertToBase(BigDecimal displayAmount, Currency source) {
        if (displayAmount == null) {
            return BigDecimal.ZERO;
        }
        if (source == null || source.getExchangeRateToBase() == null
                || source.getExchangeRateToBase().compareTo(BigDecimal.ZERO) == 0) {
            return displayAmount;
        }
        return displayAmount.divide(source.getExchangeRateToBase(), 2, RoundingMode.HALF_UP);
    }

    public String formatBase(BigDecimal baseAmount) {
        return formatBase(baseAmount, AppSession.getActiveCurrency());
    }

    public String formatBase(BigDecimal baseAmount, Currency currency) {
        Currency cur = currency != null ? currency : AppSession.getActiveCurrency();
        BigDecimal converted = convertFromBase(baseAmount, cur);
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.FRANCE);
        nf.setMinimumFractionDigits(cur.getDecimalPlaces());
        nf.setMaximumFractionDigits(cur.getDecimalPlaces());
        nf.setGroupingUsed(true);
        return nf.format(converted) + " " + cur.getSymbol();
    }
}
