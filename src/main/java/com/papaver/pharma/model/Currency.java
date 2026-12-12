package com.papaver.pharma.model;

import java.math.BigDecimal;

public class Currency {
    private String code;
    private String name;
    private String symbol;
    private BigDecimal exchangeRateToBase;
    private int decimalPlaces;
    private boolean active;

    public Currency() {
    }

    public Currency(String code, String name, String symbol, BigDecimal exchangeRateToBase, int decimalPlaces, boolean active) {
        this.code = code;
        this.name = name;
        this.symbol = symbol;
        this.exchangeRateToBase = exchangeRateToBase;
        this.decimalPlaces = decimalPlaces;
        this.active = active;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }

    public BigDecimal getExchangeRateToBase() { return exchangeRateToBase; }
    public void setExchangeRateToBase(BigDecimal exchangeRateToBase) { this.exchangeRateToBase = exchangeRateToBase; }

    public int getDecimalPlaces() { return decimalPlaces; }
    public void setDecimalPlaces(int decimalPlaces) { this.decimalPlaces = decimalPlaces; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    @Override
    public String toString() {
        return code + " (" + symbol + ") - " + name;
    }
}
