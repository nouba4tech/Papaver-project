package com.papaver.pharma.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Session de caisse : ouverture avec fond de caisse, cloture avec comptage et ecart.
 */
public class CashSession {
    public enum Status { OUVERTE, CLOTUREE }

    private long id;
    private String registerName;
    private Long userId;
    private String userName;
    private LocalDateTime openedAt;
    private BigDecimal openingFloatBase = BigDecimal.ZERO;
    private LocalDateTime closedAt;
    private String closedByName;
    private BigDecimal expectedCashBase;
    private BigDecimal countedCashBase;
    private BigDecimal differenceBase;
    private String notes;
    private Status status = Status.OUVERTE;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getRegisterName() { return registerName; }
    public void setRegisterName(String registerName) { this.registerName = registerName; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }

    public LocalDateTime getOpenedAt() { return openedAt; }
    public void setOpenedAt(LocalDateTime openedAt) { this.openedAt = openedAt; }

    public BigDecimal getOpeningFloatBase() { return openingFloatBase; }
    public void setOpeningFloatBase(BigDecimal openingFloatBase) { this.openingFloatBase = openingFloatBase; }

    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }

    public String getClosedByName() { return closedByName; }
    public void setClosedByName(String closedByName) { this.closedByName = closedByName; }

    public BigDecimal getExpectedCashBase() { return expectedCashBase; }
    public void setExpectedCashBase(BigDecimal expectedCashBase) { this.expectedCashBase = expectedCashBase; }

    public BigDecimal getCountedCashBase() { return countedCashBase; }
    public void setCountedCashBase(BigDecimal countedCashBase) { this.countedCashBase = countedCashBase; }

    public BigDecimal getDifferenceBase() { return differenceBase; }
    public void setDifferenceBase(BigDecimal differenceBase) { this.differenceBase = differenceBase; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public boolean isOpen() { return status == Status.OUVERTE; }
}
