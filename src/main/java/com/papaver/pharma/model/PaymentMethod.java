package com.papaver.pharma.model;

public enum PaymentMethod {
    ESPECES("Especes"),
    MOBILE_MONEY("Mobile Money"),
    CARTE("Carte Bancaire"),
    TIERS_PAYANT("Tiers-Payant 100%"),
    MIXTE("Paiement Mixte");

    private final String label;

    PaymentMethod(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}
