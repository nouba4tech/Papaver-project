package com.papaver.pharma.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Sale {
    public enum Status {
        VALIDEE("Validee"),
        ANNULEE("Annulee");

        private final String label;
        Status(String label) { this.label = label; }
        public String getLabel() { return label; }
        @Override public String toString() { return label; }
    }

    private long id;
    private String receiptNumber;
    private String clientTxUuid;
    private Long userId;
    private String sellerName;
    private Long patientId;
    private String patientName;
    private Long insuranceProviderId;
    private String insuranceProviderName;
    private String currencyCode;
    private BigDecimal exchangeRateUsed = BigDecimal.ONE;
    private BigDecimal subtotalBase = BigDecimal.ZERO;
    private BigDecimal discountBase = BigDecimal.ZERO;
    private BigDecimal insuranceCoveredBase = BigDecimal.ZERO;
    private BigDecimal patientDueBase = BigDecimal.ZERO;
    private BigDecimal amountPaidBase = BigDecimal.ZERO;
    private BigDecimal changeDueBase = BigDecimal.ZERO;
    private PaymentMethod paymentMethod = PaymentMethod.ESPECES;
    private String mobileMoneyOperator;
    private String paymentReference;
    private Status status = Status.VALIDEE;
    private boolean syncedFromOffline;
    private LocalDateTime soldAt;
    private Long cashSessionId;
    private Long insuranceClaimId;
    private List<SaleItem> items = new ArrayList<>();

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getReceiptNumber() { return receiptNumber; }
    public void setReceiptNumber(String receiptNumber) { this.receiptNumber = receiptNumber; }

    public String getClientTxUuid() { return clientTxUuid; }
    public void setClientTxUuid(String clientTxUuid) { this.clientTxUuid = clientTxUuid; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getSellerName() { return sellerName; }
    public void setSellerName(String sellerName) { this.sellerName = sellerName; }

    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }

    public String getPatientName() { return patientName; }
    public void setPatientName(String patientName) { this.patientName = patientName; }

    public Long getInsuranceProviderId() { return insuranceProviderId; }
    public void setInsuranceProviderId(Long insuranceProviderId) { this.insuranceProviderId = insuranceProviderId; }

    public String getInsuranceProviderName() { return insuranceProviderName; }
    public void setInsuranceProviderName(String insuranceProviderName) { this.insuranceProviderName = insuranceProviderName; }

    public String getCurrencyCode() { return currencyCode; }
    public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }

    public BigDecimal getExchangeRateUsed() { return exchangeRateUsed; }
    public void setExchangeRateUsed(BigDecimal exchangeRateUsed) { this.exchangeRateUsed = exchangeRateUsed; }

    public BigDecimal getSubtotalBase() { return subtotalBase; }
    public void setSubtotalBase(BigDecimal subtotalBase) { this.subtotalBase = subtotalBase; }

    public BigDecimal getDiscountBase() { return discountBase; }
    public void setDiscountBase(BigDecimal discountBase) { this.discountBase = discountBase; }

    public BigDecimal getInsuranceCoveredBase() { return insuranceCoveredBase; }
    public void setInsuranceCoveredBase(BigDecimal insuranceCoveredBase) { this.insuranceCoveredBase = insuranceCoveredBase; }

    public BigDecimal getPatientDueBase() { return patientDueBase; }
    public void setPatientDueBase(BigDecimal patientDueBase) { this.patientDueBase = patientDueBase; }

    public BigDecimal getAmountPaidBase() { return amountPaidBase; }
    public void setAmountPaidBase(BigDecimal amountPaidBase) { this.amountPaidBase = amountPaidBase; }

    public BigDecimal getChangeDueBase() { return changeDueBase; }
    public void setChangeDueBase(BigDecimal changeDueBase) { this.changeDueBase = changeDueBase; }

    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getMobileMoneyOperator() { return mobileMoneyOperator; }
    public void setMobileMoneyOperator(String mobileMoneyOperator) { this.mobileMoneyOperator = mobileMoneyOperator; }

    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String paymentReference) { this.paymentReference = paymentReference; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public boolean isSyncedFromOffline() { return syncedFromOffline; }
    public void setSyncedFromOffline(boolean syncedFromOffline) { this.syncedFromOffline = syncedFromOffline; }

    public LocalDateTime getSoldAt() { return soldAt; }
    public void setSoldAt(LocalDateTime soldAt) { this.soldAt = soldAt; }

    public Long getCashSessionId() { return cashSessionId; }
    public void setCashSessionId(Long cashSessionId) { this.cashSessionId = cashSessionId; }

    public Long getInsuranceClaimId() { return insuranceClaimId; }
    public void setInsuranceClaimId(Long insuranceClaimId) { this.insuranceClaimId = insuranceClaimId; }

    public List<SaleItem> getItems() { return items; }
    public void setItems(List<SaleItem> items) { this.items = items; }
}
