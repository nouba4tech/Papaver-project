package com.papaver.pharma.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Représente une vente enregistrée localement en mode hors-ligne
 * avant synchronisation idempotente vers MySQL.
 */
public class OfflineSaleRecord {
    public static class LineItem {
        private long medicationId;
        private String medicationName;
        private int quantity;
        private BigDecimal unitPriceBase;
        private String saleUnit = "BOITE";

        public String getSaleUnit() { return saleUnit; }
        public void setSaleUnit(String saleUnit) { this.saleUnit = saleUnit; }

        public long getMedicationId() { return medicationId; }
        public void setMedicationId(long medicationId) { this.medicationId = medicationId; }

        public String getMedicationName() { return medicationName; }
        public void setMedicationName(String medicationName) { this.medicationName = medicationName; }

        public int getQuantity() { return quantity; }
        public void setQuantity(int quantity) { this.quantity = quantity; }

        public BigDecimal getUnitPriceBase() { return unitPriceBase; }
        public void setUnitPriceBase(BigDecimal unitPriceBase) { this.unitPriceBase = unitPriceBase; }
    }

    private String clientTxUuid;
    private String receiptNumber;
    private Long userId;
    private String username;
    private Long patientId;
    private Long insuranceProviderId;
    private String currencyCode;
    private BigDecimal exchangeRateUsed;
    private BigDecimal discountBase;
    private BigDecimal insuranceCoveragePercent;
    private BigDecimal amountPaidBase;
    private PaymentMethod paymentMethod;
    private String mobileMoneyOperator;
    private String paymentReference;
    private LocalDateTime soldAt;
    private Long cashSessionId;
    private List<LineItem> items = new ArrayList<>();

    public Long getCashSessionId() { return cashSessionId; }
    public void setCashSessionId(Long cashSessionId) { this.cashSessionId = cashSessionId; }

    public String getClientTxUuid() { return clientTxUuid; }
    public void setClientTxUuid(String clientTxUuid) { this.clientTxUuid = clientTxUuid; }

    public String getReceiptNumber() { return receiptNumber; }
    public void setReceiptNumber(String receiptNumber) { this.receiptNumber = receiptNumber; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }

    public Long getInsuranceProviderId() { return insuranceProviderId; }
    public void setInsuranceProviderId(Long insuranceProviderId) { this.insuranceProviderId = insuranceProviderId; }

    public String getCurrencyCode() { return currencyCode; }
    public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }

    public BigDecimal getExchangeRateUsed() { return exchangeRateUsed; }
    public void setExchangeRateUsed(BigDecimal exchangeRateUsed) { this.exchangeRateUsed = exchangeRateUsed; }

    public BigDecimal getDiscountBase() { return discountBase; }
    public void setDiscountBase(BigDecimal discountBase) { this.discountBase = discountBase; }

    public BigDecimal getInsuranceCoveragePercent() { return insuranceCoveragePercent; }
    public void setInsuranceCoveragePercent(BigDecimal insuranceCoveragePercent) { this.insuranceCoveragePercent = insuranceCoveragePercent; }

    public BigDecimal getAmountPaidBase() { return amountPaidBase; }
    public void setAmountPaidBase(BigDecimal amountPaidBase) { this.amountPaidBase = amountPaidBase; }

    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getMobileMoneyOperator() { return mobileMoneyOperator; }
    public void setMobileMoneyOperator(String mobileMoneyOperator) { this.mobileMoneyOperator = mobileMoneyOperator; }

    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String paymentReference) { this.paymentReference = paymentReference; }

    public LocalDateTime getSoldAt() { return soldAt; }
    public void setSoldAt(LocalDateTime soldAt) { this.soldAt = soldAt; }

    public List<LineItem> getItems() { return items; }
    public void setItems(List<LineItem> items) { this.items = items; }
}
