package com.papaver.pharma.model;

import java.math.BigDecimal;

public class InsuranceProvider {
    private long id;
    private String name;
    private String code;
    private BigDecimal defaultCoveragePercent;
    private String phone;
    private String email;
    private boolean active = true;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public BigDecimal getDefaultCoveragePercent() { return defaultCoveragePercent; }
    public void setDefaultCoveragePercent(BigDecimal defaultCoveragePercent) { this.defaultCoveragePercent = defaultCoveragePercent; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    @Override
    public String toString() {
        return name + " (" + defaultCoveragePercent + "%)";
    }
}
