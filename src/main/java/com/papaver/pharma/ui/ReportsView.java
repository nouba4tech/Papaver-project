package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.CashSessionDao;
import com.papaver.pharma.dao.ReportDao;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Pilotage : evolution du chiffre d'affaires, repartition par mode de paiement, marges par produit,
 * ventes par employe, exports Excel et impression / PDF.
 */
public class ReportsView {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ReportDao reportDao = new ReportDao();
    private final CurrencyService currencyService = new CurrencyService();

    private final DatePicker fromPicker = new DatePicker(LocalDate.now().minusDays(29));
    private final DatePicker toPicker = new DatePicker(LocalDate.now());
    private final ComboBox<ReportDao.Option> userCombo = new ComboBox<>();

    private final Label kpiRevenue = new Label("-");
    private final Label kpiCount = new Label("-");
    private final Label kpiBasket = new Label("-");
    private final Label kpiMargin = new Label("-");

    private final CategoryAxis dayAxis = new CategoryAxis();
    private final NumberAxis revenueAxis = new NumberAxis();
    private final LineChart<String, Number> revenueChart = new LineChart<>(dayAxis, revenueAxis);
    private final PieChart paymentChart = new PieChart();
    private final CategoryAxis prodAxis = new CategoryAxis();
    private final NumberAxis marginAxis = new NumberAxis();
    private final BarChart<String, Number> topMarginChart = new BarChart<>(prodAxis, marginAxis);

    private final TableView<ReportDao.MarginRow> marginTable = new TableView<>();
    private final Label marginInsight = new Label();
    private final TableView<ReportDao.SellerRow> sellerTable = new TableView<>();

    private List<ReportDao.DayRow> lastDays = List.of();
    private List<CashSessionDao.PaymentLine> lastPayments = List.of();
    private List<ReportDao.MarginRow> lastMargins = List.of();
    private List<ReportDao.SellerRow> lastSellers = List.of();

    public Parent createView() {
        VBox root = new VBox(14);
        root.setPadding(new Insets(18));

        Label title = new Label("Rapports & Analyses");
        title.getStyleClass().add("page-title");

        Button d7 = quick("7 jours", 6);
        Button d30 = quick("30 jours", 29);
        Button month = new Button("Ce mois");
        month.getStyleClass().add("btn-secondary");
        month.setOnAction(e -> {
            fromPicker.setValue(LocalDate.now().withDayOfMonth(1));
            toPicker.setValue(LocalDate.now());
            refresh();
        });
        Button showBtn = new Button("Afficher");
        showBtn.getStyleClass().add("btn-primary");
        showBtn.setOnAction(e -> refresh());
        Button printBtn = new Button("Imprimer le rapport / PDF");
        printBtn.getStyleClass().add("btn-secondary");
        printBtn.setOnAction(e -> ReportOutput.printText(printBtn, "Rapport d'activite", buildReportText()));

        FlowPane filters = new FlowPane(8, 8, new Label("Du"), fromPicker, new Label("au"), toPicker, new Label("Employe"), userCombo,
                showBtn, d7, d30, month, printBtn);
        filters.setAlignment(Pos.CENTER_LEFT);
        for (Button b : new Button[]{showBtn, d7, d30, month, printBtn}) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }

        HBox kpis = new HBox(14,
                kpiCard("Chiffre d'affaires net", kpiRevenue, "#0097A7"),
                kpiCard("Nombre de ventes", kpiCount, "#004E6A"),
                kpiCard("Panier moyen", kpiBasket, "#0284C7"));
        if (seesFinance()) {
            kpis.getChildren().add(kpiCard("Marge brute (taux)", kpiMargin, "#0F766E"));
        }

        revenueChart.setTitle("Evolution du chiffre d'affaires (" + AppSession.getActiveCurrency().getSymbol() + ")");
        revenueChart.setLegendVisible(false);
        revenueChart.setCreateSymbols(true);
        revenueChart.setAnimated(false);
        revenueChart.setPrefHeight(300);
        HBox.setHgrow(revenueChart, Priority.ALWAYS);
        paymentChart.setTitle("Repartition par mode de paiement");
        paymentChart.setAnimated(false);
        paymentChart.setPrefSize(380, 300);
        paymentChart.setLabelsVisible(true);
        VBox revenueCard = card(revenueChart);
        HBox.setHgrow(revenueCard, Priority.ALWAYS);
        HBox chartsRow = new HBox(14, revenueCard, card(paymentChart));

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setPrefHeight(470);
        if (seesFinance()) {
            tabs.getTabs().add(new Tab("Marges par produit", buildMarginTab()));
        }
        tabs.getTabs().add(new Tab("Ventes par employe", buildSellerTab()));
        if (seesFinance()) {
            tabs.getTabs().add(new Tab("Exports", buildExportTab()));
        }

