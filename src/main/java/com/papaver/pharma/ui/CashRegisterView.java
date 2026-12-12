package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.CashSessionDao;
import com.papaver.pharma.dao.ReportDao;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.model.CashSession;
import com.papaver.pharma.model.User;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Gestion de caisse : ouverture avec fond de caisse, cloture avec comptage des especes et ecart,
 * recapitulatif (ticket Z), historique des clotures, ventes par mode de paiement avec filtres et export.
 */
public class CashRegisterView {
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final CashSessionDao cashDao = new CashSessionDao();
    private final ReportDao reportDao = new ReportDao();
    private final SaleAndAuditDao auditDao = new SaleAndAuditDao();
    private final CurrencyService currencyService = new CurrencyService();
    private final Runnable onSessionChanged;

    private final Label statusLabel = new Label();
    private final Label floatLabel = new Label("-");
    private final Label expectedCashLabel = new Label("-");
    private final Label totalsLabel = new Label("-");
    private final Button openBtn = new Button("Ouvrir la caisse");
    private final Button closeBtn = new Button("Cloturer la caisse");
    private final Button printZBtn = new Button("Imprimer le recapitulatif");
    private final TableView<CashSessionDao.PaymentLine> currentTable = new TableView<>();

    private final TableView<CashSession> historyTable = new TableView<>();

    private final DatePicker fromPicker = new DatePicker(LocalDate.now().withDayOfMonth(1));
    private final DatePicker toPicker = new DatePicker(LocalDate.now());
    private final ComboBox<String> registerCombo = new ComboBox<>();
    private final ComboBox<ReportDao.Option> userCombo = new ComboBox<>();
    private final TableView<CashSessionDao.PaymentLine> periodTable = new TableView<>();
    private final Label periodTotals = new Label();

    private CashSession currentSession;

