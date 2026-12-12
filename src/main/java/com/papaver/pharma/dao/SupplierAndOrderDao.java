package com.papaver.pharma.dao;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.AuthStatus;
import com.papaver.pharma.model.PurchaseOrder;
import com.papaver.pharma.model.StockBatch;
import com.papaver.pharma.model.Supplier;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class SupplierAndOrderDao {

    private final MedicationAndBatchDao medicationAndBatchDao = new MedicationAndBatchDao();

    public List<Supplier> findAllSuppliers(boolean activeOnly) throws SQLException {
        String sql = "SELECT id, name, code, phone, email, city, address, payment_terms, active FROM suppliers"
                + (activeOnly ? " WHERE active = 1" : "")
                + " ORDER BY name";
        List<Supplier> list = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Supplier s = new Supplier();
                s.setId(rs.getLong("id"));
                s.setName(rs.getString("name"));
                s.setCode(rs.getString("code"));
                s.setPhone(rs.getString("phone"));
                s.setEmail(rs.getString("email"));
                s.setCity(rs.getString("city"));
                s.setAddress(rs.getString("address"));
                s.setPaymentTerms(rs.getString("payment_terms"));
                s.setActive(rs.getBoolean("active"));
                list.add(s);
            }
        }
        return list;
    }

    public Supplier saveSupplier(Supplier s) throws SQLException {
        if (s.getId() == 0) {
            String sql = "INSERT INTO suppliers (name, code, phone, email, city, address, payment_terms, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindSupplier(ps, s);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        s.setId(keys.getLong(1));
                    }
                }
            }
        } else {
            String sql = "UPDATE suppliers SET name = ?, code = ?, phone = ?, email = ?, city = ?, address = ?, payment_terms = ?, active = ? WHERE id = ?";
            try (Connection conn = DatabaseConfig.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                bindSupplier(ps, s);
                ps.setLong(9, s.getId());
                ps.executeUpdate();
            }
        }
        return s;
    }

    public List<PurchaseOrder> findAllPurchaseOrders() throws SQLException {
        String sql = """
                SELECT po.id, po.order_number, po.supplier_id, s.name AS supplier_name, po.user_id,
                       po.status, po.total_cost_base, po.notes, po.ordered_at, po.received_at
                FROM purchase_orders po
                JOIN suppliers s ON s.id = po.supplier_id
                ORDER BY po.ordered_at DESC
                """;
        List<PurchaseOrder> orders = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                PurchaseOrder po = new PurchaseOrder();
                po.setId(rs.getLong("id"));
                po.setOrderNumber(rs.getString("order_number"));
                po.setSupplierId(rs.getLong("supplier_id"));
                po.setSupplierName(rs.getString("supplier_name"));
                long uid = rs.getLong("user_id");
                po.setUserId(rs.wasNull() ? null : uid);
                po.setStatus(PurchaseOrder.Status.valueOf(rs.getString("status")));
                po.setTotalCostBase(rs.getBigDecimal("total_cost_base"));
                po.setNotes(rs.getString("notes"));
                Timestamp ordered = rs.getTimestamp("ordered_at");
                po.setOrderedAt(ordered != null ? ordered.toLocalDateTime() : null);
                Timestamp received = rs.getTimestamp("received_at");
                po.setReceivedAt(received != null ? received.toLocalDateTime() : null);
                po.setItems(findItemsForOrder(conn, po.getId()));
                orders.add(po);
            }
        }
        return orders;
    }

    public PurchaseOrder createPurchaseOrder(PurchaseOrder order) throws SQLException {
        BigDecimal total = order.getItems().stream()
                .map(i -> i.getUnitCostBase().multiply(BigDecimal.valueOf(i.getQuantityOrdered())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        order.setTotalCostBase(total);

        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String sql = "INSERT INTO purchase_orders (order_number, supplier_id, user_id, status, total_cost_base, notes) VALUES (?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, order.getOrderNumber());
                    ps.setLong(2, order.getSupplierId());
                    if (order.getUserId() != null) {
                        ps.setLong(3, order.getUserId());
                    } else {
                        ps.setNull(3, Types.BIGINT);
                    }
                    ps.setString(4, order.getStatus().name());
                    ps.setBigDecimal(5, order.getTotalCostBase());
                    ps.setString(6, order.getNotes());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            order.setId(keys.getLong(1));
                        }
                    }
                }

                String itemSql = "INSERT INTO purchase_order_items (purchase_order_id, medication_id, quantity_ordered, quantity_received, unit_cost_base, batch_number, expiry_date) VALUES (?, ?, ?, 0, ?, ?, ?)";
                try (PreparedStatement ips = conn.prepareStatement(itemSql)) {
                    for (PurchaseOrder.Item item : order.getItems()) {
                        ips.setLong(1, order.getId());
                        ips.setLong(2, item.getMedicationId());
                        ips.setInt(3, item.getQuantityOrdered());
                        ips.setBigDecimal(4, item.getUnitCostBase());
                        ips.setString(5, item.getBatchNumber());
                        if (item.getExpiryDate() != null) {
                            ips.setDate(6, Date.valueOf(item.getExpiryDate()));
                        } else {
                            ips.setNull(6, Types.DATE);
                        }
                        ips.addBatch();
                    }
                    ips.executeBatch();
                }

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
        return order;
    }

    /**
     * Receptionne une commande grossiste et cree automatiquement les lots de stock correspondants.
     */
    public void receivePurchaseOrder(long orderId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String checkSql = "SELECT supplier_id, status FROM purchase_orders WHERE id = ? FOR UPDATE";
                long supplierId;
                String currentStatus;
                try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                    ps.setLong(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Commande introuvable: " + orderId);
                        }
                        supplierId = rs.getLong("supplier_id");
                        currentStatus = rs.getString("status");
                    }
                }
                if ("RECUE".equals(currentStatus)) {
                    throw new SQLException("Cette commande a deja ete receptionnee.");
                }
                if ("ANNULEE".equals(currentStatus)) {
                    throw new SQLException("Impossible de receptionner une commande annulee.");
                }

                List<PurchaseOrder.Item> items = findItemsForOrder(conn, orderId);
                for (PurchaseOrder.Item item : items) {
                    String batchNo = (item.getBatchNumber() != null && !item.getBatchNumber().isBlank())
                            ? item.getBatchNumber()
                            : "LOT-PO-" + orderId + "-" + item.getMedicationId();
                    LocalDate expiry = item.getExpiryDate() != null
                            ? item.getExpiryDate()
                            : LocalDate.now().plusMonths(18);

                    StockBatch batch = new StockBatch();
                    batch.setMedicationId(item.getMedicationId());
                    batch.setSupplierId(supplierId);
                    batch.setBatchNumber(batchNo);
                    batch.setAuthStatus(AuthStatus.VERIFIE);
                    batch.setAuthVerificationCode("PO-" + orderId);
                    batch.setExpiryDate(expiry);
                    // Les commandes sont en boites ; le stock des lots est tenu en unites de stock.
                    int unitsPerBox = 1;
                    try (PreparedStatement ups = conn.prepareStatement("SELECT units_per_box FROM medications WHERE id = ?")) {
                        ups.setLong(1, item.getMedicationId());
                        try (ResultSet urs = ups.executeQuery()) {
                            if (urs.next()) {
                                unitsPerBox = Math.max(1, urs.getInt(1));
                            }
                        }
                    }
                    batch.setInitialQuantity(item.getQuantityOrdered() * unitsPerBox);
                    batch.setQuantityRemaining(item.getQuantityOrdered() * unitsPerBox);
                    batch.setUnitCostBase(item.getUnitCostBase());
                    medicationAndBatchDao.createBatchWithConnection(conn, batch);

                    try (PreparedStatement ups = conn.prepareStatement(
                            "UPDATE purchase_order_items SET quantity_received = quantity_ordered, batch_number = ?, expiry_date = ? WHERE id = ?")) {
                        ups.setString(1, batchNo);
                        ups.setDate(2, Date.valueOf(expiry));
                        ups.setLong(3, item.getId());
                        ups.executeUpdate();
                    }
                }

                try (PreparedStatement ops = conn.prepareStatement(
                        "UPDATE purchase_orders SET status = 'RECUE', received_at = CURRENT_TIMESTAMP WHERE id = ?")) {
                    ops.setLong(1, orderId);
                    ops.executeUpdate();
                }

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    private List<PurchaseOrder.Item> findItemsForOrder(Connection conn, long orderId) throws SQLException {
        String sql = """
                SELECT poi.id, poi.purchase_order_id, poi.medication_id, m.commercial_name AS med_name,
                       poi.quantity_ordered, poi.quantity_received, poi.unit_cost_base, poi.batch_number, poi.expiry_date
                FROM purchase_order_items poi
                JOIN medications m ON m.id = poi.medication_id
                WHERE poi.purchase_order_id = ?
                """;
        List<PurchaseOrder.Item> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    PurchaseOrder.Item item = new PurchaseOrder.Item();
                    item.setId(rs.getLong("id"));
                    item.setPurchaseOrderId(rs.getLong("purchase_order_id"));
                    item.setMedicationId(rs.getLong("medication_id"));
                    item.setMedicationName(rs.getString("med_name"));
                    item.setQuantityOrdered(rs.getInt("quantity_ordered"));
                    item.setQuantityReceived(rs.getInt("quantity_received"));
                    item.setUnitCostBase(rs.getBigDecimal("unit_cost_base"));
                    item.setBatchNumber(rs.getString("batch_number"));
                    Date exp = rs.getDate("expiry_date");
                    item.setExpiryDate(exp != null ? exp.toLocalDate() : null);
                    list.add(item);
                }
            }
        }
        return list;
    }

    private void bindSupplier(PreparedStatement ps, Supplier s) throws SQLException {
        ps.setString(1, s.getName());
        ps.setString(2, s.getCode().toUpperCase().trim());
        ps.setString(3, s.getPhone());
        ps.setString(4, s.getEmail());
        ps.setString(5, s.getCity());
        ps.setString(6, s.getAddress());
        ps.setString(7, s.getPaymentTerms());
        ps.setBoolean(8, s.isActive());
    }
}
