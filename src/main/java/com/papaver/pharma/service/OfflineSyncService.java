package com.papaver.pharma.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.OfflineSaleRecord;
import com.papaver.pharma.model.Sale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Gere la resilience hors-ligne du comptoir POS :
 * - cache local du catalogue medicaments pour continuer la recherche en cas de coupure reseau,
 * - file d'attente persistante sur disque pour les ventes effectuees hors-ligne,
 * - synchronisation idempotente (via client_tx_uuid) vers MySQL au retour de la connexion.
 */
public class OfflineSyncService {
    private static final Logger LOG = LoggerFactory.getLogger(OfflineSyncService.class);

    private final Path queuePath;
    private final Path catalogCachePath;
    private final ObjectMapper mapper;
    private final SaleAndAuditDao saleDao;

    public OfflineSyncService() {
        this(DatabaseConfig.getAppDir(), new SaleAndAuditDao());
    }

    public OfflineSyncService(Path storageDir, SaleAndAuditDao saleDao) {
        this.queuePath = storageDir.resolve("offline_queue.json");
        this.catalogCachePath = storageDir.resolve("medications_cache.json");
        this.saleDao = saleDao;
        this.mapper = new ObjectMapper();
        this.mapper.registerModule(new JavaTimeModule());
        this.mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        this.mapper.enable(SerializationFeature.INDENT_OUTPUT);
    }

    public synchronized void cacheCatalog(List<Medication> medications) {
        try {
            Files.createDirectories(catalogCachePath.getParent());
            mapper.writeValue(catalogCachePath.toFile(), medications);
        } catch (IOException e) {
            LOG.warn("Impossible de mettre en cache le catalogue local", e);
        }
    }

    public synchronized List<Medication> searchCachedCatalog(String query) {
        if (!Files.exists(catalogCachePath)) {
            return List.of();
        }
        try {
            List<Medication> all = mapper.readValue(catalogCachePath.toFile(), new TypeReference<>() {
            });
            String q = query == null ? "" : fold(query.trim());
            if (q.isEmpty()) {
                return all;
            }
            return all.stream()
                    .filter(m -> containsIgnoreCase(m.getCommercialName(), q)
                            || containsIgnoreCase(m.getDci(), q)
                            || containsIgnoreCase(m.getBarcode(), q)
                            || containsIgnoreCase(m.getCategory(), q)
                            || containsIgnoreCase(m.getZoneName(), q)
                            || m.getLocationCode().equalsIgnoreCase(q))
                    .collect(Collectors.toList());
        } catch (IOException e) {
            LOG.warn("Impossible de lire le cache catalogue local", e);
            return List.of();
        }
    }

    public synchronized void enqueueSale(OfflineSaleRecord record) throws IOException {
        Files.createDirectories(queuePath.getParent());
        List<OfflineSaleRecord> queue = new ArrayList<>(loadQueue());
        queue.add(record);
        mapper.writeValue(queuePath.toFile(), queue);
    }

    public synchronized List<OfflineSaleRecord> loadQueue() {
        if (!Files.exists(queuePath)) {
            return List.of();
        }
        try {
            return mapper.readValue(queuePath.toFile(), new TypeReference<>() {
            });
        } catch (IOException e) {
            LOG.warn("Lecture de la file hors-ligne impossible", e);
            return List.of();
        }
    }

    public synchronized int getPendingCount() {
        return loadQueue().size();
    }

    public synchronized int syncPendingSales() throws SQLException, IOException {
        if (!DatabaseConfig.isDatabaseReachable()) {
            return 0;
        }
        List<OfflineSaleRecord> pending = new ArrayList<>(loadQueue());
        if (pending.isEmpty()) {
            return 0;
        }

        int syncedCount = 0;
        List<OfflineSaleRecord> remaining = new ArrayList<>();
        for (int i = 0; i < pending.size(); i++) {
            OfflineSaleRecord record = pending.get(i);
            try {
                Sale sale = toSaleEntity(record);
                List<SaleAndAuditDao.SaleLineRequest> lines = record.getItems().stream()
                        .map(it -> new SaleAndAuditDao.SaleLineRequest(
                                it.getMedicationId(), it.getMedicationName(), it.getQuantity(), it.getUnitPriceBase(),
                                "UNITE".equals(it.getSaleUnit())))
                        .toList();
                saleDao.persistSaleWithFefo(sale, lines);
                saleDao.recordAuditLog(record.getUserId(), record.getUsername(), "SYNC_OFFLINE_SALE",
                        "SALE", sale.getReceiptNumber(), "Vente hors-ligne synchronisee");
                syncedCount++;
            } catch (SQLException e) {
                LOG.error("Echec synchronisation vente {}", record.getReceiptNumber(), e);
                remaining.addAll(pending.subList(i, pending.size()));
                break;
            }
        }
        mapper.writeValue(queuePath.toFile(), remaining);
        return syncedCount;
    }

    private Sale toSaleEntity(OfflineSaleRecord r) {
        BigDecimal subtotal = r.getItems().stream()
                .map(i -> i.getUnitPriceBase().multiply(BigDecimal.valueOf(i.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        PricingCalculator.Breakdown b = PricingCalculator.compute(
                subtotal, r.getDiscountBase(), r.getInsuranceCoveragePercent(), r.getAmountPaidBase());

        Sale s = new Sale();
        s.setReceiptNumber(r.getReceiptNumber());
        s.setClientTxUuid(r.getClientTxUuid());
        s.setUserId(r.getUserId());
        s.setPatientId(r.getPatientId());
        s.setInsuranceProviderId(r.getInsuranceProviderId());
        s.setCurrencyCode(r.getCurrencyCode());
        s.setExchangeRateUsed(r.getExchangeRateUsed() != null ? r.getExchangeRateUsed() : BigDecimal.ONE);
        s.setSubtotalBase(b.subtotalBase());
        s.setDiscountBase(b.discountBase());
        s.setInsuranceCoveredBase(b.insuranceCoveredBase());
        s.setPatientDueBase(b.patientDueBase());
        s.setAmountPaidBase(r.getAmountPaidBase());
        s.setChangeDueBase(b.changeDueBase());
        s.setPaymentMethod(r.getPaymentMethod());
        s.setMobileMoneyOperator(r.getMobileMoneyOperator());
        s.setPaymentReference(r.getPaymentReference());
        s.setStatus(Sale.Status.VALIDEE);
        s.setSyncedFromOffline(true);
        s.setSoldAt(r.getSoldAt());
        s.setCashSessionId(r.getCashSessionId());
        return s;
    }

    private boolean containsIgnoreCase(String value, String needle) {
        return value != null && fold(value).contains(needle);
    }

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
