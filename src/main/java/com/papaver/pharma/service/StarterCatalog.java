package com.papaver.pharma.service;

import com.papaver.pharma.config.DatabaseConfig;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Catalogue type : 10 produits courants pour chacune des 10 zones, sans stock.
 * Peut etre relance sans risque : un produit deja present (meme nom) n'est jamais modifie,
 * on lui ajoute seulement un emplacement s'il n'en a pas.
 */
public final class StarterCatalog {
    private static final String FILE = "/catalogue/produits-types.csv";
    /** Prix d'achat indicatif : 68 % du prix de vente. */
    private static final BigDecimal COST_RATE = new BigDecimal("0.68");

    public record Product(String zone, int shelf, String name, String dci, String dosage, String form,
                          String therapeuticClass, boolean prescription, BigDecimal price) {
    }

    private StarterCatalog() {
    }

    public static List<Product> products() {
        Map<String, Integer> shelves = new HashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(StarterCatalog.class.getResourceAsStream(FILE)), StandardCharsets.UTF_8))) {
            return in.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> {
                String[] c = l.split("\\|", -1);
                return new Product(c[0], shelves.merge(c[0], 1, Integer::sum), c[1], c[2], c[3], c[4], c[5],
                        "1".equals(c[6]), new BigDecimal(c[7].trim()));
            }).toList();
        } catch (IOException e) {
            throw new IllegalStateException("Catalogue type illisible", e);
        }
    }

    /** Vrai si tous les produits types sont deja au catalogue (ou si la base ne repond pas). */
    public static boolean isInstalled() {
        try (Connection conn = DatabaseConfig.getConnection()) {
            Map<String, Boolean> existing = existingNames(conn);
            return products().stream().allMatch(p -> existing.containsKey(p.name().toLowerCase()));
        } catch (SQLException e) {
            return true;
        }
    }

    /** @return le nombre de produits ajoutes */
    public static int install() throws SQLException {
        int added = 0;
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement insert = conn.prepareStatement("""
                         INSERT INTO medications (commercial_name, dci, dosage, form, category, therapeutic_class,
                             requires_prescription, purchase_price_base, selling_price_base, min_stock_threshold, active,
                             zone_code, shelf_number)
                         SELECT ?, ?, ?, ?, z.name, ?, ?, ?, ?, 10, 1, z.code, ? FROM storage_zones z WHERE z.code = ?
                         """);
                 PreparedStatement place = conn.prepareStatement(
                         "UPDATE medications SET zone_code = ?, shelf_number = ? WHERE commercial_name = ? AND zone_code IS NULL")) {
                Map<String, Boolean> existing = existingNames(conn);
                for (Product p : products()) {
                    Boolean hasZone = existing.get(p.name().toLowerCase());
                    if (hasZone == null) {
                        insert.setString(1, p.name());
                        insert.setString(2, p.dci());
                        insert.setString(3, p.dosage());
                        insert.setString(4, p.form());
                        insert.setString(5, p.therapeuticClass());
                        insert.setBoolean(6, p.prescription());
                        insert.setBigDecimal(7, p.price().multiply(COST_RATE).setScale(-1, java.math.RoundingMode.HALF_UP));
                        insert.setBigDecimal(8, p.price());
                        insert.setInt(9, p.shelf());
                        insert.setString(10, p.zone());
                        added += insert.executeUpdate();
                    } else if (!hasZone) {
                        place.setString(1, p.zone());
                        place.setInt(2, p.shelf());
                        place.setString(3, p.name());
                        place.executeUpdate();
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
        return added;
    }

    /** Nom en minuscules -> a deja un emplacement. */
    private static Map<String, Boolean> existingNames(Connection conn) throws SQLException {
        Map<String, Boolean> names = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT commercial_name, zone_code FROM medications");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.put(rs.getString(1).toLowerCase(), rs.getString(2) != null);
            }
        }
        return names;
    }
}
