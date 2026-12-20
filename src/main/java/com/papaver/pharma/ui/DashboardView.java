package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.dao.ReportDao;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.model.AuditLog;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.StockBatch;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class DashboardView {
    private final SaleAndAuditDao saleDao = new SaleAndAuditDao();
    private final MedicationAndBatchDao medDao = new MedicationAndBatchDao();
    private final CurrencyService currencyService = new CurrencyService();

    private final Label kpiTodayRev = new Label("-");
    private final Label kpiMonthRev = new Label("-");
    private final Label kpiTodayInsurance = new Label("-");
    private final Label kpiAlerts = new Label("-");
    private final Label kpiAlertsDetail = new Label("");
    private final VBox paymentBreakdownBox = new VBox(6);
    private final TableView<StockBatch> expiryTable = new TableView<>();
    private final TableView<Medication> lowStockTable = new TableView<>();
    private final TableView<AuditLog> auditTable = new TableView<>();
    private final ReportDao reportDao = new ReportDao();
    private final Label kpiStockValue = new Label("-");
    private final LineChart<String, Number> trendChart = new LineChart<>(new CategoryAxis(), new NumberAxis());

    public Parent createView() {
        VBox root = new VBox(16);
        root.setPadding(new Insets(20));

        HBox header = new HBox(12);
        Label title = new Label("Tableau de Bord Officine");
        title.getStyleClass().add("page-title");
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button refreshBtn = new Button("Actualiser");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> refresh());
        header.getChildren().addAll(title, spacer, refreshBtn);

        GridPane kpiGrid = new GridPane();
        kpiGrid.setHgap(14);
        kpiGrid.setVgap(14);
        kpiGrid.add(createKpiCard("Chiffre d'affaires (Jour)", kpiTodayRev, "#0097A7"), 0, 0);
        kpiGrid.add(createKpiCard("Chiffre d'affaires (Mois)", kpiMonthRev, "#004E6A"), 1, 0);
        kpiGrid.add(createKpiCard("Tiers-Payant / Assurances (Jour)", kpiTodayInsurance, "#0284C7"), 2, 0);
        VBox alertsCard = createKpiCard("Alertes Stock & Peremptions", kpiAlerts, "#E53935");
        kpiAlertsDetail.getStyleClass().add("kpi-label");
        alertsCard.getChildren().add(kpiAlertsDetail);
        kpiGrid.add(alertsCard, 3, 0);
        boolean seesFinance = AuthService.canManageFinance(AppSession.getCurrentUser());
        if (seesFinance) {
            kpiGrid.add(createKpiCard("Valeur du stock (cout d'achat)", kpiStockValue, "#0F766E"), 4, 0);
        }

        VBox paymentCard = new VBox(8);
        paymentCard.getStyleClass().add("card");
        Label payTitle = new Label("Encaissements du jour par canal");
        payTitle.setStyle("-fx-font-weight: bold;");
        paymentCard.getChildren().addAll(payTitle, paymentBreakdownBox);

        setupExpiryTable();
        setupLowStockTable();
        setupAuditTable();

        HBox alertsRow = new HBox(14);
        VBox expCard = new VBox(8, new Label("Lots proches de peremption (< 90j) ou expires"), expiryTable);
        expCard.getStyleClass().add("card");
        HBox.setHgrow(expCard, Priority.ALWAYS);

        VBox lowCard = new VBox(8, new Label("Produits en rupture ou stock critique"), lowStockTable);
        lowCard.getStyleClass().add("card");
        HBox.setHgrow(lowCard, Priority.ALWAYS);
        alertsRow.getChildren().addAll(expCard, lowCard);

        VBox auditCard = new VBox(8, new Label("Journal d'audit recent"), auditTable);
        auditCard.getStyleClass().add("card");
        VBox.setVgrow(auditCard, Priority.ALWAYS);

        trendChart.setLegendVisible(false);
        trendChart.setAnimated(false);
        trendChart.setPrefHeight(230);
        VBox trendCard = new VBox(8, trendChart);
        trendCard.getStyleClass().add("card");
        HBox.setHgrow(trendCard, Priority.ALWAYS);
        paymentCard.setPrefWidth(320);
        HBox salesRow = new HBox(14, trendCard, paymentCard);

        root.getChildren().addAll(header, kpiGrid, salesRow, alertsRow);
        if (seesFinance) {
            root.getChildren().add(auditCard);
        }
        refresh();
        return root;
    }

    private VBox createKpiCard(String labelText, Label valueLabel, String accentColor) {
        VBox card = new VBox(6);
        card.getStyleClass().add("card");
        card.setPrefWidth(260);
        valueLabel.getStyleClass().add("kpi-value");
        valueLabel.setStyle("-fx-text-fill: " + accentColor + ";");
        Label lbl = new Label(labelText);
        lbl.getStyleClass().add("kpi-label");
        card.getChildren().addAll(lbl, valueLabel);
        return card;
    }

    private void setupExpiryTable() {
        expiryTable.setPrefHeight(200);
        TableColumn<StockBatch, String> medCol = new TableColumn<>("Medicament");
        medCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMedicationName()));
        TableColumn<StockBatch, String> lotCol = new TableColumn<>("Lot");
        lotCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBatchNumber()));
        TableColumn<StockBatch, String> expCol = new TableColumn<>("Expiration");
        expCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getExpiryDate() != null ? c.getValue().getExpiryDate().toString() : "-"));
        TableColumn<StockBatch, String> qtyCol = new TableColumn<>("Qte");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRemainingLabel()));
        expiryTable.getColumns().setAll(medCol, lotCol, expCol, qtyCol);
        expiryTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void setupLowStockTable() {
        lowStockTable.setPrefHeight(200);
        TableColumn<Medication, String> medCol = new TableColumn<>("Medicament");
        medCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCommercialName()));
        TableColumn<Medication, String> stockCol = new TableColumn<>("Stock");
        stockCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStockLabel()));
        TableColumn<Medication, String> minCol = new TableColumn<>("Seuil Min");
        minCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getMinStockThreshold())));
        lowStockTable.getColumns().setAll(medCol, stockCol, minCol);
        lowStockTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void setupAuditTable() {
        auditTable.setPrefHeight(180);
        TableColumn<AuditLog, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getCreatedAt() != null
                        ? c.getValue().getCreatedAt().format(DateTimeFormatter.ofPattern("dd/MM HH:mm:ss"))
                        : "-"));
        TableColumn<AuditLog, String> userCol = new TableColumn<>("Utilisateur");
        userCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getUsername()));
        TableColumn<AuditLog, String> actCol = new TableColumn<>("Action");
        actCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getAction()));
        TableColumn<AuditLog, String> detCol = new TableColumn<>("Details");
        detCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDetails()));
        auditTable.getColumns().setAll(dateCol, userCol, actCol, detCol);
        auditTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    public void refresh() {
        try {
            SaleAndAuditDao.DashboardStats stats = saleDao.loadDashboardStats();
            kpiTodayRev.setText(currencyService.formatBase(stats.getTodayRevenueBase())
                    + " (" + stats.getTodaySalesCount() + " ventes)");
            kpiMonthRev.setText(currencyService.formatBase(stats.getMonthRevenueBase()));
            kpiTodayInsurance.setText(currencyService.formatBase(stats.getTodayInsuranceClaimBase()));
            kpiAlerts.setText(stats.getLowStockCount() + " stocks bas");
            kpiAlertsDetail.setText(stats.getExpiringSoonCount() + " lots < 90 j | "
                    + stats.getExpiredWithStockCount() + " expires");

            paymentBreakdownBox.getChildren().clear();
            if (stats.getRevenueByPaymentMethod().isEmpty()) {
                paymentBreakdownBox.getChildren().add(new Label("Aucune vente enregistree aujourd'hui."));
            } else {
                for (Map.Entry<String, BigDecimal> entry : stats.getRevenueByPaymentMethod().entrySet()) {
                    String label;
                    try {
                        label = com.papaver.pharma.model.PaymentMethod.valueOf(entry.getKey()).getLabel();
                    } catch (IllegalArgumentException ex) {
                        label = entry.getKey();
                    }
                    paymentBreakdownBox.getChildren().add(new Label(
                            label + " : " + currencyService.formatBase(entry.getValue())));
                }
            }

            List<StockBatch> batches = medDao.findBatches(null, false).stream()
                    .filter(b -> b.isExpired() || b.isExpiringWithinDays(90))
                    .toList();
            expiryTable.setItems(FXCollections.observableArrayList(batches));

            List<Medication> lowMeds = medDao.searchMedications("", true).stream()
                    .filter(Medication::isLowStock)
                    .toList();
            lowStockTable.setItems(FXCollections.observableArrayList(lowMeds));

            auditTable.setItems(FXCollections.observableArrayList(saleDao.findRecentAuditLogs(20)));

            kpiStockValue.setText(currencyService.formatBase(medDao.computeStockValueBase()));
            java.time.LocalDate today = java.time.LocalDate.now();
            XYChart.Series<String, Number> series = new XYChart.Series<>();
            for (ReportDao.DayRow d : reportDao.dailyRevenue(new ReportDao.Filter(today.minusDays(13), today, null, null))) {
                series.getData().add(new XYChart.Data<>(d.day().format(DateTimeFormatter.ofPattern("dd/MM")),
                        currencyService.convertFromBase(d.netRevenueBase(), AppSession.getActiveCurrency()).doubleValue()));
            }
            trendChart.getData().setAll(java.util.List.of(series));
            trendChart.setTitle("Chiffre d'affaires des 14 derniers jours (" + AppSession.getActiveCurrency().getSymbol() + ")");
        } catch (Exception e) {
            kpiTodayRev.setText("Hors-ligne");
            kpiMonthRev.setText("Hors-ligne");
        }
    }
}
