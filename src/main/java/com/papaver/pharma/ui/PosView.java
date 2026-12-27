package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.dao.PatientAndInsuranceDao;
import com.papaver.pharma.model.InsuranceProvider;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.Patient;
import com.papaver.pharma.model.PaymentMethod;
import com.papaver.pharma.service.CurrencyService;
import com.papaver.pharma.service.PosService;
import com.papaver.pharma.service.PricingCalculator;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.Region;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public class PosView {
    private final PosService posService = new PosService();
    private final MedicationAndBatchDao medDao = new MedicationAndBatchDao();
    private final PatientAndInsuranceDao patientDao = new PatientAndInsuranceDao();
    private final CurrencyService currencyService = new CurrencyService();

    private final TextField searchField = new TextField();
    private final TableView<Medication> catalogTable = new TableView<>();
    private final Label equivalentsLabel = new Label("Selectionnez un medicament pour voir les equivalents meme DCI.");
    private final HBox equivalentsButtons = new HBox(6);

    private final ObservableList<PosService.CartLine> cartLines = FXCollections.observableArrayList();
    private final TableView<PosService.CartLine> cartTable = new TableView<>(cartLines);

    private final ComboBox<Patient> patientCombo = new ComboBox<>();
    private final ComboBox<InsuranceProvider> insuranceCombo = new ComboBox<>();
    private final TextField coverageField = new TextField("0");
    private final TextField discountField = new TextField("0");
    private final ComboBox<PaymentMethod> paymentMethodCombo = new ComboBox<>(
            FXCollections.observableArrayList(PaymentMethod.values()));
    private final ComboBox<String> mobileOperatorCombo = new ComboBox<>(
            FXCollections.observableArrayList("Wave", "Orange Money", "MTN MoMo", "Moov Money", "M-Pesa", "Autre"));
    private final TextField paymentRefField = new TextField();
    private final TextField amountPaidField = new TextField("0");

    private final Label subtotalLbl = new Label("0");
    private final Label insuranceLbl = new Label("0");
    private final Label patientDueLbl = new Label("0");
    private final Label changeLbl = new Label("0");

    private final Runnable onSaleCompletedCallback;
    private final Label cashStatusLabel = new Label();
    private final Button openCashBtn = new Button("Ouvrir la caisse");
    private final VBox productCard = new VBox();

    public PosView(Runnable onSaleCompletedCallback) {
        this.onSaleCompletedCallback = onSaleCompletedCallback;
    }

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(16));

        Label title = new Label("Point de Vente (Comptoir POS)");
        title.getStyleClass().add("page-title");

        SplitPane split = new SplitPane();
        split.setDividerPositions(0.59);
        VBox.setVgrow(split, Priority.ALWAYS);

        VBox leftPane = buildCatalogPane();
        VBox rightPane = buildCartAndPaymentPane();
        split.getItems().addAll(leftPane, rightPane);

        openCashBtn.getStyleClass().add("btn-warning");
        openCashBtn.setOnAction(e -> {
            if (CashRegisterView.promptOpenSession(openCashBtn)) {
                refreshCashStatus();
            }
        });
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(10, title, spacer, cashStatusLabel, openCashBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        root.getChildren().addAll(header, split);
        refresh();
        return root;
    }

    private VBox buildCatalogPane() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(10));
        box.getStyleClass().add("card");

        HBox searchBar = new HBox(8);
        searchField.setPromptText("Scanner ou rechercher : nom, DCI, zone (Paludisme), emplacement (A-03)...");
        HBox.setHgrow(searchField, Priority.ALWAYS);
        searchField.textProperty().addListener((obs, o, n) -> refreshCatalog(n));
        searchField.setOnAction(e -> handleBarcodeOrQuickAdd());

        Button clearBtn = new Button("Effacer");
        clearBtn.getStyleClass().add("btn-secondary");
        clearBtn.setOnAction(e -> searchField.clear());
        searchBar.getChildren().addAll(searchField, clearBtn);

        setupCatalogTable();
        VBox.setVgrow(catalogTable, Priority.ALWAYS);

        VBox eqBox = new VBox(6);
        eqBox.getStyleClass().add("product-card");
        equivalentsLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #5C6F80;");
        eqBox.getChildren().addAll(productCard, equivalentsLabel, equivalentsButtons);

        box.getChildren().addAll(searchBar, catalogTable, eqBox);
        return box;
    }

    private void setupCatalogTable() {
        TableColumn<Medication, Medication> nameCol = ProductImages.productColumn("Medicament");
        nameCol.setPrefWidth(250);
        nameCol.setMinWidth(220);

        TableColumn<Medication, String> dciCol = new TableColumn<>("DCI / Dosage");
        dciCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getDci() + (c.getValue().getDosage() != null ? " " + c.getValue().getDosage() : "")));
        dciCol.setPrefWidth(180);
        dciCol.setMinWidth(50);

        TableColumn<Medication, String> stockCol = new TableColumn<>("Stock");
        stockCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStockLabel()));
        stockCol.setPrefWidth(100);
        stockCol.setMinWidth(60);

        TableColumn<Medication, String> priceCol = new TableColumn<>("Prix");
        priceCol.setCellValueFactory(c -> new SimpleStringProperty(
                currencyService.formatBase(c.getValue().getSellingPriceBase())
                        + (c.getValue().isSellableByUnit()
                        ? " | " + currencyService.formatBase(c.getValue().effectiveUnitPriceBase()) + "/u" : "")));
        priceCol.setPrefWidth(150);
        priceCol.setMinWidth(85);

        TableColumn<Medication, Void> actionCol = new TableColumn<>("Action");
        actionCol.setPrefWidth(150);
        actionCol.setMinWidth(140);
        actionCol.setCellFactory(col -> new TableCell<>() {
            private final Button addBtn = new Button("+ Boite");
            private final Button unitBtn = new Button("+ Unite");
            private final HBox group = new HBox(4, addBtn, unitBtn);
            {
                addBtn.getStyleClass().add("btn-primary");
                addBtn.setStyle("-fx-padding: 4 10 4 10; -fx-font-size: 11px;");
                addBtn.setOnAction(e -> addToCart(getTableView().getItems().get(getIndex()), false));
                unitBtn.getStyleClass().add("btn-secondary");
                unitBtn.setStyle("-fx-padding: 4 8 4 8; -fx-font-size: 11px;");
                unitBtn.setOnAction(e -> addToCart(getTableView().getItems().get(getIndex()), true));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                } else {
                    Medication med = getTableView().getItems().get(getIndex());
                    addBtn.setText(med.isSellableByUnit() ? "+ Boite" : "+ Ajouter");
                    addBtn.setDisable(med.getAvailableBoxes() <= 0 && !(med.getUnitsPerBox() <= 1 && med.getAvailableStock() > 0));
                    unitBtn.setVisible(med.isSellableByUnit());
                    unitBtn.setManaged(med.isSellableByUnit());
                    unitBtn.setDisable(med.getAvailableStock() <= 0);
                    setGraphic(group);
                }
            }
        });

        catalogTable.getColumns().setAll(nameCol, dciCol, stockCol, priceCol, actionCol);
        catalogTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        catalogTable.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> showDciEquivalents(sel));
    }

    private VBox buildCartAndPaymentPane() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(10));
        box.getStyleClass().add("card");

        Label cartTitle = new Label("Panier & Encaissement");
        cartTitle.setStyle("-fx-font-weight: bold; -fx-font-size: 15px;");

        setupCartTable();
        cartTable.setPrefHeight(150);
        cartTable.setMinHeight(110);
        VBox.setVgrow(cartTable, Priority.ALWAYS);

        GridPane form = new GridPane();
        form.setHgap(8);
        form.setVgap(8);

        patientCombo.setMaxWidth(Double.MAX_VALUE);
        patientCombo.setPromptText("Client comptoir (anonyme)");
        patientCombo.setOnAction(e -> onPatientSelected());

        insuranceCombo.setMaxWidth(Double.MAX_VALUE);
        insuranceCombo.setPromptText("Aucune assurance");
        insuranceCombo.setOnAction(e -> onInsuranceSelected());

        Button clearInsBtn = new Button("Sans");
        clearInsBtn.getStyleClass().add("btn-secondary");
        clearInsBtn.setMinWidth(Region.USE_PREF_SIZE);
        clearInsBtn.setOnAction(e -> {
            patientCombo.getSelectionModel().clearSelection();
            insuranceCombo.getSelectionModel().clearSelection();
            coverageField.setText("0");
            recalculateTotals();
        });

        HBox insBox = new HBox(6, insuranceCombo, clearInsBtn);
        HBox.setHgrow(insuranceCombo, Priority.ALWAYS);

        coverageField.textProperty().addListener((o, a, b) -> recalculateTotals());
        discountField.textProperty().addListener((o, a, b) -> recalculateTotals());
        amountPaidField.textProperty().addListener((o, a, b) -> recalculateTotals());

        paymentMethodCombo.getSelectionModel().select(PaymentMethod.ESPECES);
        paymentMethodCombo.setMaxWidth(Double.MAX_VALUE);
        paymentMethodCombo.setOnAction(e -> {
            boolean isMoMo = paymentMethodCombo.getValue() == PaymentMethod.MOBILE_MONEY;
            mobileOperatorCombo.setDisable(!isMoMo);
            if (paymentMethodCombo.getValue() == PaymentMethod.TIERS_PAYANT) {
                amountPaidField.setText("0");
            }
            recalculateTotals();
        });
        mobileOperatorCombo.getSelectionModel().selectFirst();
        mobileOperatorCombo.setDisable(true);
        mobileOperatorCombo.setMaxWidth(Double.MAX_VALUE);
        paymentRefField.setPromptText("Ref transaction (optionnel)");

        Button exactBtn = new Button("Exact");
        exactBtn.getStyleClass().add("btn-secondary");
        exactBtn.setOnAction(e -> {
            PricingCalculator.Breakdown b = computeCurrentBreakdown();
            BigDecimal displayDue = currencyService.convertFromBase(b.patientDueBase(), AppSession.getActiveCurrency());
            amountPaidField.setText(displayDue.toPlainString());
        });
        HBox paidBox = new HBox(6, amountPaidField, exactBtn);
        HBox.setHgrow(amountPaidField, Priority.ALWAYS);

        ColumnConstraints labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints fieldColumn = new ColumnConstraints();
        fieldColumn.setHgrow(Priority.ALWAYS);
        fieldColumn.setMinWidth(0);
        form.getColumnConstraints().addAll(labelColumn, fieldColumn);
        form.addRow(0, new Label("Patient :"), patientCombo);
        form.addRow(1, new Label("Assurance :"), insBox);
        form.addRow(2, new Label("Couverture (%) :"), coverageField);
        form.addRow(3, new Label("Remise (" + AppSession.getActiveCurrency().getSymbol() + ") :"), discountField);
        form.addRow(4, new Label("Paiement :"), paymentMethodCombo);
        form.addRow(5, new Label("Operateur MoMo :"), mobileOperatorCombo);
        form.addRow(6, new Label("Reference :"), paymentRefField);
        form.addRow(7, new Label("Montant recu :"), paidBox);

        VBox totalsBox = new VBox(4);
        totalsBox.setStyle("-fx-background-color: #F5F8F7; -fx-padding: 10; -fx-background-radius: 6;");
        patientDueLbl.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #0B6E4F;");
        totalsBox.getChildren().addAll(
                rowSummary("Sous-total :", subtotalLbl),
                rowSummary("Part Assurance :", insuranceLbl),
                rowSummary("NET A PAYER PATIENT :", patientDueLbl),
                rowSummary("Monnaie a rendre :", changeLbl)
        );

        HBox actions = new HBox(10);
        actions.setAlignment(Pos.CENTER_RIGHT);
        Button clearCartBtn = new Button("Vider panier");
        clearCartBtn.getStyleClass().add("btn-secondary");
        clearCartBtn.setOnAction(e -> {
            cartLines.clear();
            recalculateTotals();
        });

        Button validateBtn = new Button("Valider & Ticket");
        validateBtn.getStyleClass().add("btn-primary");
        validateBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(validateBtn, Priority.ALWAYS);
        validateBtn.setOnAction(e -> validateSale());

        actions.getChildren().addAll(clearCartBtn, validateBtn);

        // Sur un petit ecran, le detail defile ; les boutons d'encaissement restent toujours visibles.
        VBox details = new VBox(10, cartTable, new Separator(), form);
        ScrollPane scroll = new ScrollPane(details);
        scroll.getStyleClass().add("plain-scroll");
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        box.getChildren().addAll(cartTitle, scroll, totalsBox, actions);
        return box;
    }

    private HBox rowSummary(String label, Label valueLabel) {
        HBox row = new HBox();
        Label l = new Label(label);
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        row.getChildren().addAll(l, spacer, valueLabel);
        return row;
    }

    private void setupCartTable() {
        TableColumn<PosService.CartLine, String> nameCol = new TableColumn<>("Article");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMedication().getCommercialName()
                + (c.getValue().isUnitSale() ? " (a l'unite)" : "")));

        TableColumn<PosService.CartLine, String> qtyCol = new TableColumn<>("Qte");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getQuantity()
                + (c.getValue().isUnitSale() ? " u" : (c.getValue().getMedication().isSellableByUnit() ? " bte" : ""))));
        qtyCol.setPrefWidth(65);

        TableColumn<PosService.CartLine, String> totalCol = new TableColumn<>("Total");
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(
                currencyService.formatBase(c.getValue().getLineTotalBase())));
        totalCol.setPrefWidth(100);

        TableColumn<PosService.CartLine, Void> ctrlCol = new TableColumn<>("Modif");
        ctrlCol.setPrefWidth(115);
        ctrlCol.setCellFactory(col -> new TableCell<>() {
            private final Button minus = new Button("-");
            private final Button plus = new Button("+");
            private final Button del = new Button("x");
            private final HBox group = new HBox(4, minus, plus, del);
            {
                minus.setOnAction(e -> {
                    PosService.CartLine line = getTableView().getItems().get(getIndex());
                    if (line.getQuantity() > 1) {
                        line.setQuantity(line.getQuantity() - 1);
                        cartTable.refresh();
                    } else {
                        cartLines.remove(line);
                    }
                    recalculateTotals();
                });
                plus.setOnAction(e -> {
                    PosService.CartLine line = getTableView().getItems().get(getIndex());
                    if (canAddOne(line.getMedication(), line.isUnitSale())) {
                        line.setQuantity(line.getQuantity() + 1);
                        cartTable.refresh();
                        recalculateTotals();
                    } else {
                        UiUtils.showError("Stock limite", "Stock disponible maximum atteint pour "
                                + line.getMedication().getCommercialName());
                    }
                });
                del.setOnAction(e -> {
                    cartLines.remove(getTableView().getItems().get(getIndex()));
                    recalculateTotals();
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : group);
            }
        });

        cartTable.getColumns().setAll(nameCol, qtyCol, totalCol, ctrlCol);
        cartTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private void handleBarcodeOrQuickAdd() {
        String raw = searchField.getText();
        if (raw == null || raw.isBlank()) {
            return;
        }
        try {
            Optional<Medication> byCode = medDao.findByBarcode(raw);
            if (byCode.isPresent() && byCode.get().getAvailableStock() > 0) {
                addToCart(byCode.get(), false);
                searchField.clear();
                return;
            }
        } catch (Exception ignored) {
        }
        if (catalogTable.getItems().size() == 1 && catalogTable.getItems().get(0).getAvailableStock() > 0) {
            addToCart(catalogTable.getItems().get(0), false);
            searchField.clear();
        }
    }

    /**
     * Verifie qu'on peut ajouter une boite (boites entieres disponibles) ou une unite (unites disponibles)
     * en tenant compte de ce qui est deja dans le panier pour ce medicament.
     */
    private boolean canAddOne(Medication med, boolean unitSale) {
        int upb = Math.max(1, med.getUnitsPerBox());
        int boxesInCart = 0;
        int unitsInCart = 0;
        for (PosService.CartLine l : cartLines) {
            if (l.getMedication().getId() == med.getId()) {
                if (l.isUnitSale()) {
                    unitsInCart += l.getQuantity();
                } else {
                    boxesInCart += l.getQuantity();
                }
            }
        }
        int usedUnits = boxesInCart * upb + unitsInCart;
        if (unitSale && upb > 1) {
            return usedUnits + 1 <= med.getAvailableStock();
        }
        int boxesAvailable = upb > 1 ? med.getAvailableBoxes() : med.getAvailableStock();
        return boxesInCart + 1 <= boxesAvailable && usedUnits + upb <= med.getAvailableStock();
    }

    private void addToCart(Medication med, boolean unitSale) {
        boolean byUnit = unitSale && med.isSellableByUnit();
        if (!canAddOne(med, byUnit)) {
            UiUtils.showError("Stock limite", "Stock disponible maximum atteint pour " + med.getCommercialName()
                    + (byUnit ? "" : (med.isSellableByUnit() ? " (boites entieres)" : "")));
            return;
        }
        for (PosService.CartLine line : cartLines) {
            if (line.getMedication().getId() == med.getId() && line.isUnitSale() == byUnit) {
                line.setQuantity(line.getQuantity() + 1);
                cartTable.refresh();
                recalculateTotals();
                return;
            }
        }
        cartLines.add(new PosService.CartLine(med, 1, byUnit));
        recalculateTotals();
    }

    private void showDciEquivalents(Medication selected) {
        equivalentsButtons.getChildren().clear();
        productCard.getChildren().setAll(selected == null ? List.of() : List.of(ProductImages.card(selected, currencyService)));
        if (selected == null) {
            equivalentsLabel.setText("Selectionnez un medicament pour voir les equivalents meme DCI.");
            return;
        }
        try {
            List<Medication> eqs = medDao.findEquivalentsByDci(selected.getDci(), selected.getId());
            if (eqs.isEmpty()) {
                equivalentsLabel.setText("DCI : " + selected.getDci() + " (aucun autre equivalent en stock)");
            } else {
                equivalentsLabel.setText("Equivalents meme DCI (" + selected.getDci() + ") :");
                for (Medication eq : eqs) {
                    Button b = new Button(eq.getCommercialName() + " (" + currencyService.formatBase(eq.getSellingPriceBase()) + ")");
                    b.getStyleClass().add("btn-secondary");
                    b.setStyle("-fx-font-size: 11px; -fx-padding: 4 8 4 8;");
                    b.setOnAction(e -> addToCart(eq, false));
                    equivalentsButtons.getChildren().add(b);
                }
            }
        } catch (Exception e) {
            equivalentsLabel.setText("DCI : " + selected.getDci() + " (mode hors-ligne)");
        }
    }

    private void onPatientSelected() {
        Patient p = patientCombo.getValue();
        if (p == null) {
            return;
        }
        if (p.getInsuranceProviderId() != null) {
            for (InsuranceProvider ip : insuranceCombo.getItems()) {
                if (ip.getId() == p.getInsuranceProviderId()) {
                    insuranceCombo.setValue(ip);
                    break;
                }
            }
        }
        coverageField.setText(p.getEffectiveCoveragePercent().toPlainString());
        recalculateTotals();
    }

    private void onInsuranceSelected() {
        InsuranceProvider ip = insuranceCombo.getValue();
        if (ip != null && (patientCombo.getValue() == null || patientCombo.getValue().getCoverageOverridePercent() == null)) {
            coverageField.setText(ip.getDefaultCoveragePercent().toPlainString());
            recalculateTotals();
        }
    }

    private PricingCalculator.Breakdown computeCurrentBreakdown() {
        BigDecimal subtotal = cartLines.stream()
                .map(PosService.CartLine::getLineTotalBase)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discountBase = currencyService.convertToBase(
                UiUtils.parseDecimal(discountField.getText(), BigDecimal.ZERO), AppSession.getActiveCurrency());
        BigDecimal coverage = UiUtils.parseDecimal(coverageField.getText(), BigDecimal.ZERO);
        BigDecimal paidBase = currencyService.convertToBase(
                UiUtils.parseDecimal(amountPaidField.getText(), BigDecimal.ZERO), AppSession.getActiveCurrency());
        return PricingCalculator.compute(subtotal, discountBase, coverage, paidBase);
    }

    private void recalculateTotals() {
        PricingCalculator.Breakdown b = computeCurrentBreakdown();
        subtotalLbl.setText(currencyService.formatBase(b.subtotalBase()));
        BigDecimal covered = b.insuranceCoveredBase();
        insuranceLbl.setText((covered != null && covered.signum() > 0 ? "-" : "")
                + currencyService.formatBase(covered));
        patientDueLbl.setText(currencyService.formatBase(b.patientDueBase()));
        changeLbl.setText(currencyService.formatBase(b.changeDueBase()));
    }

    private void validateSale() {
        if (cartLines.isEmpty()) {
            UiUtils.showError("Panier vide", "Ajoutez au moins un medicament avant d'encaisser.");
            return;
        }
        try {
            BigDecimal discountBase = currencyService.convertToBase(
                    UiUtils.parseDecimal(discountField.getText(), BigDecimal.ZERO), AppSession.getActiveCurrency());
            BigDecimal coverage = UiUtils.parseDecimal(coverageField.getText(), BigDecimal.ZERO);
            BigDecimal paidBase = currencyService.convertToBase(
                    UiUtils.parseDecimal(amountPaidField.getText(), BigDecimal.ZERO), AppSession.getActiveCurrency());

            InsuranceProvider selectedIns = insuranceCombo.getValue();
            PosService.CheckoutRequest req = new PosService.CheckoutRequest(
                    List.copyOf(cartLines),
                    patientCombo.getValue(),
                    selectedIns != null ? selectedIns.getId() : null,
                    coverage,
                    discountBase,
                    paidBase,
                    paymentMethodCombo.getValue(),
                    paymentMethodCombo.getValue() == PaymentMethod.MOBILE_MONEY ? mobileOperatorCombo.getValue() : null,
                    paymentRefField.getText().trim()
            );

            PosService.CheckoutResult res;
            try {
                res = posService.checkout(req);
            } catch (IllegalStateException noCash) {
                if (!"AUCUNE_CAISSE_OUVERTE".equals(noCash.getMessage())) {
                    throw noCash;
                }
                if (!UiUtils.confirm("Caisse fermee", "Aucune caisse n'est ouverte a votre nom.\n"
                        + "Ouvrir une caisse maintenant (fond de caisse) puis encaisser cette vente ?")
                        || !CashRegisterView.promptOpenSession(cartTable)) {
                    refreshCashStatus();
                    return;
                }
                refreshCashStatus();
                res = posService.checkout(req);
            }
            cartLines.clear();
            discountField.setText("0");
            amountPaidField.setText("0");
            paymentRefField.clear();
            recalculateTotals();
            refreshCatalog(searchField.getText());
            if (onSaleCompletedCallback != null) {
                onSaleCompletedCallback.run();
            }

            String title = res.savedOffline()
                    ? "Ticket (Enregistre HORS-LIGNE - en attente synchro)"
                    : "Ticket de Caisse - " + res.sale().getReceiptNumber();
            UiUtils.showReceiptDialog(title, res.receiptText());
        } catch (Exception ex) {
            UiUtils.showError("Erreur encaissement", ex.getMessage());
        }
    }

    private void refreshCatalog(String query) {
        List<Medication> meds = posService.searchCatalogWithOfflineFallback(query);
        catalogTable.setItems(FXCollections.observableArrayList(meds));
        // Une recherche montre tout de suite la fiche du premier produit trouve, en stock si possible
        if (query != null && !query.isBlank() && !meds.isEmpty()) {
            catalogTable.getSelectionModel().select(
                    meds.stream().filter(m -> m.getAvailableStock() > 0).findFirst().orElse(meds.get(0)));
        }
    }

    private void refreshCashStatus() {
        try {
            var user = AppSession.getCurrentUser();
            var open = user != null ? new com.papaver.pharma.dao.CashSessionDao().findOpenSessionForUser(user.getId())
                    : java.util.Optional.<com.papaver.pharma.model.CashSession>empty();
            if (open.isPresent()) {
                AppSession.setCurrentCashSession(open.get().getId(), open.get().getRegisterName());
                cashStatusLabel.setText(open.get().getRegisterName() + " ouverte");
                cashStatusLabel.getStyleClass().setAll("pill-online");
                openCashBtn.setVisible(false);
                openCashBtn.setManaged(false);
            } else {
                AppSession.setCurrentCashSession(null, null);
                cashStatusLabel.setText("Caisse fermee");
                cashStatusLabel.getStyleClass().setAll("pill-offline");
                openCashBtn.setVisible(true);
                openCashBtn.setManaged(true);
            }
        } catch (Exception e) {
            cashStatusLabel.setText(AppSession.getCurrentRegisterName() != null
                    ? AppSession.getCurrentRegisterName() + " (hors-ligne)" : "Caisse : hors-ligne");
            cashStatusLabel.getStyleClass().setAll("pill-offline");
            openCashBtn.setVisible(false);
            openCashBtn.setManaged(false);
        }
    }

    /** Une vente est-elle en cours de saisie ? */
    public boolean hasCart() {
        return !cartLines.isEmpty();
    }

    public void refresh() {
        refreshCashStatus();
        refreshCatalog(searchField.getText());
        try {
            patientCombo.setItems(FXCollections.observableArrayList(patientDao.findAllPatients("")));
            insuranceCombo.setItems(FXCollections.observableArrayList(patientDao.findAllInsurances(true)));
        } catch (Exception ignored) {
        }
        recalculateTotals();
    }
}
