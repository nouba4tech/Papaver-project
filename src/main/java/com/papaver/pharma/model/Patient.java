package com.papaver.pharma.model;

import java.math.BigDecimal;

public class Patient {
    private long id;
    private String fullName;
    private String phone;
    private Long insuranceProviderId;
    private String insuranceProviderName;
    private String policyNumber;
    private BigDecimal coverageOverridePercent;
    private BigDecimal insuranceDefaultCoveragePercent;
    private String notes;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public Long getInsuranceProviderId() { return insuranceProviderId; }
    public void setInsuranceProviderId(Long insuranceProviderId) { this.insuranceProviderId = insuranceProviderId; }

    public String getInsuranceProviderName() { return insuranceProviderName; }
    public void setInsuranceProviderName(String insuranceProviderName) { this.insuranceProviderName = insuranceProviderName; }

    public String getPolicyNumber() { return policyNumber; }
    public void setPolicyNumber(String policyNumber) { this.policyNumber = policyNumber; }

    public BigDecimal getCoverageOverridePercent() { return coverageOverridePercent; }
    public void setCoverageOverridePercent(BigDecimal coverageOverridePercent) { this.coverageOverridePercent = coverageOverridePercent; }

    public BigDecimal getInsuranceDefaultCoveragePercent() { return insuranceDefaultCoveragePercent; }
    public void setInsuranceDefaultCoveragePercent(BigDecimal insuranceDefaultCoveragePercent) { this.insuranceDefaultCoveragePercent = insuranceDefaultCoveragePercent; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public BigDecimal getEffectiveCoveragePercent() {
        if (coverageOverridePercent != null) {
            return coverageOverridePercent;
        }
        return insuranceDefaultCoveragePercent != null ? insuranceDefaultCoveragePercent : BigDecimal.ZERO;
    }

    @Override
    public String toString() {
        if (insuranceProviderName != null && !insuranceProviderName.isBlank()) {
            return fullName + " [" + insuranceProviderName + " - " + getEffectiveCoveragePercent() + "%]";
        }
        return fullName;
    }
}
