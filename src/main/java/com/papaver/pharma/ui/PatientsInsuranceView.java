package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.InsuranceClaimDao;
import com.papaver.pharma.dao.PatientAndInsuranceDao;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import javafx.scene.control.DatePicker;
import javafx.scene.control.ScrollPane;
import javafx.geometry.Pos;
import com.papaver.pharma.model.InsuranceProvider;
import com.papaver.pharma.model.Patient;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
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

public class PatientsInsuranceView {
    private final PatientAndInsuranceDao dao = new PatientAndInsuranceDao();

    private final TextField patientSearch = new TextField();
    private final TableView<Patient> patientTable = new TableView<>();
    private final TableView<InsuranceProvider> insuranceTable = new TableView<>();

    private final InsuranceClaimDao claimDao = new InsuranceClaimDao();
    private final SaleAndAuditDao auditDao = new SaleAndAuditDao();
    private final CurrencyService currencyService = new CurrencyService();
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final TableView<InsuranceClaimDao.Balance> balanceTable = new TableView<>();
    private final ComboBox<InsuranceProvider> billInsCombo = new ComboBox<>();
    private final DatePicker billFrom = new DatePicker(LocalDate.now().minusMonths(1).withDayOfMonth(1));
    private final DatePicker billTo = new DatePicker(LocalDate.now());
    private final TableView<InsuranceClaimDao.ClaimLine> previewTable = new TableView<>();
    private final Label previewTotal = new Label();
    private final TableView<InsuranceClaimDao.Claim> claimTable = new TableView<>();

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));

        Label title = new Label("Patients, Mutuelles & Tiers-Payant");
        title.getStyleClass().add("page-title");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);

        tabs.getTabs().addAll(
                new Tab("Patients Assures", buildPatientsTab()),
                new Tab("Assurances / Mutuelles", buildInsuranceTab()),
                new Tab("Facturation tiers-payant & remboursements", buildBillingTab())
        );

        root.getChildren().addAll(title, tabs);
        refresh();
        return root;
    }

    private VBox buildPatientsTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        patientSearch.setPromptText("Rechercher patient par nom, telephone, numero police...");
        HBox.setHgrow(patientSearch, Priority.ALWAYS);
        patientSearch.textProperty().addListener((o, a, b) -> refreshPatients());

        Button addBtn = new Button("+ Nouveau Patient");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setOnAction(e -> showPatientDialog(null));

        Button editBtn = new Button("Modifier");
        editBtn.getStyleClass().add("btn-secondary");
        editBtn.setOnAction(e -> {
            Patient sel = patientTable.getSelectionModel().getSelectedItem();
            if (sel != null) showPatientDialog(sel);
        });

        HBox bar = new HBox(8, patientSearch, addBtn, editBtn);

        TableColumn<Patient, String> nameCol = new TableColumn<>("Nom complet");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFullName()));
        TableColumn<Patient, String> phoneCol = new TableColumn<>("Telephone");
        phoneCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPhone()));
        TableColumn<Patient, String> insCol = new TableColumn<>("Assurance / Mutuelle");
        insCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getInsuranceProviderName()));
        TableColumn<Patient, String> polCol = new TableColumn<>("N° Police");
        polCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPolicyNumber()));
        TableColumn<Patient, String> covCol = new TableColumn<>("Couverture");
        covCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEffectiveCoveragePercent() + " %"));

        patientTable.getColumns().setAll(nameCol, phoneCol, insCol, polCol, covCol);
        patientTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(patientTable, Priority.ALWAYS);

        box.getChildren().addAll(bar, patientTable);
        return box;
    }

    private VBox buildInsuranceTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        Button addBtn = new Button("+ Nouvelle Assurance");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setOnAction(e -> showInsuranceDialog(null));
        boolean canEdit = AuthService.canManageFinance(AppSession.getCurrentUser());
        addBtn.setDisable(!canEdit);

        Button editBtn = new Button("Modifier");
        editBtn.getStyleClass().add("btn-secondary");
        editBtn.setDisable(!canEdit);
        editBtn.setOnAction(e -> {
            InsuranceProvider sel = insuranceTable.getSelectionModel().getSelectedItem();
            if (sel != null) showInsuranceDialog(sel);
        });

        HBox bar = new HBox(8, addBtn, editBtn);

        TableColumn<InsuranceProvider, String> codeCol = new TableColumn<>("Code");
        codeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCode()));
        TableColumn<InsuranceProvider, String> nameCol = new TableColumn<>("Organisme");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        TableColumn<InsuranceProvider, String> covCol = new TableColumn<>("Couverture Defaut");
        covCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDefaultCoveragePercent() + " %"));
        TableColumn<InsuranceProvider, String> phoneCol = new TableColumn<>("Telephone");
        phoneCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPhone()));

        insuranceTable.getColumns().setAll(codeCol, nameCol, covCol, phoneCol);
        insuranceTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(insuranceTable, Priority.ALWAYS);

        box.getChildren().addAll(bar, insuranceTable);
        return box;
    }

    private void showPatientDialog(Patient existing) {
        try {
            List<InsuranceProvider> providers = dao.findAllInsurances(true);
            Dialog<Patient> dialog = new Dialog<>();
            dialog.setTitle(existing == null ? "Nouveau Patient" : "Modifier Patient");
            ButtonType saveBtn = new ButtonType("Enregistrer", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

            GridPane grid = new GridPane();
            grid.setHgap(10);
            grid.setVgap(8);
            grid.setPadding(new Insets(14));

            TextField nameF = new TextField(existing != null ? existing.getFullName() : "");
            TextField phoneF = new TextField(existing != null ? existing.getPhone() : "");
            ComboBox<InsuranceProvider> insCombo = new ComboBox<>(FXCollections.observableArrayList(providers));
            if (existing != null && existing.getInsuranceProviderId() != null) {
                providers.stream().filter(p -> p.getId() == existing.getInsuranceProviderId()).findFirst().ifPresent(insCombo::setValue);
            }
            TextField polF = new TextField(existing != null ? existing.getPolicyNumber() : "");
            TextField overrideF = new TextField(existing != null && existing.getCoverageOverridePercent() != null
                    ? existing.getCoverageOverridePercent().toPlainString() : "");
            overrideF.setPromptText("Laisser vide pour taux assurance");
            TextField notesF = new TextField(existing != null ? existing.getNotes() : "");

            grid.addRow(0, new Label("Nom complet * :"), nameF);
            grid.addRow(1, new Label("Telephone :"), phoneF);
            grid.addRow(2, new Label("Assurance :"), insCombo);
            grid.addRow(3, new Label("N° Police / Carte :"), polF);
            grid.addRow(4, new Label("Taux specifique (%) :"), overrideF);
            grid.addRow(5, new Label("Notes :"), notesF);
            dialog.getDialogPane().setContent(grid);

            dialog.setResultConverter(bt -> {
                if (bt == saveBtn) {
                    Patient p = existing != null ? existing : new Patient();
                    p.setFullName(nameF.getText().trim());
                    p.setPhone(phoneF.getText().trim());
                    p.setInsuranceProviderId(insCombo.getValue() != null ? insCombo.getValue().getId() : null);
                    p.setPolicyNumber(polF.getText().trim());
                    p.setCoverageOverridePercent(overrideF.getText().isBlank()
                            ? null : UiUtils.parseDecimal(overrideF.getText(), BigDecimal.ZERO));
                    p.setNotes(notesF.getText().trim());
                    return p;
                }
                return null;
            });

            Optional<Patient> res = dialog.showAndWait();
            res.ifPresent(p -> {
                if (p.getFullName().isBlank()) {
                    UiUtils.showError("Champ requis", "Le nom du patient est obligatoire.");
                    return;
                }
                try {
                    dao.savePatient(p);
                    refresh();
                } catch (Exception e) {
                    UiUtils.showError("Erreur patient", e.getMessage());
                }
            });
        } catch (Exception e) {
            UiUtils.showError("Erreur", e.getMessage());
        }
    }

    private void showInsuranceDialog(InsuranceProvider existing) {
        Dialog<InsuranceProvider> dialog = new Dialog<>();
        dialog.setTitle(existing == null ? "Nouvelle Assurance" : "Modifier Assurance");
        ButtonType saveBtn = new ButtonType("Enregistrer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));

        TextField codeF = new TextField(existing != null ? existing.getCode() : "");
        TextField nameF = new TextField(existing != null ? existing.getName() : "");
        TextField covF = new TextField(existing != null ? existing.getDefaultCoveragePercent().toPlainString() : "80");
        TextField phoneF = new TextField(existing != null ? existing.getPhone() : "");
        TextField emailF = new TextField(existing != null ? existing.getEmail() : "");

        grid.addRow(0, new Label("Code * :"), codeF);
        grid.addRow(1, new Label("Nom * :"), nameF);
        grid.addRow(2, new Label("Couverture (%) :"), covF);
        grid.addRow(3, new Label("Telephone :"), phoneF);
        grid.addRow(4, new Label("Email :"), emailF);
        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(bt -> {
            if (bt == saveBtn) {
                InsuranceProvider ip = existing != null ? existing : new InsuranceProvider();
                ip.setCode(codeF.getText().trim());
                ip.setName(nameF.getText().trim());
                ip.setDefaultCoveragePercent(UiUtils.parseDecimal(covF.getText(), new BigDecimal("80")));
                ip.setPhone(phoneF.getText().trim());
                ip.setEmail(emailF.getText().trim());
                ip.setActive(true);
                return ip;
            }
            return null;
        });

        dialog.showAndWait().ifPresent(ip -> {
            if (ip.getCode().isBlank() || ip.getName().isBlank()) {
                UiUtils.showError("Champs requis", "Code et nom obligatoires.");
                return;
            }
            try {
                dao.saveInsurance(ip);
                refresh();
            } catch (Exception e) {
                UiUtils.showError("Erreur assurance", e.getMessage());
            }
        });
    }

    private void refreshPatients() {
        try {
            patientTable.setItems(FXCollections.observableArrayList(dao.findAllPatients(patientSearch.getText())));
        } catch (Exception ignored) {
        }
    }

    // ===================== Facturation tiers-payant =====================

    private ScrollPane buildBillingTab() {
        VBox box = new VBox(12);
        box.setPadding(new Insets(12));
        boolean canBill = AuthService.canManageFinance(AppSession.getCurrentUser());

        // --- Soldes par organisme
        TableColumn<InsuranceClaimDao.Balance, String> bName = new TableColumn<>("Organisme");
        bName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().insuranceName));
        TableColumn<InsuranceClaimDao.Balance, String> bUn = new TableColumn<>("Non facture");
        bUn.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().unbilledBase)
                + " (" + c.getValue().unbilledCount + " ventes)"));
        TableColumn<InsuranceClaimDao.Balance, String> bOut = new TableColumn<>("Facture, en attente de paiement");
        bOut.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().billedOutstandingBase)));
        TableColumn<InsuranceClaimDao.Balance, String> bPaid = new TableColumn<>("Deja rembourse");
        bPaid.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().paidBase)));
        balanceTable.getColumns().setAll(List.of(bName, bUn, bOut, bPaid));
        balanceTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        balanceTable.setPrefHeight(170);
        VBox balanceCard = new VBox(8, sectionTitle("Ce que les assurances vous doivent"), balanceTable);
        balanceCard.getStyleClass().add("card");

        // --- Nouveau bordereau
        billInsCombo.setPromptText("Organisme");
        Button previewBtn = new Button("Previsualiser");
        previewBtn.getStyleClass().add("btn-secondary");
        previewBtn.setOnAction(e -> refreshPreview());
        Button createBtn = new Button("Generer le bordereau");
        createBtn.getStyleClass().add("btn-primary");
        createBtn.setDisable(!canBill);
        createBtn.setOnAction(e -> createClaim());
        HBox billBar = new HBox(8, new Label("Organisme"), billInsCombo, new Label("du"), billFrom, new Label("au"), billTo,
                previewBtn, createBtn);
        billBar.setAlignment(Pos.CENTER_LEFT);

        setupLineColumns(previewTable);
        previewTable.setPrefHeight(180);
        previewTable.setPlaceholder(new Label("Choisissez un organisme et une periode puis Previsualiser."));
        previewTotal.setStyle("-fx-font-weight: bold;");
        VBox newCard = new VBox(8, sectionTitle("Nouveau bordereau de facturation"), billBar, previewTable, previewTotal);
        newCard.getStyleClass().add("card");

        // --- Bordereaux emis
        Button viewBtn = new Button("Voir / imprimer");
        viewBtn.getStyleClass().add("btn-primary");
        viewBtn.setOnAction(e -> showClaim(viewBtn));
        Button exportBtn = new Button("Exporter le bordereau (Excel)");
        exportBtn.getStyleClass().add("btn-secondary");
        exportBtn.setOnAction(e -> exportClaim(exportBtn));
        Button payBtn = new Button("Enregistrer un remboursement");
        payBtn.getStyleClass().add("btn-warning");
        payBtn.setDisable(!canBill);
        payBtn.setOnAction(e -> recordPayment());
        Button cancelBtn = new Button("Annuler le bordereau");
        cancelBtn.getStyleClass().add("btn-danger");
        cancelBtn.setDisable(!canBill);
        cancelBtn.setOnAction(e -> cancelClaim());

        TableColumn<InsuranceClaimDao.Claim, String> cNum = new TableColumn<>("N° bordereau");
        cNum.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().claimNumber));
        TableColumn<InsuranceClaimDao.Claim, String> cIns = new TableColumn<>("Organisme");
        cIns.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().insuranceName));
        TableColumn<InsuranceClaimDao.Claim, String> cPer = new TableColumn<>("Periode");
        cPer.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().periodStart.format(D) + " - " + c.getValue().periodEnd.format(D)));
        TableColumn<InsuranceClaimDao.Claim, String> cCnt = new TableColumn<>("Ventes");
        cCnt.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().salesCount)));
        TableColumn<InsuranceClaimDao.Claim, String> cAmt = new TableColumn<>("Montant facture");
        cAmt.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().totalClaimedBase)));
        TableColumn<InsuranceClaimDao.Claim, String> cPaid = new TableColumn<>("Rembourse");
        cPaid.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().totalPaidBase)));
        TableColumn<InsuranceClaimDao.Claim, String> cRem = new TableColumn<>("Reste du");
        cRem.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().remainingBase())));
        TableColumn<InsuranceClaimDao.Claim, String> cSt = new TableColumn<>("Statut");
        cSt.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().statusLabel()));
        TableColumn<InsuranceClaimDao.Claim, String> cDate = new TableColumn<>("Emis le");
        cDate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().createdAt != null ? c.getValue().createdAt.format(DT) : ""));
        claimTable.getColumns().setAll(List.of(cNum, cIns, cPer, cCnt, cAmt, cPaid, cRem, cSt, cDate));
        claimTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        claimTable.setPrefHeight(240);
        VBox claimCard = new VBox(8, sectionTitle("Bordereaux emis"),
                new HBox(8, viewBtn, exportBtn, payBtn, cancelBtn), claimTable);
        claimCard.getStyleClass().add("card");

        box.getChildren().addAll(balanceCard, newCard, claimCard);
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        return scroll;
    }

    private Label sectionTitle(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-font-weight: bold; -fx-font-size: 14px;");
        return l;
    }

    private void setupLineColumns(TableView<InsuranceClaimDao.ClaimLine> table) {
        TableColumn<InsuranceClaimDao.ClaimLine, String> t = new TableColumn<>("Ticket");
        t.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().receiptNumber));
        TableColumn<InsuranceClaimDao.ClaimLine, String> d = new TableColumn<>("Date");
        d.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().soldAt != null ? c.getValue().soldAt.format(DT) : ""));
        TableColumn<InsuranceClaimDao.ClaimLine, String> p = new TableColumn<>("Assure");
        p.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().patientName != null ? c.getValue().patientName : "-"));
        TableColumn<InsuranceClaimDao.ClaimLine, String> pol = new TableColumn<>("N° police");
        pol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().policyNumber));
        TableColumn<InsuranceClaimDao.ClaimLine, String> n = new TableColumn<>("Montant total");
        n.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().netBase)));
        TableColumn<InsuranceClaimDao.ClaimLine, String> i = new TableColumn<>("Part assurance");
        i.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().insuranceBase)));
        TableColumn<InsuranceClaimDao.ClaimLine, String> pp = new TableColumn<>("Part patient");
        pp.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().patientShareBase)));
        table.getColumns().setAll(List.of(t, d, p, pol, n, i, pp));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void refreshPreview() {
        InsuranceProvider ip = billInsCombo.getValue();
        if (ip == null || billFrom.getValue() == null || billTo.getValue() == null) {
            UiUtils.showInfo("Facturation", "Choisissez un organisme et une periode.");
            return;
        }
        try {
            List<InsuranceClaimDao.ClaimLine> lines = claimDao.findUnbilledSales(ip.getId(), billFrom.getValue(), billTo.getValue());
            previewTable.setItems(FXCollections.observableArrayList(lines));
            BigDecimal total = lines.stream().map(l -> l.insuranceBase).reduce(BigDecimal.ZERO, BigDecimal::add);
            previewTotal.setText(lines.size() + " vente(s) non facturee(s) - total a facturer : " + currencyService.formatBase(total));
        } catch (Exception e) {
            UiUtils.showError("Facturation", e.getMessage());
        }
    }

    private void createClaim() {
        InsuranceProvider ip = billInsCombo.getValue();
        if (ip == null || billFrom.getValue() == null || billTo.getValue() == null) {
            UiUtils.showInfo("Facturation", "Choisissez un organisme et une periode.");
            return;
        }
        if (!UiUtils.confirm("Generer le bordereau", "Regrouper toutes les ventes non facturees de " + ip.getName()
                + " du " + billFrom.getValue().format(D) + " au " + billTo.getValue().format(D) + " dans un bordereau ?")) {
            return;
        }
        try {
            var user = AppSession.getCurrentUser();
            InsuranceClaimDao.Claim claim = claimDao.createClaim(ip.getId(), billFrom.getValue(), billTo.getValue(), null,
                    user != null ? user.getId() : null);
            auditDao.recordAuditLog(user != null ? user.getId() : null, user != null ? user.getUsername() : "system",
                    "CREATE_CLAIM", "INSURANCE_CLAIM", claim.claimNumber,
                    ip.getName() + " - " + claim.salesCount + " ventes - " + claim.totalClaimedBase);
            refreshBilling();
            refreshPreview();
            claimTable.getSelectionModel().select(0);
            UiUtils.showReceiptDialog("Bordereau " + claim.claimNumber, buildClaimText(claim));
        } catch (Exception e) {
            UiUtils.showError("Facturation", e.getMessage());
        }
    }

    private InsuranceClaimDao.Claim selectedClaim() {
        InsuranceClaimDao.Claim c = claimTable.getSelectionModel().getSelectedItem();
        if (c == null) {
            UiUtils.showInfo("Bordereaux", "Selectionnez un bordereau dans la liste.");
        }
        return c;
    }

    private void showClaim(Button owner) {
        InsuranceClaimDao.Claim c = selectedClaim();
        if (c == null) {
            return;
        }
        try {
            UiUtils.showReceiptDialog("Bordereau " + c.claimNumber, buildClaimText(c));
        } catch (Exception e) {
            UiUtils.showError("Bordereau", e.getMessage());
        }
    }

    private String buildClaimText(InsuranceClaimDao.Claim c) throws Exception {
        var settings = AppSession.getPharmacySettings();
        StringBuilder sb = new StringBuilder();
        sb.append(settings.getPharmacyName()).append("\n");
        if (settings.getAddress() != null) sb.append(settings.getAddress()).append("\n");
        if (settings.getPhone() != null) sb.append("Tel : ").append(settings.getPhone()).append("\n");
        if (settings.getTaxId() != null && !settings.getTaxId().isBlank()) sb.append("NIF/RCCM : ").append(settings.getTaxId()).append("\n");
        sb.append("\nBORDEREAU DE FACTURATION TIERS-PAYANT\n");
        sb.append("N° ").append(c.claimNumber).append("\n");
        sb.append("Organisme : ").append(c.insuranceName).append("\n");
        sb.append("Periode   : du ").append(c.periodStart.format(D)).append(" au ").append(c.periodEnd.format(D)).append("\n");
        sb.append("Emis le   : ").append(c.createdAt != null ? c.createdAt.format(DT) : "").append("\n\n");
        sb.append(ReportOutput.padRight("Date", 11)).append(ReportOutput.padRight("Ticket", 26))
                .append(ReportOutput.padRight("Assure", 22)).append(ReportOutput.padRight("Police", 14))
                .append(ReportOutput.padLeft("Total", 14)).append(ReportOutput.padLeft("Part assur.", 14)).append("\n");
        sb.append("-".repeat(101)).append("\n");
        for (InsuranceClaimDao.ClaimLine l : claimDao.findClaimLines(c.id)) {
            sb.append(ReportOutput.padRight(l.soldAt != null ? l.soldAt.format(D) : "", 11))
                    .append(ReportOutput.padRight(l.receiptNumber, 26))
                    .append(ReportOutput.padRight(l.patientName != null ? l.patientName : "-", 22))
                    .append(ReportOutput.padRight(l.policyNumber, 14))
                    .append(ReportOutput.padLeft(currencyService.formatBase(l.netBase), 14))
                    .append(ReportOutput.padLeft(currencyService.formatBase(l.insuranceBase), 14)).append("\n");
        }
        sb.append("-".repeat(101)).append("\n");
        sb.append("Nombre de ventes : ").append(c.salesCount).append("\n");
        sb.append("MONTANT A REMBOURSER : ").append(currencyService.formatBase(c.totalClaimedBase)).append("\n");
        if (c.totalPaidBase.signum() > 0) {
            sb.append("Deja rembourse       : ").append(currencyService.formatBase(c.totalPaidBase)).append("\n");
            sb.append("Reste du             : ").append(currencyService.formatBase(c.remainingBase())).append("\n");
            for (InsuranceClaimDao.Payment p : claimDao.findPayments(c.id)) {
                sb.append("   - ").append(p.paidOn.format(D)).append(" : ").append(currencyService.formatBase(p.amountBase))
                        .append(p.reference != null && !p.reference.isBlank() ? " (ref " + p.reference + ")" : "").append("\n");
            }
        }
        sb.append("\n\nCachet et signature de la pharmacie :\n");
        return sb.toString();
    }

    private void exportClaim(Button owner) {
        InsuranceClaimDao.Claim c = selectedClaim();
        if (c == null) {
            return;
        }
        try {
            List<List<String>> rows = new ArrayList<>();
            for (InsuranceClaimDao.ClaimLine l : claimDao.findClaimLines(c.id)) {
                rows.add(List.of(c.claimNumber, l.soldAt != null ? l.soldAt.format(DT) : "", l.receiptNumber,
                        l.patientName != null ? l.patientName : "", l.policyNumber != null ? l.policyNumber : "",
                        ReportOutput.num(l.netBase), ReportOutput.num(l.insuranceBase), ReportOutput.num(l.patientShareBase)));
            }
            ReportOutput.exportCsv(owner.getScene().getWindow(), c.claimNumber,
                    List.of("Bordereau", "Date", "Ticket", "Assure", "N° police", "Montant total", "Part assurance", "Part patient"),
                    rows);
        } catch (Exception e) {
            UiUtils.showError("Export", e.getMessage());
        }
    }

    private void recordPayment() {
        InsuranceClaimDao.Claim c = selectedClaim();
        if (c == null) {
            return;
        }
        if (c.remainingBase().signum() <= 0) {
            UiUtils.showInfo("Remboursement", "Ce bordereau est deja entierement rembourse.");
            return;
        }
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Remboursement recu");
        dialog.setHeaderText(c.claimNumber + " - " + c.insuranceName + "\nReste du : " + currencyService.formatBase(c.remainingBase()));
        ButtonType okBtn = new ButtonType("Enregistrer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okBtn, ButtonType.CANCEL);
        TextField amountF = new TextField(currencyService.convertFromBase(c.remainingBase(), AppSession.getActiveCurrency()).toPlainString());
        DatePicker dateP = new DatePicker(LocalDate.now());
        TextField refF = new TextField();
        refF.setPromptText("N° virement / cheque");
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));
        grid.addRow(0, new Label("Montant recu (" + AppSession.getActiveCurrency().getSymbol() + ") :"), amountF);
        grid.addRow(1, new Label("Date :"), dateP);
        grid.addRow(2, new Label("Reference :"), refF);
        dialog.getDialogPane().setContent(grid);
        Optional<ButtonType> res = dialog.showAndWait();
        if (res.isEmpty() || res.get() != okBtn) {
            return;
        }
        try {
            BigDecimal amountBase = currencyService.convertToBase(UiUtils.parseDecimal(amountF.getText(), BigDecimal.ZERO),
                    AppSession.getActiveCurrency());
            if (amountBase.compareTo(c.remainingBase()) > 0) {
                amountBase = c.remainingBase();
            }
            var user = AppSession.getCurrentUser();
            InsuranceClaimDao.Claim updated = claimDao.recordPayment(c.id, amountBase, dateP.getValue(), refF.getText().trim(),
                    user != null ? user.getId() : null);
            auditDao.recordAuditLog(user != null ? user.getId() : null, user != null ? user.getUsername() : "system",
                    "CLAIM_PAYMENT", "INSURANCE_CLAIM", c.claimNumber, "Remboursement " + amountBase);
            refreshBilling();
            UiUtils.showInfo("Remboursement enregistre", "Statut du bordereau : " + updated.statusLabel()
                    + "\nReste du : " + currencyService.formatBase(updated.remainingBase()));
        } catch (Exception e) {
            UiUtils.showError("Remboursement", e.getMessage());
        }
    }

    private void cancelClaim() {
        InsuranceClaimDao.Claim c = selectedClaim();
        if (c == null) {
            return;
        }
        if (!UiUtils.confirm("Annuler le bordereau", "Annuler " + c.claimNumber + " ? Les " + c.salesCount
                + " ventes redeviendront a facturer.")) {
            return;
        }
        try {
            claimDao.cancelClaim(c.id);
            var user = AppSession.getCurrentUser();
            auditDao.recordAuditLog(user != null ? user.getId() : null, user != null ? user.getUsername() : "system",
                    "CANCEL_CLAIM", "INSURANCE_CLAIM", c.claimNumber, "Bordereau annule");
            refreshBilling();
        } catch (Exception e) {
            UiUtils.showError("Annulation", e.getMessage());
        }
    }

    private void refreshBilling() {
        try {
            balanceTable.setItems(FXCollections.observableArrayList(claimDao.findBalances()));
            claimTable.setItems(FXCollections.observableArrayList(claimDao.findClaims(null)));
        } catch (Exception ignored) {
        }
    }

    public void refresh() {
        refreshPatients();
        try {
            insuranceTable.setItems(FXCollections.observableArrayList(dao.findAllInsurances(false)));
            InsuranceProvider keep = billInsCombo.getValue();
            billInsCombo.setItems(FXCollections.observableArrayList(dao.findAllInsurances(true)));
            if (keep != null) {
                billInsCombo.getItems().stream().filter(i -> i.getId() == keep.getId()).findFirst().ifPresent(billInsCombo::setValue);
            }
        } catch (Exception ignored) {
        }
        refreshBilling();
    }
}
