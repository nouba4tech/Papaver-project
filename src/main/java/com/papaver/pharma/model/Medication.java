package com.papaver.pharma.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

public class Medication {
    private long id;
    private String barcode;
    private String commercialName;
    private String dci;
    private String dosage;
    private String form;
    private String category;
    private String therapeuticClass;
    private boolean requiresPrescription;
    private BigDecimal purchasePriceBase;
    private BigDecimal sellingPriceBase;
    private int minStockThreshold;
    private boolean active = true;
    /** Nombre d'unites de vente (comprimes, ampoules...) par boite. 1 = vente a la boite uniquement. */
    private int unitsPerBox = 1;
    /** Prix de vente a l'unite (optionnel : sinon prix boite / unites par boite). */
    private BigDecimal unitSellingPriceBase;

    /** Emplacement : zone (lettre) et numero de casier, ex. A-03. */
    private String zoneCode;
    private Integer shelfNumber;
    private String zoneName;
    private String zoneColor;
    /** Version de la photo en base ; 0 = pas de photo, on dessine la boite. */
    private long photoVersion;
    /** Faux pour un produit du catalogue qui n'a encore jamais eu de lot (pas d'alerte de stock). */
    private boolean everStocked = true;

    // Champs calcules depuis les lots non expires
    // availableStock est exprime en unites de stock (= boites si unitsPerBox = 1)
    private int availableStock;
    // nombre de boites entieres vendables (somme par lot des boites completes)
    private int availableBoxes;
    private LocalDate nearestExpiry;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }

    public String getCommercialName() { return commercialName; }
    public void setCommercialName(String commercialName) { this.commercialName = commercialName; }

    public String getDci() { return dci; }
    public void setDci(String dci) { this.dci = dci; }

    public String getDosage() { return dosage; }
    public void setDosage(String dosage) { this.dosage = dosage; }

    public String getForm() { return form; }
    public void setForm(String form) { this.form = form; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getTherapeuticClass() { return therapeuticClass; }
    public void setTherapeuticClass(String therapeuticClass) { this.therapeuticClass = therapeuticClass; }

    public boolean isRequiresPrescription() { return requiresPrescription; }
    public void setRequiresPrescription(boolean requiresPrescription) { this.requiresPrescription = requiresPrescription; }

    public BigDecimal getPurchasePriceBase() { return purchasePriceBase; }
    public void setPurchasePriceBase(BigDecimal purchasePriceBase) { this.purchasePriceBase = purchasePriceBase; }

    public BigDecimal getSellingPriceBase() { return sellingPriceBase; }
    public void setSellingPriceBase(BigDecimal sellingPriceBase) { this.sellingPriceBase = sellingPriceBase; }

    public int getMinStockThreshold() { return minStockThreshold; }
    public void setMinStockThreshold(int minStockThreshold) { this.minStockThreshold = minStockThreshold; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public int getAvailableStock() { return availableStock; }
    public void setAvailableStock(int availableStock) { this.availableStock = availableStock; }

    public LocalDate getNearestExpiry() { return nearestExpiry; }
    public void setNearestExpiry(LocalDate nearestExpiry) { this.nearestExpiry = nearestExpiry; }

    public int getUnitsPerBox() { return unitsPerBox; }
    public void setUnitsPerBox(int unitsPerBox) { this.unitsPerBox = Math.max(1, unitsPerBox); }

    public BigDecimal getUnitSellingPriceBase() { return unitSellingPriceBase; }
    public void setUnitSellingPriceBase(BigDecimal unitSellingPriceBase) { this.unitSellingPriceBase = unitSellingPriceBase; }

    public int getAvailableBoxes() { return availableBoxes; }
    public void setAvailableBoxes(int availableBoxes) { this.availableBoxes = availableBoxes; }

    public String getZoneCode() { return zoneCode; }
    public void setZoneCode(String zoneCode) { this.zoneCode = zoneCode; }
    public Integer getShelfNumber() { return shelfNumber; }
    public void setShelfNumber(Integer shelfNumber) { this.shelfNumber = shelfNumber; }
    public String getZoneName() { return zoneName; }
    public void setZoneName(String zoneName) { this.zoneName = zoneName; }
    public String getZoneColor() { return zoneColor; }
    public void setZoneColor(String zoneColor) { this.zoneColor = zoneColor; }
    public long getPhotoVersion() { return photoVersion; }
    public void setPhotoVersion(long photoVersion) { this.photoVersion = photoVersion; }
    public boolean isEverStocked() { return everStocked; }
    public void setEverStocked(boolean everStocked) { this.everStocked = everStocked; }

    /** Code d'emplacement affiche : "A-03", "A" sans casier, ou vide. */
    public String getLocationCode() {
        if (zoneCode == null || zoneCode.isBlank()) {
            return "";
        }
        return shelfNumber == null ? zoneCode : String.format("%s-%02d", zoneCode, shelfNumber);
    }

    public boolean isSellableByUnit() {
        return unitsPerBox > 1;
    }

    /** Prix effectif d'une unite deconditionnee. */
    public BigDecimal effectiveUnitPriceBase() {
        if (unitSellingPriceBase != null && unitSellingPriceBase.compareTo(BigDecimal.ZERO) > 0) {
            return unitSellingPriceBase;
        }
        BigDecimal box = sellingPriceBase != null ? sellingPriceBase : BigDecimal.ZERO;
        return box.divide(BigDecimal.valueOf(Math.max(1, unitsPerBox)), 2, RoundingMode.HALF_UP);
    }

    /** Libelle de stock lisible : "12 bte + 4 u" ou "12". */
    public String getStockLabel() {
        return formatUnits(availableStock, unitsPerBox);
    }

    public static String formatUnits(int stockUnits, int unitsPerBox) {
        if (unitsPerBox <= 1) {
            return String.valueOf(stockUnits);
        }
        int boxes = stockUnits / unitsPerBox;
        int rest = stockUnits % unitsPerBox;
        return boxes + " bte" + (rest > 0 ? " + " + rest + " u" : "");
    }

    /** Le seuil minimum est exprime en boites. */
    public boolean isLowStock() {
        return everStocked && availableStock <= (long) minStockThreshold * Math.max(1, unitsPerBox);
    }

    @Override
    public String toString() {
        return commercialName + " (" + dci + (dosage != null && !dosage.isBlank() ? " - " + dosage : "") + ")";
    }
}
