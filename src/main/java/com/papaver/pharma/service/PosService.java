package com.papaver.pharma.service;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.model.Currency;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.OfflineSaleRecord;
import com.papaver.pharma.model.Patient;
import com.papaver.pharma.model.PaymentMethod;
import com.papaver.pharma.model.PharmacySettings;
import com.papaver.pharma.model.Sale;
import com.papaver.pharma.model.SaleItem;
import com.papaver.pharma.model.User;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

public class PosService {

    public static class CartLine {
        private final Medication medication;
        private int quantity;
        private final boolean unitSale;

        public CartLine(Medication medication, int quantity) {
            this(medication, quantity, false);
        }

        /** @param unitSale true = vente a l'unite (deconditionnement), false = vente a la boite */
        public CartLine(Medication medication, int quantity, boolean unitSale) {
            this.medication = medication;
            this.quantity = quantity;
            this.unitSale = unitSale && medication.isSellableByUnit();
        }

        public Medication getMedication() { return medication; }
        public int getQuantity() { return quantity; }
        public void setQuantity(int quantity) { this.quantity = quantity; }
        public boolean isUnitSale() { return unitSale; }

        /** Prix d'une boite, ou d'une unite pour une vente a l'unite. */
        public BigDecimal getPriceBase() {
            return unitSale ? medication.effectiveUnitPriceBase() : medication.getSellingPriceBase();
        }

        /** Unites de stock consommees par cette ligne. */
        public int getStockUnits() {
            return unitSale ? quantity : quantity * Math.max(1, medication.getUnitsPerBox());
        }

        public String getUnitLabel() {
            return unitSale ? "unite(s)" : (medication.isSellableByUnit() ? "boite(s)" : "");
        }

        public BigDecimal getLineTotalBase() {
            return getPriceBase().multiply(BigDecimal.valueOf(quantity));
        }
    }

    public record CheckoutRequest(
            List<CartLine> cartLines,
            Patient patient,
            Long insuranceProviderId,
            BigDecimal coveragePercent,
            BigDecimal discountBase,
            BigDecimal amountPaidBase,
            PaymentMethod paymentMethod,
            String mobileMoneyOperator,
            String paymentReference
    ) {
    }

    public record CheckoutResult(Sale sale, boolean savedOffline, String receiptText) {
    }

    private final SaleAndAuditDao saleDao = new SaleAndAuditDao();
    private final MedicationAndBatchDao medDao = new MedicationAndBatchDao();
    private final OfflineSyncService offlineSyncService = new OfflineSyncService();
    private final CurrencyService currencyService = new CurrencyService();
    private final com.papaver.pharma.dao.CashSessionDao cashSessionDao = new com.papaver.pharma.dao.CashSessionDao();

    public List<Medication> searchCatalogWithOfflineFallback(String query) {
        if (DatabaseConfig.isDatabaseReachable()) {
            try {
                List<Medication> meds = medDao.searchMedications(query, true);
                if (query == null || query.isBlank()) {
                    offlineSyncService.cacheCatalog(meds);
                }
                return meds;
            } catch (SQLException e) {
                return offlineSyncService.searchCachedCatalog(query);
            }
        }
        return offlineSyncService.searchCachedCatalog(query);
    }

