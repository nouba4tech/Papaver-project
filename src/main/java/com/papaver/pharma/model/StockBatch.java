package com.papaver.pharma.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class StockBatch {
    private long id;
    private long medicationId;
    private String medicationName;
    private Long supplierId;
    private String supplierName;
    private String batchNumber;
    private String authVerificationCode;
    private AuthStatus authStatus = AuthStatus.A_VERIFIER;
    private LocalDate expiryDate;
    private int initialQuantity;
    private int quantityRemaining;
    private BigDecimal unitCostBase;
    private LocalDateTime receivedAt;
    private int unitsPerBox = 1;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getMedicationId() { return medicationId; }
    public void setMedicationId(long medicationId) { this.medicationId = medicationId; }

    public String getMedicationName() { return medicationName; }
    public void setMedicationName(String medicationName) { this.medicationName = medicationName; }

    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }

    public String getSupplierName() { return supplierName; }
    public void setSupplierName(String supplierName) { this.supplierName = supplierName; }

    public String getBatchNumber() { return batchNumber; }
    public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }

    public String getAuthVerificationCode() { return authVerificationCode; }
    public void setAuthVerificationCode(String authVerificationCode) { this.authVerificationCode = authVerificationCode; }

    public AuthStatus getAuthStatus() { return authStatus; }
    public void setAuthStatus(AuthStatus authStatus) { this.authStatus = authStatus; }

    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }

    public int getInitialQuantity() { return initialQuantity; }
    public void setInitialQuantity(int initialQuantity) { this.initialQuantity = initialQuantity; }

    public int getQuantityRemaining() { return quantityRemaining; }
    public void setQuantityRemaining(int quantityRemaining) { this.quantityRemaining = quantityRemaining; }

    public BigDecimal getUnitCostBase() { return unitCostBase; }
    public void setUnitCostBase(BigDecimal unitCostBase) { this.unitCostBase = unitCostBase; }

    public LocalDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(LocalDateTime receivedAt) { this.receivedAt = receivedAt; }

    public int getUnitsPerBox() { return unitsPerBox; }
    public void setUnitsPerBox(int unitsPerBox) { this.unitsPerBox = Math.max(1, unitsPerBox); }

    public String getRemainingLabel() { return Medication.formatUnits(quantityRemaining, unitsPerBox); }

    public boolean isExpired() {
        return expiryDate != null && !expiryDate.isAfter(LocalDate.now());
    }

    public boolean isExpiringWithinDays(int days) {
        if (expiryDate == null) return false;
        LocalDate now = LocalDate.now();
        return expiryDate.isAfter(now) && !expiryDate.isAfter(now.plusDays(days));
    }
}
