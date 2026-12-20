package com.papaver.pharma.model;

public enum Role {
    ADMIN("Administrateur"),
    PHARMACIEN("Pharmacien Titulaire / Assistant"),
    CAISSIER("Caissier / Vendeur"),
    GESTIONNAIRE_STOCK("Gestionnaire de Stock"),
    CONSULTATION("Consultation (lecture seule)");

    private final String label;

    Role(String label) {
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
