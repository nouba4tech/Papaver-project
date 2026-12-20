package com.papaver.pharma.model;

/** Zone de rangement de l'officine (A = Douleurs et fievre...). */
public record StorageZone(String code, String name, String color) {
    @Override
    public String toString() {
        return code.isEmpty() ? name : code + " - " + name;
    }
}