    public CheckoutResult checkout(CheckoutRequest req) throws SQLException, IOException {
        if (AppSession.getCurrentUser() != null && !AuthService.canSell(AppSession.getCurrentUser())) {
            throw new SecurityException("Votre compte ne permet pas d'encaisser une vente.");
        }
        if (req.cartLines() == null || req.cartLines().isEmpty()) {
            throw new IllegalArgumentException("Le panier est vide.");
        }

        BigDecimal subtotal = req.cartLines().stream()
                .map(CartLine::getLineTotalBase)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        PricingCalculator.Breakdown breakdown = PricingCalculator.compute(
                subtotal, req.discountBase(), req.coveragePercent(), req.amountPaidBase());

        if (req.paymentMethod() != PaymentMethod.TIERS_PAYANT
                && req.amountPaidBase().compareTo(breakdown.patientDueBase()) < 0) {
            throw new IllegalArgumentException("Montant encaisse inferieur au reste a payer patient.");
        }

        User user = AppSession.getCurrentUser();
        Currency currency = AppSession.getActiveCurrency();
        String txUuid = UUID.randomUUID().toString();
        String receiptNumber = "PAP-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                + "-" + txUuid.substring(0, 4).toUpperCase();

        Sale sale = buildSaleObject(req, breakdown, user, currency, txUuid, receiptNumber);

        boolean tryOnline = DatabaseConfig.isDatabaseReachable();
        if (tryOnline && user != null) {
            // Une caisse doit etre ouverte pour encaisser (fond de caisse + cloture avec ecart)
            var open = cashSessionDao.findOpenSessionForUser(user.getId());
            if (open.isEmpty()) {
                AppSession.setCurrentCashSession(null, null);
                throw new IllegalStateException("AUCUNE_CAISSE_OUVERTE");
            }
            AppSession.setCurrentCashSession(open.get().getId(), open.get().getRegisterName());
        }
        sale.setCashSessionId(AppSession.getCurrentCashSessionId());
        if (tryOnline) {
            try {
                List<SaleAndAuditDao.SaleLineRequest> lineRequests = req.cartLines().stream()
                        .map(c -> new SaleAndAuditDao.SaleLineRequest(
                                c.getMedication().getId(),
                                c.getMedication().getCommercialName(),
                                c.getQuantity(),
                                c.getPriceBase(),
                                c.isUnitSale()))
                        .toList();
                Sale saved = saleDao.persistSaleWithFefo(sale, lineRequests);
                saleDao.recordAuditLog(
                        user != null ? user.getId() : null,
                        user != null ? user.getUsername() : "system",
                        "CREATE_SALE",
                        "SALE",
                        saved.getReceiptNumber(),
                        "Montant net=" + breakdown.netAfterDiscountBase() + " (" + req.paymentMethod().name() + ")"
                );
                String receipt = formatReceipt(saved, AppSession.getPharmacySettings(), currency);
                return new CheckoutResult(saved, false, receipt);
            } catch (SQLException e) {
                // Si la erreur est une insuffisance de stock metier, on la remonte directement.
                if (e.getMessage() != null && e.getMessage().contains("Stock non expire insuffisant")) {
                    throw e;
                }
                // Sinon coupure reseau/SQL : bascule en file d'attente hors-ligne
            }
        }

        OfflineSaleRecord offlineRecord = buildOfflineRecord(req, user, currency, txUuid, receiptNumber);
        offlineSyncService.enqueueSale(offlineRecord);

        // Construit les lignes d'aperçu du ticket hors-ligne
        for (CartLine c : req.cartLines()) {
            SaleItem item = new SaleItem();
            item.setMedicationId(c.getMedication().getId());
            item.setMedicationNameSnapshot(c.getMedication().getCommercialName());
            item.setBatchNumberSnapshot("HORS-LIGNE");
            item.setQuantity(c.getStockUnits());
            item.setSoldQuantity(c.getQuantity());
            item.setSaleUnit(c.isUnitSale() ? "UNITE" : "BOITE");
            item.setUnitPriceBase(c.getPriceBase());
            item.setLineTotalBase(c.getLineTotalBase());
            sale.getItems().add(item);
        }
        String receipt = formatReceipt(sale, AppSession.getPharmacySettings(), currency);
        return new CheckoutResult(sale, true, receipt);
    }

    private Sale buildSaleObject(CheckoutRequest req, PricingCalculator.Breakdown b, User user,
                               Currency currency, String txUuid, String receiptNumber) {
        Sale sale = new Sale();
        sale.setReceiptNumber(receiptNumber);
        sale.setClientTxUuid(txUuid);
        sale.setUserId(user != null ? user.getId() : null);
        sale.setSellerName(user != null ? user.getFullName() : "Operateur");
        if (req.patient() != null) {
            sale.setPatientId(req.patient().getId());
            sale.setPatientName(req.patient().getFullName());
        }
        sale.setInsuranceProviderId(req.insuranceProviderId());
        sale.setCurrencyCode(currency.getCode());
        sale.setExchangeRateUsed(currency.getExchangeRateToBase());
        sale.setSubtotalBase(b.subtotalBase());
        sale.setDiscountBase(b.discountBase());
        sale.setInsuranceCoveredBase(b.insuranceCoveredBase());
        sale.setPatientDueBase(b.patientDueBase());
        sale.setAmountPaidBase(req.amountPaidBase());
        sale.setChangeDueBase(b.changeDueBase());
        sale.setPaymentMethod(req.paymentMethod());
        sale.setMobileMoneyOperator(req.mobileMoneyOperator());
        sale.setPaymentReference(req.paymentReference());
        sale.setStatus(Sale.Status.VALIDEE);
        sale.setSoldAt(LocalDateTime.now());
        return sale;
    }

