package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.InsuranceProvider;
import com.papaver.pharma.model.Patient;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

public class PatientAndInsuranceDao {

    public List<InsuranceProvider> findAllInsurances(boolean activeOnly) throws SQLException {
        String sql = "SELECT id, name, code, default_coverage_percent, phone, email, active FROM insurance_providers"
                + (activeOnly ? " WHERE active = 1" : "")
                + " ORDER BY name";
        List<InsuranceProvider> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                InsuranceProvider ip = new InsuranceProvider();
                ip.setId(rs.getLong("id"));
                ip.setName(rs.getString("name"));
                ip.setCode(rs.getString("code"));
                ip.setDefaultCoveragePercent(rs.getBigDecimal("default_coverage_percent"));
                ip.setPhone(rs.getString("phone"));
                ip.setEmail(rs.getString("email"));
                ip.setActive(rs.getBoolean("active"));
                list.add(ip);
            }
        }
        return list;
    }

    public InsuranceProvider saveInsurance(InsuranceProvider provider) throws SQLException {
        if (provider.getId() == 0) {
            String sql = "INSERT INTO insurance_providers (name, code, default_coverage_percent, phone, email, active) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, provider.getName());
                ps.setString(2, provider.getCode().toUpperCase().trim());
                ps.setBigDecimal(3, provider.getDefaultCoveragePercent());
                ps.setString(4, provider.getPhone());
                ps.setString(5, provider.getEmail());
                ps.setBoolean(6, provider.isActive());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        provider.setId(keys.getLong(1));
                    }
                }
            }
        } else {
            String sql = "UPDATE insurance_providers SET name = ?, code = ?, default_coverage_percent = ?, phone = ?, email = ?, active = ? WHERE id = ?";
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, provider.getName());
                ps.setString(2, provider.getCode().toUpperCase().trim());
                ps.setBigDecimal(3, provider.getDefaultCoveragePercent());
                ps.setString(4, provider.getPhone());
                ps.setString(5, provider.getEmail());
                ps.setBoolean(6, provider.isActive());
                ps.setLong(7, provider.getId());
                ps.executeUpdate();
            }
        }
        return provider;
    }

    public List<Patient> findAllPatients(String query) throws SQLException {
        String filter = (query == null) ? "" : query.trim();
        String sql = """
                SELECT p.id, p.full_name, p.phone, p.insurance_provider_id, p.policy_number,
                       p.coverage_override_percent, p.notes,
                       ip.name AS insurance_name, ip.default_coverage_percent
                FROM patients p
                LEFT JOIN insurance_providers ip ON ip.id = p.insurance_provider_id
                WHERE (? = '' OR p.full_name LIKE ? OR p.phone LIKE ? OR p.policy_number LIKE ?)
                ORDER BY p.full_name
                """;
        List<Patient> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            String like = "%" + filter + "%";
            ps.setString(1, filter);
            ps.setString(2, like);
            ps.setString(3, like);
            ps.setString(4, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Patient p = new Patient();
                    p.setId(rs.getLong("id"));
                    p.setFullName(rs.getString("full_name"));
                    p.setPhone(rs.getString("phone"));
                    long ipId = rs.getLong("insurance_provider_id");
                    p.setInsuranceProviderId(rs.wasNull() ? null : ipId);
                    p.setInsuranceProviderName(rs.getString("insurance_name"));
                    p.setPolicyNumber(rs.getString("policy_number"));
                    p.setCoverageOverridePercent(rs.getBigDecimal("coverage_override_percent"));
                    p.setInsuranceDefaultCoveragePercent(rs.getBigDecimal("default_coverage_percent"));
                    p.setNotes(rs.getString("notes"));
                    list.add(p);
                }
            }
        }
        return list;
    }

    public Patient savePatient(Patient patient) throws SQLException {
        if (patient.getId() == 0) {
            String sql = "INSERT INTO patients (full_name, phone, insurance_provider_id, policy_number, coverage_override_percent, notes) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindPatient(ps, patient);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        patient.setId(keys.getLong(1));
                    }
                }
            }
        } else {
            String sql = "UPDATE patients SET full_name = ?, phone = ?, insurance_provider_id = ?, policy_number = ?, coverage_override_percent = ?, notes = ? WHERE id = ?";
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                bindPatient(ps, patient);
                ps.setLong(7, patient.getId());
                ps.executeUpdate();
            }
        }
        return patient;
    }

    private void bindPatient(PreparedStatement ps, Patient p) throws SQLException {
        ps.setString(1, p.getFullName());
        ps.setString(2, p.getPhone());
        if (p.getInsuranceProviderId() != null) {
            ps.setLong(3, p.getInsuranceProviderId());
        } else {
            ps.setNull(3, Types.BIGINT);
        }
        ps.setString(4, p.getPolicyNumber());
        if (p.getCoverageOverridePercent() != null) {
            ps.setBigDecimal(5, p.getCoverageOverridePercent());
        } else {
            ps.setNull(5, Types.DECIMAL);
        }
        ps.setString(6, p.getNotes());
    }
}
