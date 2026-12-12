package com.papaver.pharma.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class PurchaseOrder {
    public enum Status {
        BROUILLON("Brouillon"),
        ENVOYEE("Envoyee"),
        RECUE("Recue"),
        ANNULEE("Annulee");

        private final String label;
        Status(String label) { this.label = label; }
        public String getLabel() { return label; }
        @Override public String toString() { return label; }
    }

    public static class Item {
        private long id;
        private long purchaseOrderId;
        private long medicationId;
        private String medicationName;
        private int quantityOrdered;
        private int quantityReceived;
        private BigDecimal unitCostBase;
        private String batchNumber;
        private LocalDate expiryDate;

        public long getId() { return id; }
        public void setId(long id) { this.id = id; }

        public long getPurchaseOrderId() { return purchaseOrderId; }
        public void setPurchaseOrderId(long purchaseOrderId) { this.purchaseOrderId = purchaseOrderId; }

        public long getMedicationId() { return medicationId; }
        public void setMedicationId(long medicationId) { this.medicationId = medicationId; }

        public String getMedicationName() { return medicationName; }
        public void setMedicationName(String medicationName) { this.medicationName = medicationName; }

        public int getQuantityOrdered() { return quantityOrdered; }
        public void setQuantityOrdered(int quantityOrdered) { this.quantityOrdered = quantityOrdered; }

        public int getQuantityReceived() { return quantityReceived; }
        public void setQuantityReceived(int quantityReceived) { this.quantityReceived = quantityReceived; }

        public BigDecimal getUnitCostBase() { return unitCostBase; }
        public void setUnitCostBase(BigDecimal unitCostBase) { this.unitCostBase = unitCostBase; }

        public String getBatchNumber() { return batchNumber; }
        public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }

        public LocalDate getExpiryDate() { return expiryDate; }
        public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    }

    private long id;
    private String orderNumber;
    private long supplierId;
    private String supplierName;
    private Long userId;
    private Status status = Status.ENVOYEE;
    private BigDecimal totalCostBase = BigDecimal.ZERO;
    private String notes;
    private LocalDateTime orderedAt;
    private LocalDateTime receivedAt;
    private List<Item> items = new ArrayList<>();

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }

    public long getSupplierId() { return supplierId; }
    public void setSupplierId(long supplierId) { this.supplierId = supplierId; }

    public String getSupplierName() { return supplierName; }
    public void setSupplierName(String supplierName) { this.supplierName = supplierName; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public BigDecimal getTotalCostBase() { return totalCostBase; }
    public void setTotalCostBase(BigDecimal totalCostBase) { this.totalCostBase = totalCostBase; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public LocalDateTime getOrderedAt() { return orderedAt; }
    public void setOrderedAt(LocalDateTime orderedAt) { this.orderedAt = orderedAt; }

    public LocalDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(LocalDateTime receivedAt) { this.receivedAt = receivedAt; }

    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }
}