    public CashRegisterView(Runnable onSessionChanged) {
        this.onSessionChanged = onSessionChanged;
    }

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));

        Label title = new Label("Caisse : Ouverture, Cloture & Encaissements");
        title.getStyleClass().add("page-title");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        tabs.getTabs().add(new Tab("Ma caisse", buildCurrentTab()));
        tabs.getTabs().add(new Tab("Historique des clotures", buildHistoryTab()));
        if (AuthService.canManageSettings(AppSession.getCurrentUser())) {
            tabs.getTabs().add(new Tab("Ventes par mode de paiement", buildPeriodTab()));
        }

        root.getChildren().addAll(title, tabs);
        refresh();
        return root;
    }

    // ------------------------------------------------------------------ Ma caisse

    private VBox buildCurrentTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        statusLabel.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");

        openBtn.getStyleClass().add("btn-primary");
        openBtn.setOnAction(e -> {
            if (promptOpenSession(openBtn)) {
                refresh();
                notifyChanged();
            }
        });
        closeBtn.getStyleClass().add("btn-danger");
        closeBtn.setOnAction(e -> {
            if (currentSession != null) {
                closeSessionDialog(currentSession);
            }
        });
        printZBtn.getStyleClass().add("btn-secondary");
        printZBtn.setOnAction(e -> {
            if (currentSession != null) {
                showSummary(currentSession.getId(), printZBtn);
            }
        });
        Button refreshBtn = new Button("Actualiser");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> refresh());

        HBox actions = new HBox(8, openBtn, closeBtn, printZBtn, refreshBtn);

        GridPane info = new GridPane();
        info.setHgap(16);
        info.setVgap(6);
        expectedCashLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #0097A7;");
        info.addRow(0, new Label("Fond de caisse :"), floatLabel);
        info.addRow(1, new Label("Especes attendues dans le tiroir :"), expectedCashLabel);
        info.addRow(2, new Label("Totaux de la session :"), totalsLabel);

        setupPaymentTable(currentTable);
        VBox.setVgrow(currentTable, Priority.ALWAYS);

        Label hint = new Label("Les especes attendues = fond de caisse + part patient des ventes en especes. "
                + "Les paiements mixtes sont a ventiler manuellement lors du comptage.");
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");

        box.getChildren().addAll(statusLabel, actions, info, new Label("Encaissements de la session par mode de paiement"),
                currentTable, hint);
        return box;
    }

    private void setupPaymentTable(TableView<CashSessionDao.PaymentLine> table) {
        TableColumn<CashSessionDao.PaymentLine, String> m = new TableColumn<>("Mode de paiement");
        m.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().method.getLabel()));
        TableColumn<CashSessionDao.PaymentLine, String> n = new TableColumn<>("Nb ventes");
        n.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().salesCount)));
        TableColumn<CashSessionDao.PaymentLine, String> net = new TableColumn<>("CA net");
        net.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().netRevenueBase)));
        TableColumn<CashSessionDao.PaymentLine, String> ins = new TableColumn<>("Part assurance (a facturer)");
        ins.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().insuranceBase)));
        TableColumn<CashSessionDao.PaymentLine, String> due = new TableColumn<>("Encaisse patient");
        due.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().patientCollectedBase)));
        table.getColumns().setAll(List.of(m, n, net, ins, due));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Aucune vente."));
    }

    private void refreshCurrent() {
        User user = AppSession.getCurrentUser();
        currentSession = null;
        try {
            if (user != null) {
                currentSession = cashDao.findOpenSessionForUser(user.getId()).orElse(null);
            }
        } catch (Exception e) {
            statusLabel.setText("Base MySQL indisponible : etat de la caisse inconnu.");
            openBtn.setDisable(true);
            closeBtn.setDisable(true);
            printZBtn.setDisable(true);
            return;
        }
        if (currentSession == null) {
            AppSession.setCurrentCashSession(null, null);
            statusLabel.setText("Aucune caisse ouverte. Ouvrez une caisse avant d'encaisser au comptoir.");
            statusLabel.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #E53935;");
            floatLabel.setText("-");
            expectedCashLabel.setText("-");
            totalsLabel.setText("-");
            currentTable.getItems().clear();
            openBtn.setDisable(false);
            closeBtn.setDisable(true);
            printZBtn.setDisable(true);
            return;
        }
        AppSession.setCurrentCashSession(currentSession.getId(), currentSession.getRegisterName());
        statusLabel.setText(currentSession.getRegisterName() + " ouverte depuis le "
                + currentSession.getOpenedAt().format(DT) + " par " + currentSession.getUserName());
        statusLabel.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #0F766E;");
        openBtn.setDisable(true);
        closeBtn.setDisable(false);
        printZBtn.setDisable(false);
        try {
            CashSessionDao.SessionSummary s = cashDao.computeSummary(currentSession.getId());
            floatLabel.setText(currencyService.formatBase(s.session.getOpeningFloatBase()));
            expectedCashLabel.setText(currencyService.formatBase(s.expectedCashBase));
            totalsLabel.setText(s.totalCount() + " vente(s) | CA net " + currencyService.formatBase(s.totalNet())
                    + " | assurances " + currencyService.formatBase(s.totalInsurance())
                    + (s.cancelledCount > 0 ? " | " + s.cancelledCount + " annulation(s)" : ""));
            currentTable.setItems(FXCollections.observableArrayList(s.lines));
        } catch (Exception e) {
            totalsLabel.setText("Erreur : " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ Historique

    private VBox buildHistoryTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        Button viewBtn = new Button("Voir / imprimer le recapitulatif");
        viewBtn.getStyleClass().add("btn-primary");
        viewBtn.setOnAction(e -> {
            CashSession sel = historyTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                showSummary(sel.getId(), viewBtn);
            }
        });
        Button closeOtherBtn = new Button("Cloturer la caisse selectionnee");
        closeOtherBtn.getStyleClass().add("btn-danger");
        closeOtherBtn.setDisable(!AuthService.canCancelSales(AppSession.getCurrentUser()));
        closeOtherBtn.setOnAction(e -> {
            CashSession sel = historyTable.getSelectionModel().getSelectedItem();
            if (sel == null || !sel.isOpen()) {
                UiUtils.showInfo("Cloture", "Selectionnez une caisse encore ouverte.");
                return;
            }
            closeSessionDialog(sel);
        });
        Button exportBtn = new Button("Exporter (Excel)");
        exportBtn.getStyleClass().add("btn-secondary");
        exportBtn.setOnAction(e -> exportHistory(exportBtn));

        TableColumn<CashSession, String> reg = new TableColumn<>("Caisse");
        reg.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRegisterName()));
        TableColumn<CashSession, String> usr = new TableColumn<>("Caissier");
        usr.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getUserName()));
        TableColumn<CashSession, String> op = new TableColumn<>("Ouverture");
        op.setCellValueFactory(c -> new SimpleStringProperty(fmt(c.getValue().getOpenedAt())));
        TableColumn<CashSession, String> cl = new TableColumn<>("Cloture");
        cl.setCellValueFactory(c -> new SimpleStringProperty(fmt(c.getValue().getClosedAt())));
        TableColumn<CashSession, String> fl = new TableColumn<>("Fond");
        fl.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().getOpeningFloatBase())));
        TableColumn<CashSession, String> ex = new TableColumn<>("Especes attendues");
        ex.setCellValueFactory(c -> new SimpleStringProperty(money(c.getValue().getExpectedCashBase())));
        TableColumn<CashSession, String> co = new TableColumn<>("Especes comptees");
        co.setCellValueFactory(c -> new SimpleStringProperty(money(c.getValue().getCountedCashBase())));
        TableColumn<CashSession, String> df = new TableColumn<>("Ecart");
        df.setCellValueFactory(c -> new SimpleStringProperty(diffLabel(c.getValue().getDifferenceBase())));
        TableColumn<CashSession, String> st = new TableColumn<>("Statut");
        st.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isOpen() ? "OUVERTE" : "Cloturee"));
        historyTable.getColumns().setAll(List.of(reg, usr, op, cl, fl, ex, co, df, st));
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(historyTable, Priority.ALWAYS);

        box.getChildren().addAll(new HBox(8, viewBtn, closeOtherBtn, exportBtn), historyTable);
        return box;
    }

    private void refreshHistory() {
        try {
            historyTable.setItems(FXCollections.observableArrayList(cashDao.findSessions(200)));
        } catch (Exception ignored) {
        }
    }

    private void exportHistory(Node owner) {
        List<List<String>> rows = new ArrayList<>();
        for (CashSession s : historyTable.getItems()) {
            rows.add(List.of(s.getRegisterName(), nz(s.getUserName()), fmt(s.getOpenedAt()), fmt(s.getClosedAt()),
                    ReportOutput.num(s.getOpeningFloatBase()), ReportOutput.num(s.getExpectedCashBase()),
                    ReportOutput.num(s.getCountedCashBase()), ReportOutput.num(s.getDifferenceBase()),
                    s.isOpen() ? "OUVERTE" : "CLOTUREE", nz(s.getNotes())));
        }
        ReportOutput.exportCsv(owner.getScene().getWindow(), "clotures-caisse-" + LocalDate.now(),
                List.of("Caisse", "Caissier", "Ouverture", "Cloture", "Fond de caisse", "Especes attendues",
                        "Especes comptees", "Ecart", "Statut", "Notes"), rows);
    }

    // ------------------------------------------------------------------ Ventes par mode de paiement

    private VBox buildPeriodTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        Button showBtn = new Button("Afficher");
        showBtn.getStyleClass().add("btn-primary");
        showBtn.setOnAction(e -> refreshPeriod());
        Button exportBtn = new Button("Exporter le detail des ventes (Excel)");
        exportBtn.getStyleClass().add("btn-secondary");
        exportBtn.setOnAction(e -> exportPeriodDetail(exportBtn));

        HBox filters = new HBox(8, new Label("Du"), fromPicker, new Label("au"), toPicker,
                new Label("Caisse"), registerCombo, new Label("Employe"), userCombo, showBtn, exportBtn);
        filters.setAlignment(Pos.CENTER_LEFT);

        setupPaymentTable(periodTable);
        VBox.setVgrow(periodTable, Priority.ALWAYS);
        periodTotals.setStyle("-fx-font-weight: bold;");

        box.getChildren().addAll(filters, periodTable, periodTotals);
        return box;
    }

    private ReportDao.Filter currentFilter() {
        LocalDate from = fromPicker.getValue() != null ? fromPicker.getValue() : LocalDate.now();
        LocalDate to = toPicker.getValue() != null ? toPicker.getValue() : LocalDate.now();
        if (to.isBefore(from)) {
            LocalDate t = from;
            from = to;
            to = t;
        }
        String reg = registerCombo.getValue();
        if (reg != null && reg.startsWith("Toutes")) {
            reg = null;
        }
        ReportDao.Option u = userCombo.getValue();
        return new ReportDao.Filter(from, to, u != null ? u.id() : null, reg);
    }

    private void refreshPeriod() {
        try {
            if (registerCombo.getItems().isEmpty()) {
                registerCombo.setItems(FXCollections.observableArrayList(reportDao.registerNames()));
                registerCombo.getSelectionModel().selectFirst();
                userCombo.setItems(FXCollections.observableArrayList(reportDao.userOptions()));
                userCombo.getSelectionModel().selectFirst();
            }
            List<CashSessionDao.PaymentLine> lines = reportDao.paymentBreakdown(currentFilter());
            periodTable.setItems(FXCollections.observableArrayList(lines));
            BigDecimal net = lines.stream().map(l -> l.netRevenueBase).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal ins = lines.stream().map(l -> l.insuranceBase).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal due = lines.stream().map(l -> l.patientCollectedBase).reduce(BigDecimal.ZERO, BigDecimal::add);
            int cnt = lines.stream().mapToInt(l -> l.salesCount).sum();
            periodTotals.setText("Total : " + cnt + " vente(s) | CA net " + currencyService.formatBase(net)
                    + " | part assurances " + currencyService.formatBase(ins)
                    + " | encaisse patients " + currencyService.formatBase(due));
        } catch (Exception e) {
            periodTotals.setText("Erreur : " + e.getMessage());
        }
    }

    private void exportPeriodDetail(Node owner) {
        try {
            ReportDao.Filter f = currentFilter();
            List<List<String>> rows = new ArrayList<>();
            for (ReportDao.SaleRow r : reportDao.salesDetail(f)) {
                rows.add(List.of(r.receiptNumber, fmt(r.soldAt), nz(r.sellerName), nz(r.registerName),
                        nz(r.patientName), nz(r.insuranceName), r.paymentMethod.getLabel(), nz(r.mobileMoneyOperator),
                        ReportOutput.num(r.subtotalBase), ReportOutput.num(r.discountBase),
                        ReportOutput.num(r.insuranceBase), ReportOutput.num(r.patientDueBase), r.status));
            }
            ReportOutput.exportCsv(owner.getScene().getWindow(), "ventes-" + f.from() + "-au-" + f.to(),
                    List.of("Ticket", "Date", "Vendeur", "Caisse", "Patient", "Assurance", "Mode paiement", "Operateur MoMo",
                            "Sous-total", "Remise", "Part assurance", "Net patient", "Statut"), rows);
        } catch (Exception e) {
            UiUtils.showError("Export", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ Dialogues

    /** Ouvre une caisse (fond de caisse). Utilisable depuis le POS. Retourne true si une caisse a ete ouverte. */
    public static boolean promptOpenSession(Node owner) {
        User user = AppSession.getCurrentUser();
        if (user == null) {
            return false;
        }
        CurrencyService cs = new CurrencyService();
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Ouverture de caisse");
        dialog.setHeaderText("Ouvrir une caisse pour " + user.getFullName());
        ButtonType okBtn = new ButtonType("Ouvrir la caisse", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okBtn, ButtonType.CANCEL);

        ComboBox<String> reg = new ComboBox<>(FXCollections.observableArrayList("Caisse 1", "Caisse 2", "Caisse 3", "Caisse 4"));
        reg.setEditable(true);
        reg.setValue("Caisse 1");
        TextField floatF = new TextField("0");
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));
        grid.addRow(0, new Label("Caisse :"), reg);
        grid.addRow(1, new Label("Fond de caisse (" + AppSession.getActiveCurrency().getSymbol() + ") :"), floatF);
        dialog.getDialogPane().setContent(grid);

        Optional<ButtonType> res = dialog.showAndWait();
        if (res.isEmpty() || res.get() != okBtn) {
            return false;
        }
        try {
            BigDecimal floatBase = cs.convertToBase(UiUtils.parseDecimal(floatF.getText(), BigDecimal.ZERO),
                    AppSession.getActiveCurrency());
            CashSession s = new CashSessionDao().openSession(reg.getEditor().getText(), floatBase, user.getId());
            AppSession.setCurrentCashSession(s.getId(), s.getRegisterName());
            new SaleAndAuditDao().recordAuditLog(user.getId(), user.getUsername(), "OPEN_CASH", "CASH_SESSION",
                    String.valueOf(s.getId()), s.getRegisterName() + " - fond " + floatBase);
            return true;
        } catch (Exception e) {
            UiUtils.showError("Ouverture impossible", e.getMessage());
            return false;
        }
    }

    private void closeSessionDialog(CashSession session) {
        CashSessionDao.SessionSummary summary;
        try {
            summary = cashDao.computeSummary(session.getId());
        } catch (Exception e) {
            UiUtils.showError("Cloture", e.getMessage());
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Cloture de caisse");
        dialog.setHeaderText(session.getRegisterName() + " - " + session.getUserName());
        ButtonType okBtn = new ButtonType("Cloturer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okBtn, ButtonType.CANCEL);

        TextField countedF = new TextField();
        countedF.setPromptText("Montant compte dans le tiroir");
        TextField notesF = new TextField();
        notesF.setPromptText("Commentaire (optionnel)");
        Label diffLbl = new Label("-");
        diffLbl.setStyle("-fx-font-weight: bold;");
        countedF.textProperty().addListener((o, a, b) -> {
            BigDecimal counted = currencyService.convertToBase(UiUtils.parseDecimal(b, BigDecimal.ZERO), AppSession.getActiveCurrency());
            BigDecimal diff = counted.subtract(summary.expectedCashBase);
            diffLbl.setText(diffLabel(diff));
            diffLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: " + (diff.signum() == 0 ? "#0F766E" : "#E53935") + ";");
        });

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));
        int r = 0;
        grid.addRow(r++, new Label("Ventes de la session :"), new Label(summary.totalCount() + " (CA net "
                + currencyService.formatBase(summary.totalNet()) + ")"));
        for (CashSessionDao.PaymentLine l : summary.lines) {
            grid.addRow(r++, new Label("   " + l.method.getLabel() + " :"), new Label(currencyService.formatBase(l.patientCollectedBase)));
        }
        grid.addRow(r++, new Label("Fond de caisse :"), new Label(currencyService.formatBase(summary.session.getOpeningFloatBase())));
        Label expected = new Label(currencyService.formatBase(summary.expectedCashBase));
        expected.setStyle("-fx-font-weight: bold;");
        grid.addRow(r++, new Label("Especes attendues :"), expected);
        if (summary.mixedAmountBase.signum() > 0) {
            grid.addRow(r++, new Label("Dont paiements mixtes (a ventiler) :"), new Label(currencyService.formatBase(summary.mixedAmountBase)));
        }
        grid.addRow(r++, new Label("Especes comptees (" + AppSession.getActiveCurrency().getSymbol() + ") * :"), countedF);
        grid.addRow(r++, new Label("Ecart :"), diffLbl);
        grid.addRow(r, new Label("Commentaire :"), notesF);
        dialog.getDialogPane().setContent(grid);

        Optional<ButtonType> res = dialog.showAndWait();
        if (res.isEmpty() || res.get() != okBtn) {
            return;
        }
        if (countedF.getText().isBlank()) {
            UiUtils.showError("Cloture", "Saisissez le montant des especes comptees.");
            return;
        }
        try {
            BigDecimal counted = currencyService.convertToBase(UiUtils.parseDecimal(countedF.getText(), BigDecimal.ZERO),
                    AppSession.getActiveCurrency());
            User u = AppSession.getCurrentUser();
            CashSession closed = cashDao.closeSession(session.getId(), counted, notesF.getText().trim(),
                    u != null ? u.getId() : null);
            auditDao.recordAuditLog(u != null ? u.getId() : null, u != null ? u.getUsername() : "system",
                    "CLOSE_CASH", "CASH_SESSION", String.valueOf(closed.getId()),
                    closed.getRegisterName() + " - ecart " + closed.getDifferenceBase());
            if (u != null && session.getUserId() != null && session.getUserId().equals(u.getId())) {
                AppSession.setCurrentCashSession(null, null);
            }
            refresh();
            notifyChanged();
            showSummary(closed.getId(), statusLabel);
        } catch (Exception e) {
            UiUtils.showError("Cloture impossible", e.getMessage());
        }
    }

    private void showSummary(long sessionId, Node owner) {
        try {
            CashSessionDao.SessionSummary s = cashDao.computeSummary(sessionId);
            UiUtils.showReceiptDialog("Recapitulatif de caisse - " + s.session.getRegisterName(), buildSummaryText(s));
        } catch (Exception e) {
            UiUtils.showError("Recapitulatif", e.getMessage());
        }
    }

    private String buildSummaryText(CashSessionDao.SessionSummary s) {
        CashSession cs = s.session;
        StringBuilder sb = new StringBuilder();
        sb.append("==========================================\n");
        sb.append("  ").append(AppSession.getPharmacySettings().getPharmacyName()).append("\n");
        sb.append("  RECAPITULATIF DE CAISSE ").append(cs.isOpen() ? "(provisoire)" : "(Z - cloture)").append("\n");
        sb.append("------------------------------------------\n");
        sb.append("Caisse    : ").append(cs.getRegisterName()).append("\n");
        sb.append("Caissier  : ").append(nz(cs.getUserName())).append("\n");
        sb.append("Ouverture : ").append(fmt(cs.getOpenedAt())).append("\n");
        if (!cs.isOpen()) {
            sb.append("Cloture   : ").append(fmt(cs.getClosedAt())).append(" par ").append(nz(cs.getClosedByName())).append("\n");
        }
        sb.append("------------------------------------------\n");
        sb.append(ReportOutput.padRight("Mode", 18)).append(ReportOutput.padLeft("Nb", 4))
                .append(ReportOutput.padLeft("Encaisse", 20)).append("\n");
        for (CashSessionDao.PaymentLine l : s.lines) {
            sb.append(ReportOutput.padRight(l.method.getLabel(), 18))
                    .append(ReportOutput.padLeft(String.valueOf(l.salesCount), 4))
                    .append(ReportOutput.padLeft(currencyService.formatBase(l.patientCollectedBase), 20)).append("\n");
        }
        sb.append("------------------------------------------\n");
        sb.append("Ventes          : ").append(s.totalCount()).append("\n");
        sb.append("CA net          : ").append(currencyService.formatBase(s.totalNet())).append("\n");
        sb.append("Part assurances : ").append(currencyService.formatBase(s.totalInsurance())).append("\n");
        sb.append("Encaisse total  : ").append(currencyService.formatBase(s.totalCollected())).append("\n");
        if (s.cancelledCount > 0) {
            sb.append("Annulations     : ").append(s.cancelledCount).append(" (")
                    .append(currencyService.formatBase(s.cancelledAmountBase)).append(")\n");
        }
        sb.append("------------------------------------------\n");
        sb.append("Fond de caisse  : ").append(currencyService.formatBase(cs.getOpeningFloatBase())).append("\n");
        sb.append("Especes attend. : ").append(currencyService.formatBase(cs.isOpen() ? s.expectedCashBase : cs.getExpectedCashBase())).append("\n");
        if (!cs.isOpen()) {
            sb.append("Especes comptees: ").append(money(cs.getCountedCashBase())).append("\n");
            sb.append("ECART           : ").append(diffLabel(cs.getDifferenceBase())).append("\n");
            if (cs.getNotes() != null && !cs.getNotes().isBlank()) {
                sb.append("Note            : ").append(cs.getNotes()).append("\n");
            }
        }
        if (s.mixedAmountBase.signum() > 0) {
            sb.append("(Paiements mixtes non inclus dans les especes attendues : ")
                    .append(currencyService.formatBase(s.mixedAmountBase)).append(")\n");
        }
        sb.append("==========================================\n");
        return sb.toString();
    }

    // ------------------------------------------------------------------ utilitaires

    private String fmt(java.time.LocalDateTime dt) {
        return dt != null ? dt.format(DT) : "-";
    }

    private String money(BigDecimal v) {
        return v != null ? currencyService.formatBase(v) : "-";
    }

    private String diffLabel(BigDecimal diff) {
        if (diff == null) {
            return "-";
        }
        if (diff.signum() == 0) {
            return "0 (juste)";
        }
        return (diff.signum() > 0 ? "+" : "-") + currencyService.formatBase(diff.abs())
                + (diff.signum() > 0 ? " (excedent)" : " (manquant)");
    }

    private static String nz(String s) {
        return s != null ? s : "";
    }

    private void notifyChanged() {
        if (onSessionChanged != null) {
            onSessionChanged.run();
        }
    }

    public void refresh() {
        refreshCurrent();
        refreshHistory();
        if (AuthService.canManageSettings(AppSession.getCurrentUser())) {
            refreshPeriod();
        }
    }
}