    private OfflineSaleRecord buildOfflineRecord(CheckoutRequest req, User user, Currency currency,
                                                 String txUuid, String receiptNumber) {
        OfflineSaleRecord r = new OfflineSaleRecord();
        r.setClientTxUuid(txUuid);
        r.setReceiptNumber(receiptNumber);
        r.setUserId(user != null ? user.getId() : null);
        r.setUsername(user != null ? user.getUsername() : "offline");
        r.setPatientId(req.patient() != null ? req.patient().getId() : null);
        r.setInsuranceProviderId(req.insuranceProviderId());
        r.setCurrencyCode(currency.getCode());
        r.setExchangeRateUsed(currency.getExchangeRateToBase());
        r.setDiscountBase(req.discountBase());
        r.setInsuranceCoveragePercent(req.coveragePercent());
        r.setAmountPaidBase(req.amountPaidBase());
        r.setPaymentMethod(req.paymentMethod());
        r.setMobileMoneyOperator(req.mobileMoneyOperator());
        r.setPaymentReference(req.paymentReference());
        r.setSoldAt(LocalDateTime.now());
        r.setCashSessionId(AppSession.getCurrentCashSessionId());
        for (CartLine c : req.cartLines()) {
            OfflineSaleRecord.LineItem li = new OfflineSaleRecord.LineItem();
            li.setMedicationId(c.getMedication().getId());
            li.setMedicationName(c.getMedication().getCommercialName());
            li.setQuantity(c.getQuantity());
            li.setUnitPriceBase(c.getPriceBase());
            li.setSaleUnit(c.isUnitSale() ? "UNITE" : "BOITE");
            r.getItems().add(li);
        }
        return r;
    }

    public String formatReceipt(Sale sale, PharmacySettings settings, Currency currency) {
        StringBuilder sb = new StringBuilder();
        sb.append("==========================================\n");
        sb.append("  ").append(settings.getPharmacyName()).append("\n");
        if (settings.getAddress() != null && !settings.getAddress().isBlank()) {
            sb.append("  ").append(settings.getAddress()).append("\n");
        }
        if (settings.getPhone() != null && !settings.getPhone().isBlank()) {
            sb.append("  Tel: ").append(settings.getPhone()).append("\n");
        }
        if (settings.getTaxId() != null && !settings.getTaxId().isBlank()) {
            sb.append("  NIF/RCCM: ").append(settings.getTaxId()).append("\n");
        }
        sb.append("------------------------------------------\n");
        sb.append("Ticket : ").append(sale.getReceiptNumber()).append("\n");
        sb.append("Date   : ").append(sale.getSoldAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))).append("\n");
        if (sale.getSellerName() != null) {
            sb.append("Vendeur: ").append(sale.getSellerName()).append("\n");
        }
        if (sale.getPatientName() != null) {
            sb.append("Patient: ").append(sale.getPatientName()).append("\n");
        }
        sb.append("------------------------------------------\n");
        for (SaleItem item : sale.getItems()) {
            sb.append(item.getMedicationNameSnapshot()).append("\n");
            sb.append(String.format("  %d%s x %s   [Lot: %s]   %s%n",
                    item.getSoldQuantity(),
                    item.isUnitSale() ? " u" : "",
                    currencyService.formatBase(item.getUnitPriceBase(), currency),
                    item.getBatchNumberSnapshot() != null ? item.getBatchNumberSnapshot() : "-",
                    currencyService.formatBase(item.getLineTotalBase(), currency)));
        }
        sb.append("------------------------------------------\n");
        sb.append("Sous-total    : ").append(currencyService.formatBase(sale.getSubtotalBase(), currency)).append("\n");
        if (sale.getDiscountBase().compareTo(BigDecimal.ZERO) > 0) {
            sb.append("Remise        : -").append(currencyService.formatBase(sale.getDiscountBase(), currency)).append("\n");
        }
        if (sale.getInsuranceCoveredBase().compareTo(BigDecimal.ZERO) > 0) {
            sb.append("Part Assurance: -").append(currencyService.formatBase(sale.getInsuranceCoveredBase(), currency)).append("\n");
        }
        sb.append("NET A PAYER   : ").append(currencyService.formatBase(sale.getPatientDueBase(), currency)).append("\n");
        sb.append("Regle         : ").append(currencyService.formatBase(sale.getAmountPaidBase(), currency)).append("\n");
        sb.append("Monnaie       : ").append(currencyService.formatBase(sale.getChangeDueBase(), currency)).append("\n");
        sb.append("Paiement      : ").append(sale.getPaymentMethod().getLabel());
        if (sale.getMobileMoneyOperator() != null && !sale.getMobileMoneyOperator().isBlank()) {
            sb.append(" (").append(sale.getMobileMoneyOperator()).append(")");
        }
        sb.append("\n");
        sb.append("==========================================\n");
        if (settings.getReceiptFooter() != null && !settings.getReceiptFooter().isBlank()) {
            sb.append(settings.getReceiptFooter()).append("\n");
        }
        return sb.toString();
    }
}
