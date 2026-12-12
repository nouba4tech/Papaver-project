package com.papaver.pharma.model;

import java.math.BigDecimal;

public class SaleItem {
    private long id;
    private long saleId;
    private long medicationId;
    private Long batchId;
    private String medicationNameSnapshot;
    private String batchNumberSnapshot;
    private int quantity;
    private BigDecimal unitPriceBase;
    private BigDecimal lineTotalBase;
    private String saleUnit = "BOITE";
    private Integer soldQuantity;
    private BigDecimal costTotalBase;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getSaleId() { return saleId; }
    public void setSaleId(long saleId) { this.saleId = saleId; }

    public long getMedicationId() { return medicationId; }
    public void setMedicationId(long medicationId) { this.medicationId = medicationId; }

    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }

    public String getMedicationNameSnapshot() { return medicationNameSnapshot; }
    public void setMedicationNameSnapshot(String medicationNameSnapshot) { this.medicationNameSnapshot = medicationNameSnapshot; }

    public String getBatchNumberSnapshot() { return batchNumberSnapshot; }
    public void setBatchNumberSnapshot(String batchNumberSnapshot) { this.batchNumberSnapshot = batchNumberSnapshot; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public BigDecimal getUnitPriceBase() { return unitPriceBase; }
    public void setUnitPriceBase(BigDecimal unitPriceBase) { this.unitPriceBase = unitPriceBase; }

    public BigDecimal getLineTotalBase() { return lineTotalBase; }
    public void setLineTotalBase(BigDecimal lineTotalBase) { this.lineTotalBase = lineTotalBase; }

    public String getSaleUnit() { return saleUnit; }
    public void setSaleUnit(String saleUnit) { this.saleUnit = saleUnit; }

    /** Quantite affichee dans l'unite de vente (boites ou unites). */
    public int getSoldQuantity() { return soldQuantity != null ? soldQuantity : quantity; }
    public void setSoldQuantity(Integer soldQuantity) { this.soldQuantity = soldQuantity; }

    public BigDecimal getCostTotalBase() { return costTotalBase; }
    public void setCostTotalBase(BigDecimal costTotalBase) { this.costTotalBase = costTotalBase; }

    public boolean isUnitSale() { return "UNITE".equals(saleUnit); }
}