        root.getChildren().addAll(title, filters, kpis, chartsRow, tabs);
        ScrollPane scroll = new ScrollPane(root);
        scroll.setFitToWidth(true);
        try {
            userCombo.setItems(FXCollections.observableArrayList(reportDao.userOptions()));
            userCombo.getSelectionModel().selectFirst();
        } catch (Exception ignored) {
        }
        refresh();
        return scroll;
    }

    /** Marges et exports (qui contiennent des noms de patients) : admin et pharmacien uniquement. */
    private static boolean seesFinance() {
        return AuthService.canManageFinance(AppSession.getCurrentUser());
    }

    private Button quick(String label, int days) {
        Button b = new Button(label);
        b.getStyleClass().add("btn-secondary");
        b.setOnAction(e -> {
            fromPicker.setValue(LocalDate.now().minusDays(days));
            toPicker.setValue(LocalDate.now());
            refresh();
        });
        return b;
    }

    private VBox kpiCard(String label, Label value, String color) {
        VBox card = new VBox(6);
        card.getStyleClass().add("card");
        card.setPrefWidth(260);
        value.getStyleClass().add("kpi-value");
        value.setStyle("-fx-text-fill: " + color + ";");
        Label l = new Label(label);
        l.getStyleClass().add("kpi-label");
        card.getChildren().addAll(l, value);
        return card;
    }

    private VBox card(Node content) {
        VBox v = new VBox(content);
        v.getStyleClass().add("card");
        return v;
    }

    private VBox buildMarginTab() {
        TableColumn<ReportDao.MarginRow, String> name = new TableColumn<>("Produit");
        name.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().medicationName));
        TableColumn<ReportDao.MarginRow, String> qty = new TableColumn<>("Quantite vendue");
        qty.setCellValueFactory(c -> new SimpleStringProperty(qtyLabel(c.getValue())));
        TableColumn<ReportDao.MarginRow, String> rev = new TableColumn<>("CA (avant remise)");
        rev.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().revenueBase)));
        TableColumn<ReportDao.MarginRow, String> cost = new TableColumn<>("Cout d'achat");
        cost.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().costBase)));
        TableColumn<ReportDao.MarginRow, String> mar = new TableColumn<>("Marge");
        mar.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().marginBase())));
        TableColumn<ReportDao.MarginRow, String> rate = new TableColumn<>("Taux de marge");
        rate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().marginRatePercent().toPlainString() + " %"));
        marginTable.getColumns().setAll(List.of(name, qty, rev, cost, mar, rate));
        marginTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        marginTable.setPlaceholder(new Label("Aucune vente sur la periode."));
        marginTable.setPrefHeight(230);

        topMarginChart.setTitle("Top 10 des produits par marge");
        topMarginChart.setLegendVisible(false);
        topMarginChart.setAnimated(false);
        topMarginChart.setPrefHeight(200);

        marginInsight.setWrapText(true);
        marginInsight.setStyle("-fx-text-fill: #334155;");
        VBox box = new VBox(8, marginInsight, marginTable, topMarginChart);
        box.setPadding(new Insets(10));
        return box;
    }

    private VBox buildSellerTab() {
        TableColumn<ReportDao.SellerRow, String> n = new TableColumn<>("Employe");
        n.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().sellerName()));
        TableColumn<ReportDao.SellerRow, String> cnt = new TableColumn<>("Ventes");
        cnt.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().salesCount())));
        TableColumn<ReportDao.SellerRow, String> rev = new TableColumn<>("CA net");
        rev.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().netRevenueBase())));
        TableColumn<ReportDao.SellerRow, String> avg = new TableColumn<>("Panier moyen");
        avg.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().salesCount() == 0 ? "-"
                : currencyService.formatBase(c.getValue().netRevenueBase()
                .divide(BigDecimal.valueOf(c.getValue().salesCount()), 2, RoundingMode.HALF_UP))));
        sellerTable.getColumns().setAll(List.of(n, cnt, rev, avg));
        sellerTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(sellerTable, Priority.ALWAYS);
        VBox box = new VBox(8, sellerTable);
        box.setPadding(new Insets(10));
        return box;
    }

    private VBox buildExportTab() {
        Button exMargins = new Button("Marges par produit (Excel)");
        exMargins.getStyleClass().add("btn-secondary");
        exMargins.setOnAction(e -> exportMargins(exMargins));
        Button exDays = new Button("CA par jour (Excel)");
        exDays.getStyleClass().add("btn-secondary");
        exDays.setOnAction(e -> exportDays(exDays));
        Button exSales = new Button("Detail des ventes (Excel)");
        exSales.getStyleClass().add("btn-secondary");
        exSales.setOnAction(e -> exportSales(exSales));
        Button exSellers = new Button("Ventes par employe (Excel)");
        exSellers.getStyleClass().add("btn-secondary");
        exSellers.setOnAction(e -> exportSellers(exSellers));
        Label hint = new Label("Les fichiers CSV s'ouvrent directement dans Excel (separateur point-virgule, montants en devise de base). "
                + "Pour un PDF, utilisez \"Imprimer le rapport / PDF\" et choisissez l'imprimante \"Microsoft Print to PDF\".");
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #64748B;");
        VBox box = new VBox(10, new HBox(8, exMargins, exDays, exSales, exSellers), hint);
        box.setPadding(new Insets(10));
        return box;
    }

    private ReportDao.Filter filter() {
        LocalDate from = fromPicker.getValue() != null ? fromPicker.getValue() : LocalDate.now().minusDays(29);
        LocalDate to = toPicker.getValue() != null ? toPicker.getValue() : LocalDate.now();
        if (to.isBefore(from)) {
            LocalDate t = from;
            from = to;
            to = t;
        }
        ReportDao.Option u = userCombo.getValue();
        return new ReportDao.Filter(from, to, u != null ? u.id() : null, null);
    }

    public void refresh() {
        ReportDao.Filter f = filter();
        try {
            lastDays = reportDao.dailyRevenue(f);
            lastPayments = reportDao.paymentBreakdown(f);
            lastMargins = reportDao.margins(f);
            lastSellers = reportDao.sellers(f);
        } catch (Exception e) {
            kpiRevenue.setText("Hors-ligne");
            marginInsight.setText("Base MySQL indisponible : " + e.getMessage());
            return;
        }

        BigDecimal revenue = lastDays.stream().map(ReportDao.DayRow::netRevenueBase).reduce(BigDecimal.ZERO, BigDecimal::add);
        int count = lastDays.stream().mapToInt(ReportDao.DayRow::salesCount).sum();
        BigDecimal grossRevenue = lastMargins.stream().map(m -> m.revenueBase).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal margin = lastMargins.stream().map(ReportDao.MarginRow::marginBase).reduce(BigDecimal.ZERO, BigDecimal::add);
        kpiRevenue.setText(currencyService.formatBase(revenue));
        kpiCount.setText(String.valueOf(count));
        kpiBasket.setText(count == 0 ? "-" : currencyService.formatBase(revenue.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP)));
        kpiMargin.setText(currencyService.formatBase(margin) + (grossRevenue.signum() == 0 ? ""
                : " (" + margin.multiply(BigDecimal.valueOf(100)).divide(grossRevenue, 1, RoundingMode.HALF_UP) + " %)"));

        // Courbe du CA
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (ReportDao.DayRow d : lastDays) {
            series.getData().add(new XYChart.Data<>(d.day().format(DAY), display(d.netRevenueBase())));
        }
        revenueChart.getData().setAll(List.of(series));
        revenueChart.setTitle("Evolution du chiffre d'affaires (" + AppSession.getActiveCurrency().getSymbol() + ") - "
                + f.from().format(D) + " au " + f.to().format(D));

        // Camembert modes de paiement
        List<PieChart.Data> slices = new ArrayList<>();
        for (CashSessionDao.PaymentLine l : lastPayments) {
            if (l.netRevenueBase.signum() > 0) {
                slices.add(new PieChart.Data(l.method.getLabel() + " (" + l.salesCount + ")", display(l.netRevenueBase).doubleValue()));
            }
        }
        paymentChart.setData(FXCollections.observableArrayList(slices));

        // Marges
        marginTable.setItems(FXCollections.observableArrayList(lastMargins));
        XYChart.Series<String, Number> top = new XYChart.Series<>();
        lastMargins.stream().limit(10).forEach(m -> top.getData().add(new XYChart.Data<>(shortName(m.medicationName), display(m.marginBase()))));
        topMarginChart.getData().setAll(List.of(top));
        marginInsight.setText(buildInsight());

        sellerTable.setItems(FXCollections.observableArrayList(lastSellers));
    }

    private String buildInsight() {
        if (lastMargins.isEmpty()) {
            return "Aucune vente sur la periode.";
        }
        ReportDao.MarginRow best = lastMargins.get(0);
        ReportDao.MarginRow worst = lastMargins.get(lastMargins.size() - 1);
        ReportDao.MarginRow bestRate = lastMargins.stream()
                .filter(m -> m.revenueBase.signum() > 0)
                .max((a, b) -> a.marginRatePercent().compareTo(b.marginRatePercent())).orElse(best);
        StringBuilder sb = new StringBuilder();
        sb.append("Plus rentable : ").append(best.medicationName).append(" (").append(currencyService.formatBase(best.marginBase()))
                .append(" de marge). Meilleur taux : ").append(bestRate.medicationName).append(" (")
                .append(bestRate.marginRatePercent()).append(" %). Moins rentable : ").append(worst.medicationName)
                .append(" (").append(currencyService.formatBase(worst.marginBase())).append(").");
        long negatives = lastMargins.stream().filter(m -> m.marginBase().signum() < 0).count();
        if (negatives > 0) {
            sb.append("  Attention : ").append(negatives).append(" produit(s) vendu(s) a perte - verifiez les prix.");
        }
        sb.append("  Le CA par produit est calcule avant les remises globales du ticket.");
        return sb.toString();
    }

    private Number display(BigDecimal base) {
        return currencyService.convertFromBase(base, AppSession.getActiveCurrency()).doubleValue();
    }

    private String shortName(String s) {
        return s == null ? "" : (s.length() > 18 ? s.substring(0, 17) + "." : s);
    }

    private String qtyLabel(ReportDao.MarginRow r) {
        if (r.unitsSold == 0) {
            return String.valueOf(r.boxesSold);
        }
        return r.boxesSold + " bte + " + r.unitsSold + " u";
    }

    // ------------------------------------------------------------------ exports

    private String period(ReportDao.Filter f) {
        return f.from() + "-au-" + f.to();
    }

    private void exportMargins(Node owner) {
        List<List<String>> rows = new ArrayList<>();
        for (ReportDao.MarginRow m : lastMargins) {
            rows.add(List.of(m.medicationName, String.valueOf(m.boxesSold), String.valueOf(m.unitsSold),
                    ReportOutput.num(m.revenueBase), ReportOutput.num(m.costBase), ReportOutput.num(m.marginBase()),
                    m.marginRatePercent().toPlainString().replace('.', ',')));
        }
        ReportOutput.exportCsv(owner.getScene().getWindow(), "marges-" + period(filter()),
                List.of("Produit", "Boites vendues", "Unites vendues", "CA", "Cout achat", "Marge", "Taux marge %"), rows);
    }

    private void exportDays(Node owner) {
        List<List<String>> rows = new ArrayList<>();
        for (ReportDao.DayRow d : lastDays) {
            rows.add(List.of(d.day().format(D), String.valueOf(d.salesCount()), ReportOutput.num(d.netRevenueBase())));
        }
        ReportOutput.exportCsv(owner.getScene().getWindow(), "ca-journalier-" + period(filter()),
                List.of("Date", "Nombre de ventes", "CA net"), rows);
    }

    private void exportSellers(Node owner) {
        List<List<String>> rows = new ArrayList<>();
        for (ReportDao.SellerRow s : lastSellers) {
            rows.add(List.of(s.sellerName(), String.valueOf(s.salesCount()), ReportOutput.num(s.netRevenueBase())));
        }
        ReportOutput.exportCsv(owner.getScene().getWindow(), "ventes-par-employe-" + period(filter()),
                List.of("Employe", "Ventes", "CA net"), rows);
    }

    private void exportSales(Node owner) {
        try {
            ReportDao.Filter f = filter();
            List<List<String>> rows = new ArrayList<>();
            DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
            for (ReportDao.SaleRow r : reportDao.salesDetail(f)) {
                rows.add(List.of(r.receiptNumber, r.soldAt != null ? r.soldAt.format(dt) : "", nz(r.sellerName),
                        nz(r.registerName), nz(r.patientName), nz(r.insuranceName), r.paymentMethod.getLabel(),
                        ReportOutput.num(r.subtotalBase), ReportOutput.num(r.discountBase), ReportOutput.num(r.insuranceBase),
                        ReportOutput.num(r.patientDueBase), r.status));
            }
            ReportOutput.exportCsv(owner.getScene().getWindow(), "ventes-" + period(f),
                    List.of("Ticket", "Date", "Vendeur", "Caisse", "Patient", "Assurance", "Mode paiement", "Sous-total",
                            "Remise", "Part assurance", "Net patient", "Statut"), rows);
        } catch (Exception e) {
            UiUtils.showError("Export", e.getMessage());
        }
    }

    private String buildReportText() {
        ReportDao.Filter f = filter();
        StringBuilder sb = new StringBuilder();
        sb.append(AppSession.getPharmacySettings().getPharmacyName()).append("\n");
        sb.append("RAPPORT D'ACTIVITE du ").append(f.from().format(D)).append(" au ").append(f.to().format(D));
        ReportDao.Option u = userCombo.getValue();
        if (u != null && u.id() != null) {
            sb.append(" - ").append(u.label());
        }
        sb.append("\n\n");
        sb.append("CA net        : ").append(kpiRevenue.getText()).append("\n");
        sb.append("Ventes        : ").append(kpiCount.getText()).append("\n");
        sb.append("Panier moyen  : ").append(kpiBasket.getText()).append("\n");
        if (seesFinance()) {
            sb.append("Marge brute   : ").append(kpiMargin.getText()).append("\n");
        }
        sb.append("\n");

        sb.append("PAR MODE DE PAIEMENT\n");
        for (CashSessionDao.PaymentLine l : lastPayments) {
            sb.append("  ").append(ReportOutput.padRight(l.method.getLabel(), 20))
                    .append(ReportOutput.padLeft(String.valueOf(l.salesCount), 6))
                    .append(ReportOutput.padLeft(currencyService.formatBase(l.netRevenueBase), 20)).append("\n");
        }
        sb.append("\nPAR EMPLOYE\n");
        for (ReportDao.SellerRow s : lastSellers) {
            sb.append("  ").append(ReportOutput.padRight(s.sellerName(), 30))
                    .append(ReportOutput.padLeft(String.valueOf(s.salesCount()), 6))
                    .append(ReportOutput.padLeft(currencyService.formatBase(s.netRevenueBase()), 20)).append("\n");
        }
        if (seesFinance()) {
            appendMargins(sb);
        }
        sb.append("\nCA PAR JOUR\n");
        for (ReportDao.DayRow d : lastDays) {
            if (d.salesCount() > 0) {
                sb.append("  ").append(d.day().format(D)).append(ReportOutput.padLeft(String.valueOf(d.salesCount()), 6))
                        .append(ReportOutput.padLeft(currencyService.formatBase(d.netRevenueBase()), 20)).append("\n");
            }
        }
        return sb.toString();
    }

    private void appendMargins(StringBuilder sb) {
        sb.append("\nMARGES PAR PRODUIT\n");
        sb.append("  ").append(ReportOutput.padRight("Produit", 28)).append(ReportOutput.padLeft("Qte", 14))
                .append(ReportOutput.padLeft("CA", 16)).append(ReportOutput.padLeft("Marge", 16))
                .append(ReportOutput.padLeft("Taux", 8)).append("\n");
        for (ReportDao.MarginRow m : lastMargins) {
            sb.append("  ").append(ReportOutput.padRight(m.medicationName, 28))
                    .append(ReportOutput.padLeft(qtyLabel(m), 14))
                    .append(ReportOutput.padLeft(currencyService.formatBase(m.revenueBase), 16))
                    .append(ReportOutput.padLeft(currencyService.formatBase(m.marginBase()), 16))
                    .append(ReportOutput.padLeft(m.marginRatePercent() + "%", 8)).append("\n");
        }
    }

    private static String nz(String s) {
        return s != null ? s : "";
    }
}
