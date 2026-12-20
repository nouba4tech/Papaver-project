package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.Currency;
import com.papaver.pharma.model.PharmacySettings;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SettingsAndCurrencyDao {

    public List<Currency> findAllCurrencies(boolean activeOnly) throws SQLException {
        String sql = "SELECT code, name, symbol, exchange_rate_to_base, decimal_places, is_active FROM currencies"
                + (activeOnly ? " WHERE is_active = 1" : "")
                + " ORDER BY code";
        List<Currency> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapCurrency(rs));
            }
        }
        return list;
    }

    public Optional<Currency> findCurrencyByCode(String code) throws SQLException {
        String sql = "SELECT code, name, symbol, exchange_rate_to_base, decimal_places, is_active FROM currencies WHERE code = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapCurrency(rs));
                }
            }
        }
        return Optional.empty();
    }

    public void saveOrUpdateCurrency(Currency currency) throws SQLException {
        String sql = """
                INSERT INTO currencies (code, name, symbol, exchange_rate_to_base, decimal_places, is_active)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    name = VALUES(name),
                    symbol = VALUES(symbol),
                    exchange_rate_to_base = VALUES(exchange_rate_to_base),
                    decimal_places = VALUES(decimal_places),
                    is_active = VALUES(is_active)
                """;
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, currency.getCode().toUpperCase().trim());
            ps.setString(2, currency.getName());
            ps.setString(3, currency.getSymbol());
            ps.setBigDecimal(4, currency.getExchangeRateToBase());
            ps.setInt(5, currency.getDecimalPlaces());
            ps.setBoolean(6, currency.isActive());
            ps.executeUpdate();
        }
    }

    public PharmacySettings getPharmacySettings() throws SQLException {
        String sql = "SELECT id, pharmacy_name, address, phone, tax_id, default_currency_code, receipt_footer, stock_alert_threshold FROM pharmacy_settings WHERE id = 1";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                PharmacySettings s = new PharmacySettings();
                s.setId(rs.getInt("id"));
                s.setPharmacyName(rs.getString("pharmacy_name"));
                s.setAddress(rs.getString("address"));
                s.setPhone(rs.getString("phone"));
                s.setTaxId(rs.getString("tax_id"));
                s.setDefaultCurrencyCode(rs.getString("default_currency_code"));
                s.setReceiptFooter(rs.getString("receipt_footer"));
                s.setStockAlertThreshold(rs.getInt("stock_alert_threshold"));
                return s;
            }
        }
        PharmacySettings defaults = new PharmacySettings();
        defaults.setPharmacyName("Pharmacie Papaver Centrale");
        defaults.setDefaultCurrencyCode("XOF");
        return defaults;
    }

    public void updatePharmacySettings(PharmacySettings settings) throws SQLException {
        String sql = """
                UPDATE pharmacy_settings
                SET pharmacy_name = ?, address = ?, phone = ?, tax_id = ?, default_currency_code = ?, receipt_footer = ?, stock_alert_threshold = ?
                WHERE id = 1
                """;
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, settings.getPharmacyName());
            ps.setString(2, settings.getAddress());
            ps.setString(3, settings.getPhone());
            ps.setString(4, settings.getTaxId());
            ps.setString(5, settings.getDefaultCurrencyCode());
            ps.setString(6, settings.getReceiptFooter());
            ps.setInt(7, settings.getStockAlertThreshold());
            ps.executeUpdate();
        }
    }

    private Currency mapCurrency(ResultSet rs) throws SQLException {
        return new Currency(
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("symbol"),
                rs.getBigDecimal("exchange_rate_to_base"),
                rs.getInt("decimal_places"),
                rs.getBoolean("is_active")
        );
    }
}
