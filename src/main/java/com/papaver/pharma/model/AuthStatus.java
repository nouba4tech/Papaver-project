package com.papaver.pharma.model;

public enum AuthStatus {
    VERIFIE("Verifie"),
    A_VERIFIER("A verifier"),
    SUSPECT("Suspect");

    private final String label;

    AuthStatus(String label) {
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
