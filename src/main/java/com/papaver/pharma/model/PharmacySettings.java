package com.papaver.pharma.model;

public class PharmacySettings {
    private int id = 1;
    private String pharmacyName;
    private String address;
    private String phone;
    private String taxId;
    private String defaultCurrencyCode;
    private String receiptFooter;
    /** Alerte sonore des qu'un produit a ce nombre de boites ou moins. */
    private int stockAlertThreshold = 5;

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getPharmacyName() { return pharmacyName; }
    public void setPharmacyName(String pharmacyName) { this.pharmacyName = pharmacyName; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getTaxId() { return taxId; }
    public void setTaxId(String taxId) { this.taxId = taxId; }

    public String getDefaultCurrencyCode() { return defaultCurrencyCode; }
    public void setDefaultCurrencyCode(String defaultCurrencyCode) { this.defaultCurrencyCode = defaultCurrencyCode; }

    public String getReceiptFooter() { return receiptFooter; }
    public void setReceiptFooter(String receiptFooter) { this.receiptFooter = receiptFooter; }

    public int getStockAlertThreshold() { return stockAlertThreshold; }
    public void setStockAlertThreshold(int stockAlertThreshold) { this.stockAlertThreshold = stockAlertThreshold; }
}
