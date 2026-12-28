package com.papaver.pharma.ui;

import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.input.Clipboard;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.dao.SupplierAndOrderDao;
import com.papaver.pharma.model.AuthStatus;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.StockBatch;
import com.papaver.pharma.model.StorageZone;
import com.papaver.pharma.model.Supplier;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import com.papaver.pharma.service.StarterCatalog;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.control.TableCell;
import javafx.scene.control.TextArea;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class InventoryView {
    private final MedicationAndBatchDao medDao = new MedicationAndBatchDao();
    private final SupplierAndOrderDao supplierDao = new SupplierAndOrderDao();
    private final SaleAndAuditDao auditDao = new SaleAndAuditDao();
    private final CurrencyService currencyService = new CurrencyService();

    private final TextField medSearchField = new TextField();
    private final TableView<Medication> medTable = new TableView<>();
    private static final StorageZone ALL_ZONES = new StorageZone("", "Toutes les zones", "");
    private final ComboBox<StorageZone> zoneFilter = new ComboBox<>();

    private final ComboBox<String> batchFilterCombo = new ComboBox<>(
            FXCollections.observableArrayList("Tous les lots actifs", "Peremption < 90 jours", "Expires", "Inclure lots vides"));
    private final TableView<StockBatch> batchTable = new TableView<>();
    private final Label stockValueLabel = new Label();

    /** Ligne de la feuille de comptage d'inventaire. */
    private static final class CountRow {
        final StockBatch batch;
        final StringProperty countedBoxes = new SimpleStringProperty("");
        final StringProperty countedUnits = new SimpleStringProperty("");

        CountRow(StockBatch batch) {
            this.batch = batch;
        }

        /** Quantite comptee en unites de stock, ou null si la ligne n'a pas ete saisie. */
        Integer countedStockUnits() {
            if (countedBoxes.get().isBlank() && countedUnits.get().isBlank()) {
                return null;
            }
            int upb = Math.max(1, batch.getUnitsPerBox());
            int boxes = UiUtils.parseInt(countedBoxes.get(), 0);
            int units = upb > 1 ? UiUtils.parseInt(countedUnits.get(), 0) : 0;
            return boxes * upb + units;
        }
    }

    private final TableView<CountRow> countTable = new TableView<>();
    private final Label countSummary = new Label();
    private final TableView<MedicationAndBatchDao.AdjustmentRow> adjustTable = new TableView<>();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final List<String> ADJUST_REASONS = List.of(
            "Inventaire physique", "Casse", "Vol / perte", "Perime - destruction", "Erreur de saisie", "Retour grossiste", "Autre");

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));

        Label title = new Label("Catalogue Medicaments, Lots & Peremptions (FEFO)");
        title.getStyleClass().add("page-title");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);

        tabs.getTabs().addAll(
                new Tab("Catalogue Medicaments", buildMedicationsTab()),
                new Tab("Lots, Peremptions & Authenticite", buildBatchesTab())
        );
        if (AuthService.canManageInventory(AppSession.getCurrentUser())) {
            tabs.getTabs().addAll(
                    new Tab("Inventaire physique", buildCountTab()),
                    new Tab("Historique des ajustements", buildAdjustmentsTab()));
        }

        root.getChildren().addAll(title, tabs);
        refresh();
        return root;
    }

    private VBox buildMedicationsTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        boolean canEdit = AuthService.canManageInventory(AppSession.getCurrentUser());

        medSearchField.setPromptText("Filtrer par nom, DCI, code-barres, categorie...");
        HBox.setHgrow(medSearchField, Priority.ALWAYS);
        medSearchField.textProperty().addListener((o, a, b) -> refreshMedications());

        Button addBtn = new Button("+ Nouveau Medicament");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setDisable(!canEdit);
        addBtn.setOnAction(e -> showMedicationDialog(null));

        Button editBtn = new Button("Modifier");
        editBtn.getStyleClass().add("btn-secondary");
        editBtn.setDisable(!canEdit);
        editBtn.setOnAction(e -> {
            Medication sel = medTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                showMedicationDialog(sel);
            }
        });

        zoneFilter.setPrefWidth(230);
        zoneFilter.setPromptText("Toutes les zones");
        zoneFilter.setOnAction(e -> refreshMedications());
        try {
            zoneFilter.getItems().setAll(medDao.findZones());
            zoneFilter.getItems().add(0, ALL_ZONES);
        } catch (Exception ignored) {
        }

        Button starterBtn = new Button("Ajouter les 100 produits types");
        starterBtn.getStyleClass().add("btn-secondary");
        starterBtn.setOnAction(e -> installStarterCatalog());
        boolean offerStarter = canEdit && !StarterCatalog.isInstalled();
        starterBtn.setVisible(offerStarter);
        starterBtn.setManaged(offerStarter);

        Button photosBtn = new Button("Importer des photos");
        photosBtn.getStyleClass().add("btn-secondary");
        photosBtn.setDisable(!canEdit);
        photosBtn.setTooltip(new javafx.scene.control.Tooltip(
                "Choisissez un dossier de photos nommees d'apres le produit (Doliprane 1000 mg.jpg) "
                        + "ou son code-barres (3400930001011.jpg). Elles sont nettoyees et associees d'un coup."));
        photosBtn.setOnAction(e -> importPhotos(photosBtn));

        MenuButton photoBtn = new MenuButton("Photo");
        photoBtn.getItems().setAll(photoActions());
        photoBtn.setDisable(!canEdit);
        photoBtn.setMinWidth(Region.USE_PREF_SIZE);
        if (canEdit) {
            medTable.setContextMenu(new ContextMenu(photoActions().toArray(MenuItem[]::new)));
        }

        HBox bar = new HBox(8, medSearchField, zoneFilter, addBtn, editBtn, photoBtn, photosBtn, starterBtn);
        for (Button b : List.of(addBtn, editBtn, photosBtn, starterBtn)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }

        TableColumn<Medication, String> codeCol = new TableColumn<>("Code-barres");
        codeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBarcode()));
        TableColumn<Medication, Medication> nameCol = ProductImages.productColumn("Produit et emplacement");
        nameCol.setPrefWidth(260);
        nameCol.setMinWidth(220);
        TableColumn<Medication, String> dciCol = new TableColumn<>("DCI");
        dciCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDci()));
        TableColumn<Medication, String> formCol = new TableColumn<>("Forme / Dosage");
        formCol.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().getForm() != null ? c.getValue().getForm() : "") + " "
                        + (c.getValue().getDosage() != null ? c.getValue().getDosage() : "")));
        TableColumn<Medication, String> condCol = new TableColumn<>("Conditionnement");
        condCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isSellableByUnit()
                ? c.getValue().getUnitsPerBox() + " u/boite" : "Boite"));
        TableColumn<Medication, String> stockCol = new TableColumn<>("Stock Dispo");
        stockCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getStockLabel() + (c.getValue().isLowStock() ? " [BAS]" : "")));
        TableColumn<Medication, String> priceCol = new TableColumn<>("Prix Vente");
        priceCol.setCellValueFactory(c -> new SimpleStringProperty(
                currencyService.formatBase(c.getValue().getSellingPriceBase())));
        TableColumn<Medication, String> expCol = new TableColumn<>("Proch. Peremption");
        expCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getNearestExpiry() != null ? c.getValue().getNearestExpiry().toString() : "-"));

        medTable.getColumns().setAll(nameCol, codeCol, dciCol, formCol, condCol, stockCol, priceCol, expCol);
        medTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(medTable, Priority.ALWAYS);

        box.getChildren().addAll(bar, medTable);
        return box;
    }

    private VBox buildBatchesTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        boolean canEdit = AuthService.canManageInventory(AppSession.getCurrentUser());

        batchFilterCombo.getSelectionModel().selectFirst();
        batchFilterCombo.setOnAction(e -> refreshBatches());

        Button addBatchBtn = new Button("+ Receptionner un Lot");
        addBatchBtn.getStyleClass().add("btn-primary");
        addBatchBtn.setDisable(!canEdit);
        addBatchBtn.setOnAction(e -> showAddBatchDialog());

        Button verifyBtn = new Button("Verifier Authenticite Lot");
        verifyBtn.getStyleClass().add("btn-warning");
        verifyBtn.setDisable(!canEdit);
        verifyBtn.setOnAction(e -> verifySelectedBatch());

        Button adjustBtn = new Button("Ajuster la quantite (casse, perte...)");
        adjustBtn.getStyleClass().add("btn-secondary");
        adjustBtn.setDisable(!canEdit);
        adjustBtn.setOnAction(e -> adjustSelectedBatch());

        Button exportBtn = new Button("Exporter (Excel)");
        exportBtn.getStyleClass().add("btn-secondary");
        exportBtn.setOnAction(e -> exportBatches(exportBtn));

        stockValueLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #12304A;");
        HBox bar = new HBox(8, batchFilterCombo, addBatchBtn, verifyBtn, adjustBtn, exportBtn);

        TableColumn<StockBatch, String> medCol = new TableColumn<>("Medicament");
        medCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMedicationName()));
        TableColumn<StockBatch, String> lotCol = new TableColumn<>("N° Lot");
        lotCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBatchNumber()));
        TableColumn<StockBatch, String> supCol = new TableColumn<>("Grossiste");
        supCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSupplierName()));
        TableColumn<StockBatch, String> expCol = new TableColumn<>("Peremption");
        expCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getExpiryDate() != null
                        ? c.getValue().getExpiryDate() + (c.getValue().isExpired() ? " [EXPIRE]" : "")
                        : "-"));
        TableColumn<StockBatch, String> qtyCol = new TableColumn<>("Reste / Init");
        qtyCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getRemainingLabel() + " / "
                        + Medication.formatUnits(c.getValue().getInitialQuantity(), c.getValue().getUnitsPerBox())));
        TableColumn<StockBatch, String> authCol = new TableColumn<>("Authenticite");
        authCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getAuthStatus().getLabel()
                        + (c.getValue().getAuthVerificationCode() != null
                        ? " (" + c.getValue().getAuthVerificationCode() + ")" : "")));

        batchTable.getColumns().setAll(medCol, lotCol, supCol, expCol, qtyCol, authCol);
        batchTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(batchTable, Priority.ALWAYS);

        box.getChildren().addAll(bar, stockValueLabel, batchTable);
        return box;
    }

    private void installStarterCatalog() {
        if (!UiUtils.confirm("Produits types", "Ajouter au catalogue 10 produits courants pour chacune des 10 zones ?\n"
                + "Vos produits existants sont conservés. Les prix sont indicatifs : vérifiez-les avant de vendre.")) {
            return;
        }
        try {
            int added = StarterCatalog.install();
            UiUtils.showInfo("Produits types", added + " produits ajoutés au catalogue.");
            refresh();
        } catch (Exception e) {
            UiUtils.showError("Produits types", e.getMessage());
        }
    }

    private void showMedicationDialog(Medication existing) {
        Dialog<Medication> dialog = new Dialog<>();
        dialog.setTitle(existing == null ? "Nouveau Medicament" : "Modifier Medicament");
        ButtonType saveBtn = new ButtonType("Enregistrer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));

        TextField barcodeF = new TextField(existing != null ? existing.getBarcode() : "");
        TextField nameF = new TextField(existing != null ? existing.getCommercialName() : "");
        TextField dciF = new TextField(existing != null ? existing.getDci() : "");
        TextField dosageF = new TextField(existing != null ? existing.getDosage() : "");
        TextField formF = new TextField(existing != null ? existing.getForm() : "Comprime");
        TextField catF = new TextField(existing != null ? existing.getCategory() : "");
        TextField buyF = new TextField(existing != null && existing.getPurchasePriceBase() != null
                ? existing.getPurchasePriceBase().toPlainString() : "0");
        TextField sellF = new TextField(existing != null && existing.getSellingPriceBase() != null
                ? existing.getSellingPriceBase().toPlainString() : "0");
        TextField minF = new TextField(existing != null ? String.valueOf(existing.getMinStockThreshold()) : "10");
        TextField upbF = new TextField(existing != null ? String.valueOf(existing.getUnitsPerBox()) : "1");
        upbF.setPromptText("1 = vente a la boite uniquement");
        TextField unitPriceF = new TextField(existing != null && existing.getUnitSellingPriceBase() != null
                ? existing.getUnitSellingPriceBase().toPlainString() : "");
        unitPriceF.setPromptText("Vide = prix boite / unites");
        CheckBox rxBox = new CheckBox("Ordonnance obligatoire");
        rxBox.setSelected(existing != null && existing.isRequiresPrescription());

        grid.addRow(0, new Label("Code-barres :"), barcodeF);
        grid.addRow(1, new Label("Nom commercial * :"), nameF);
        grid.addRow(2, new Label("DCI * :"), dciF);
        grid.addRow(3, new Label("Dosage :"), dosageF);
        grid.addRow(4, new Label("Forme :"), formF);
        grid.addRow(5, new Label("Categorie :"), catF);
        grid.addRow(6, new Label("Prix Achat (base) :"), buyF);
        grid.addRow(7, new Label("Prix Vente (base) :"), sellF);
        grid.addRow(8, new Label("Seuil de commande (boites) :"), minF);
        grid.addRow(9, new Label("Unites par boite :"), upbF);
        grid.addRow(10, new Label("Prix vente a l'unite :"), unitPriceF);
        Label upbHint = new Label("Ex. 30 comprimes par boite : permet la vente a l'unite (deconditionnement).");
        upbHint.setStyle("-fx-text-fill: #5C6F80; -fx-font-size: 11px;");
        grid.add(upbHint, 1, 11);
        grid.add(rxBox, 1, 12);
        ComboBox<StorageZone> zoneBox = new ComboBox<>();
        TextField shelfF = new TextField(existing != null && existing.getShelfNumber() != null ? String.valueOf(existing.getShelfNumber()) : "");
        shelfF.setPromptText("Casier");
        shelfF.setPrefWidth(80);
        try {
            zoneBox.getItems().setAll(medDao.findZones());
        } catch (Exception e) {
            UiUtils.showError("Emplacements", e.getMessage());
            return;
        }
        zoneBox.getItems().stream().filter(z -> existing != null && z.code().equals(existing.getZoneCode())).findFirst().ifPresent(zoneBox::setValue);
        grid.addRow(13, new Label("Emplacement :"), new HBox(8, zoneBox, shelfF));

        // Photo : null = inchangee ; tableau vide = supprimee
        byte[][] photo = new byte[1][];
        ImageView preview = new ImageView(existing != null ? ProductImages.of(existing) : null);
        preview.setFitWidth(240);
        preview.setPreserveRatio(true);
        Button choosePhoto = new Button(existing != null && ProductImages.of(existing) != ProductImages.noPhoto()
                ? "Changer la photo" : "Ajouter une photo");
        choosePhoto.getStyleClass().add("btn-primary");
        choosePhoto.setOnAction(e -> {
            byte[] chosen = pickPhotoFile(dialog.getDialogPane().getScene().getWindow());
            if (chosen != null) {
                photo[0] = chosen;
                preview.setImage(new Image(new ByteArrayInputStream(chosen)));
            }
        });
        Button pastePhoto = new Button("Coller l'image copiée");
        pastePhoto.getStyleClass().add("btn-secondary");
        pastePhoto.setOnAction(e -> {
            byte[] pasted = clipboardPhoto();
            if (pasted != null) {
                photo[0] = pasted;
                preview.setImage(new Image(new ByteArrayInputStream(pasted)));
            }
        });
        Button searchPhoto = new Button("Chercher sur internet");
        searchPhoto.setOnAction(e -> searchPhotoOnline(nameF.getText(), dosageF.getText()));
        Button removePhoto = new Button("Supprimer la photo");
        removePhoto.getStyleClass().add("btn-secondary");
        removePhoto.setOnAction(e -> {
            photo[0] = new byte[0];
            preview.setImage(ProductImages.noPhoto());
        });
        VBox photoBox = new VBox(10, preview, choosePhoto, pastePhoto, searchPhoto, removePhoto);
        photoBox.setPadding(new Insets(14));
        photoBox.setMinWidth(270);
        dialog.getDialogPane().setContent(new HBox(photoBox, grid));

        dialog.setResultConverter(bt -> {
            if (bt == saveBtn) {
                Medication m = existing != null ? existing : new Medication();
                m.setBarcode(barcodeF.getText());
                m.setCommercialName(nameF.getText().trim());
                m.setDci(dciF.getText().trim());
                m.setDosage(dosageF.getText().trim());
                m.setForm(formF.getText().trim());
                m.setCategory(catF.getText().trim());
                m.setPurchasePriceBase(UiUtils.parseDecimal(buyF.getText(), BigDecimal.ZERO));
                m.setSellingPriceBase(UiUtils.parseDecimal(sellF.getText(), BigDecimal.ZERO));
                m.setMinStockThreshold(UiUtils.parseInt(minF.getText(), 10));
                m.setUnitsPerBox(Math.max(1, UiUtils.parseInt(upbF.getText(), 1)));
                m.setUnitSellingPriceBase(unitPriceF.getText().isBlank() ? null
                        : UiUtils.parseDecimal(unitPriceF.getText(), null));
                m.setRequiresPrescription(rxBox.isSelected());
                m.setZoneCode(zoneBox.getValue() != null ? zoneBox.getValue().code() : null);
                int shelf = UiUtils.parseInt(shelfF.getText(), 0);
                m.setShelfNumber(zoneBox.getValue() != null && shelf > 0 ? shelf : null);
                m.setActive(true);
                return m;
            }
            return null;
        });

        Optional<Medication> res = dialog.showAndWait();
        res.ifPresent(m -> {
            if (m.getCommercialName().isBlank() || m.getDci().isBlank()) {
                UiUtils.showError("Champs requis", "Le nom commercial et la DCI sont obligatoires.");
                return;
            }
            try {
                medDao.saveMedication(m);
                if (photo[0] != null) {
                    medDao.savePhoto(m.getId(), photo[0]);
                    ProductImages.forget(m.getId());
                }
                auditDao.recordAuditLog(
                        AppSession.getCurrentUser().getId(),
                        AppSession.getCurrentUser().getUsername(),
                        existing == null ? "CREATE_MED" : "UPDATE_MED",
                        "MEDICATION",
                        String.valueOf(m.getId()),
                        m.getCommercialName());
                refresh();
            } catch (Exception e) {
                UiUtils.showError("Erreur sauvegarde", e.getMessage());
            }
        });
    }

    private void showAddBatchDialog() {
        try {
            List<Medication> meds = medDao.searchMedications("", true);
            List<Supplier> suppliers = supplierDao.findAllSuppliers(true);

            Dialog<StockBatch> dialog = new Dialog<>();
            dialog.setTitle("Nouveau Lot en Stock");
            ButtonType saveBtn = new ButtonType("Ajouter Lot", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

            GridPane grid = new GridPane();
            grid.setHgap(10);
            grid.setVgap(8);
            grid.setPadding(new Insets(14));

            ComboBox<Medication> medCombo = new ComboBox<>(FXCollections.observableArrayList(meds));
            medCombo.getSelectionModel().selectFirst();
            ComboBox<Supplier> supCombo = new ComboBox<>(FXCollections.observableArrayList(suppliers));
            supCombo.getSelectionModel().selectFirst();
            TextField lotF = new TextField("LOT-" + LocalDate.now().toString().replace("-", ""));
            TextField authCodeF = new TextField();
            ComboBox<AuthStatus> authCombo = new ComboBox<>(FXCollections.observableArrayList(AuthStatus.values()));
            authCombo.setValue(AuthStatus.VERIFIE);
            DatePicker expPicker = new DatePicker(LocalDate.now().plusMonths(12));
            TextField qtyF = new TextField("50");
            TextField costF = new TextField("0");

            grid.addRow(0, new Label("Medicament :"), medCombo);
            grid.addRow(1, new Label("Grossiste :"), supCombo);
            grid.addRow(2, new Label("N° Lot :"), lotF);
            grid.addRow(3, new Label("Code Authenticite :"), authCodeF);
            grid.addRow(4, new Label("Statut Authenticite :"), authCombo);
            grid.addRow(5, new Label("Date Peremption :"), expPicker);
            grid.addRow(6, new Label("Quantite (boites) :"), qtyF);
            grid.addRow(7, new Label("Cout par boite (base) :"), costF);
            dialog.getDialogPane().setContent(grid);

            dialog.setResultConverter(bt -> {
                if (bt == saveBtn && medCombo.getValue() != null) {
                    int q = UiUtils.parseInt(qtyF.getText(), 0) * Math.max(1, medCombo.getValue().getUnitsPerBox());
                    StockBatch b = new StockBatch();
                    b.setMedicationId(medCombo.getValue().getId());
                    b.setSupplierId(supCombo.getValue() != null ? supCombo.getValue().getId() : null);
                    b.setBatchNumber(lotF.getText().trim());
                    b.setAuthVerificationCode(authCodeF.getText().trim());
                    b.setAuthStatus(authCombo.getValue());
                    b.setExpiryDate(expPicker.getValue());
                    b.setInitialQuantity(q);
                    b.setQuantityRemaining(q);
                    b.setUnitCostBase(UiUtils.parseDecimal(costF.getText(), medCombo.getValue().getPurchasePriceBase()));
                    return b;
                }
                return null;
            });

            Optional<StockBatch> res = dialog.showAndWait();
            res.ifPresent(b -> {
                if (b.getInitialQuantity() <= 0 || b.getBatchNumber().isBlank()) {
                    UiUtils.showError("Donnees invalides", "Numero de lot et quantite > 0 requis.");
                    return;
                }
                try {
                    medDao.createBatch(b);
                    refresh();
                } catch (Exception e) {
                    UiUtils.showError("Erreur lot", e.getMessage());
                }
            });
        } catch (Exception e) {
            UiUtils.showError("Erreur", e.getMessage());
        }
    }

    private void verifySelectedBatch() {
        StockBatch sel = batchTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        Dialog<AuthStatus> dialog = new Dialog<>();
        dialog.setTitle("Controle Authenticite Lot " + sel.getBatchNumber());
        ButtonType okBtn = new ButtonType("Valider", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okBtn, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));
        TextField codeField = new TextField(sel.getAuthVerificationCode() != null ? sel.getAuthVerificationCode() : "");
        ComboBox<AuthStatus> statusBox = new ComboBox<>(FXCollections.observableArrayList(AuthStatus.values()));
        statusBox.setValue(AuthStatus.VERIFIE);
        grid.addRow(0, new Label("Code de tracabilite :"), codeField);
        grid.addRow(1, new Label("Statut controle :"), statusBox);
        dialog.getDialogPane().setContent(grid);
        dialog.setResultConverter(bt -> bt == okBtn ? statusBox.getValue() : null);

        dialog.showAndWait().ifPresent(st -> {
            try {
                medDao.updateBatchAuthStatus(sel.getId(), st, codeField.getText().trim());
                auditDao.recordAuditLog(
                        AppSession.getCurrentUser().getId(),
                        AppSession.getCurrentUser().getUsername(),
                        "VERIFY_BATCH_AUTH",
                        "STOCK_BATCH",
                        String.valueOf(sel.getId()),
                        "Lot " + sel.getBatchNumber() + " -> " + st.name());
                refreshBatches();
            } catch (Exception e) {
                UiUtils.showError("Erreur controle", e.getMessage());
            }
        });
    }

    // ------------------------------------------------------------------ photo d'un produit

    private byte[] pickPhotoFile(javafx.stage.Window owner) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Photo du produit");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.jpg", "*.jpeg", "*.png", "*.bmp", "*.gif"));
        File file = chooser.showOpenDialog(owner);
        if (file == null) {
            return null;
        }
        try {
            return PhotoImport.cleanToJpeg(file);
        } catch (Exception ex) {
            UiUtils.showError("Photo illisible", ex.getMessage());
            return null;
        }
    }

    /** Image (ou fichier image) copiee, par exemple depuis le navigateur avec "Copier l'image". */
    private byte[] clipboardPhoto() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        try {
            if (clipboard.hasFiles() && PhotoImport.isImage(clipboard.getFiles().get(0))) {
                return PhotoImport.cleanToJpeg(clipboard.getFiles().get(0));
            }
            if (clipboard.hasImage()) {
                return PhotoImport.cleanToJpeg(clipboard.getImage());
            }
            UiUtils.showInfo("Coller une photo", "Aucune image copiée.\n\nFaites un clic droit sur une image puis "
                    + "« Copier l'image », et revenez ici.");
        } catch (Exception ex) {
            UiUtils.showError("Photo illisible", ex.getMessage());
        }
        return null;
    }

    private void searchPhotoOnline(String name, String dosage) {
        String words = (name + " " + (name.contains(dosage) ? "" : dosage) + " boite médicament").trim();
        UiUtils.openUrl("https://www.google.com/search?tbm=isch&q=" + URLEncoder.encode(words, StandardCharsets.UTF_8));
    }

    /** Applique une photo (ou sa suppression : tableau vide) au produit, sans passer par sa fiche. */
    private void savePhotoOf(Medication m, byte[] photo) {
        if (photo == null) {
            return;
        }
        try {
            medDao.savePhoto(m.getId(), photo);
            ProductImages.forget(m.getId());
            auditDao.recordAuditLog(AppSession.getCurrentUser().getId(), AppSession.getCurrentUser().getUsername(),
                    "UPDATE_PHOTO", "MEDICATION", String.valueOf(m.getId()), m.getCommercialName());
            refresh();
            medTable.getItems().stream().filter(x -> x.getId() == m.getId()).findFirst()
                    .ifPresent(x -> medTable.getSelectionModel().select(x));
        } catch (Exception e) {
            UiUtils.showError("Photo non enregistrée", e.getMessage());
        }
    }

    /** Bouton "Photo" et clic droit sur une ligne : memes actions. */
    private List<MenuItem> photoActions() {
        Map<String, java.util.function.Consumer<Medication>> actions = new LinkedHashMap<>();
        actions.put("Ajouter / changer la photo...", m -> savePhotoOf(m, pickPhotoFile(medTable.getScene().getWindow())));
        actions.put("Coller l'image copiée", m -> savePhotoOf(m, clipboardPhoto()));
        actions.put("Chercher sur internet", m -> searchPhotoOnline(m.getCommercialName(), m.getDosage() == null ? "" : m.getDosage()));
        actions.put("Supprimer la photo", m -> {
            if (UiUtils.confirm("Supprimer la photo", "Supprimer la photo de " + m.getCommercialName() + " ?")) {
                savePhotoOf(m, new byte[0]);
            }
        });
        return actions.entrySet().stream().map(a -> {
            MenuItem item = new MenuItem(a.getKey());
            item.setOnAction(e -> {
                Medication selected = medTable.getSelectionModel().getSelectedItem();
                if (selected == null) {
                    UiUtils.showInfo("Photo", "Sélectionnez d'abord un produit dans la liste.");
                } else {
                    a.getValue().accept(selected);
                }
            });
            return item;
        }).toList();
    }

    /** Importe toutes les photos d'un dossier, nettoyees, en arriere-plan. */
    private void importPhotos(Button owner) {
        javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
        chooser.setTitle("Dossier des photos de produits");
        File dir = chooser.showDialog(owner.getScene().getWindow());
        if (dir == null) {
            return;
        }
        File[] files = dir.listFiles(PhotoImport::isImage);
        if (files == null || files.length == 0) {
            UiUtils.showInfo("Importer des photos", "Aucune image JPG, PNG, BMP ou GIF dans ce dossier.");
            return;
        }
        owner.setDisable(true);
        String label = owner.getText();
        owner.setText("Import en cours...");
        Thread t = new Thread(() -> {
            PhotoImport.Result result;
            try {
                List<Medication> meds = medDao.searchMedications("", false);
                int imported = 0;
                List<String> unmatched = new ArrayList<>();
                List<String> failed = new ArrayList<>();
                java.util.Arrays.sort(files);
                for (File f : files) {
                    Optional<Medication> m = PhotoImport.match(meds, PhotoImport.baseName(f));
                    if (m.isEmpty()) {
                        unmatched.add(f.getName());
                        continue;
                    }
                    try {
                        medDao.savePhoto(m.get().getId(), PhotoImport.cleanToJpeg(f));
                        ProductImages.forget(m.get().getId());
                        imported++;
                    } catch (Exception ex) {
                        failed.add(f.getName() + " (" + ex.getMessage() + ")");
                    }
                }
                result = new PhotoImport.Result(imported, unmatched, failed);
            } catch (Exception ex) {
                javafx.application.Platform.runLater(() -> {
                    owner.setText(label);
                    owner.setDisable(false);
                    UiUtils.showError("Importer des photos", ex.getMessage());
                });
                return;
            }
            PhotoImport.Result r = result;
            javafx.application.Platform.runLater(() -> {
                owner.setText(label);
                owner.setDisable(false);
                refresh();
                StringBuilder msg = new StringBuilder(r.imported() + " photo(s) importee(s) et nettoyee(s).");
                if (!r.unmatched().isEmpty()) {
                    msg.append("\n\nSans produit correspondant (renommez-les comme le produit ou son code-barres) :\n");
                    r.unmatched().stream().limit(15).forEach(n -> msg.append("  - ").append(n).append('\n'));
                    if (r.unmatched().size() > 15) {
                        msg.append("  ... et ").append(r.unmatched().size() - 15).append(" autre(s)\n");
                    }
                }
                if (!r.failed().isEmpty()) {
                    msg.append("\nIllisibles :\n");
                    r.failed().stream().limit(10).forEach(n -> msg.append("  - ").append(n).append('\n'));
                }
                UiUtils.showInfo("Importer des photos", msg.toString().trim());
            });
        }, "papaver-import-photos");
        t.setDaemon(true);
        t.start();
    }

    private void refreshMedications() {
        try {
            StorageZone zone = zoneFilter.getValue();
            boolean all = zone == null || zone.code().isEmpty();
            medTable.setItems(FXCollections.observableArrayList(
                    medDao.searchMedications(medSearchField.getText(), false).stream()
                            .filter(m -> all || zone.code().equals(m.getZoneCode()))
                            .toList()));
        } catch (Exception ignored) {
        }
    }

    private void refreshBatches() {
        try {
            String mode = batchFilterCombo.getValue();
            boolean includeEmpty = "Inclure lots vides".equals(mode);
            List<StockBatch> batches = medDao.findBatches(null, includeEmpty);
            if ("Peremption < 90 jours".equals(mode)) {
                batches = batches.stream().filter(b -> b.isExpiringWithinDays(90)).toList();
            } else if ("Expires".equals(mode)) {
                batches = batches.stream().filter(StockBatch::isExpired).toList();
            }
            batchTable.setItems(FXCollections.observableArrayList(batches));
        } catch (Exception ignored) {
        }
    }

    // ===================== Ajustement d'un lot =====================

    private void adjustSelectedBatch() {
        StockBatch sel = batchTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            UiUtils.showInfo("Ajustement", "Selectionnez un lot dans la liste.");
            return;
        }
        int upb = Math.max(1, sel.getUnitsPerBox());
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Ajustement du lot " + sel.getBatchNumber());
        dialog.setHeaderText(sel.getMedicationName() + " - stock theorique : " + sel.getRemainingLabel());
        ButtonType okBtn = new ButtonType("Enregistrer l'ajustement", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(okBtn, ButtonType.CANCEL);

        TextField boxesF = new TextField(String.valueOf(sel.getQuantityRemaining() / upb));
        TextField unitsF = new TextField(String.valueOf(sel.getQuantityRemaining() % upb));
        ComboBox<String> reasonCombo = new ComboBox<>(FXCollections.observableArrayList(ADJUST_REASONS));
        reasonCombo.setValue("Casse");
        TextField notesF = new TextField();
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));
        grid.addRow(0, new Label("Quantite reelle (boites) :"), boxesF);
        if (upb > 1) {
            grid.addRow(1, new Label("+ unites hors boite :"), unitsF);
        }
        grid.addRow(2, new Label("Motif :"), reasonCombo);
        grid.addRow(3, new Label("Commentaire :"), notesF);
        dialog.getDialogPane().setContent(grid);

        Optional<ButtonType> res = dialog.showAndWait();
        if (res.isEmpty() || res.get() != okBtn) {
            return;
        }
        int counted = UiUtils.parseInt(boxesF.getText(), -1) * upb + (upb > 1 ? UiUtils.parseInt(unitsF.getText(), 0) : 0);
        if (UiUtils.parseInt(boxesF.getText(), -1) < 0 || counted < 0) {
            UiUtils.showError("Ajustement", "Quantite invalide.");
            return;
        }
        try {
            var user = AppSession.getCurrentUser();
            int diff = medDao.adjustBatchQuantity(sel.getId(), counted, reasonCombo.getValue(), notesF.getText().trim(),
                    null, user != null ? user.getId() : null);
            if (diff == 0) {
                UiUtils.showInfo("Ajustement", "Aucun ecart : le stock est deja juste.");
                return;
            }
            auditDao.recordAuditLog(user != null ? user.getId() : null, user != null ? user.getUsername() : "system",
                    "ADJUST_STOCK", "STOCK_BATCH", String.valueOf(sel.getId()),
                    "Lot " + sel.getBatchNumber() + " : " + (diff > 0 ? "+" : "") + diff + " (" + reasonCombo.getValue() + ")");
            refresh();
        } catch (Exception e) {
            UiUtils.showError("Ajustement impossible", e.getMessage());
        }
    }

    private void exportBatches(Button owner) {
        List<List<String>> rows = new ArrayList<>();
        for (StockBatch b : batchTable.getItems()) {
            int upb = Math.max(1, b.getUnitsPerBox());
            rows.add(List.of(b.getMedicationName(), b.getBatchNumber(), b.getSupplierName() != null ? b.getSupplierName() : "",
                    b.getExpiryDate() != null ? b.getExpiryDate().toString() : "",
                    String.valueOf(b.getQuantityRemaining() / upb), String.valueOf(b.getQuantityRemaining() % upb),
                    ReportOutput.num(b.getUnitCostBase()),
                    ReportOutput.num(b.getUnitCostBase() == null ? BigDecimal.ZERO : b.getUnitCostBase()
                            .multiply(BigDecimal.valueOf(b.getQuantityRemaining()))
                            .divide(BigDecimal.valueOf(upb), 2, java.math.RoundingMode.HALF_UP)),
                    b.getAuthStatus().getLabel()));
        }
        ReportOutput.exportCsv(owner.getScene().getWindow(), "stock-lots-" + java.time.LocalDate.now(),
                List.of("Medicament", "Lot", "Grossiste", "Peremption", "Boites", "Unites hors boite",
                        "Cout par boite", "Valeur stock", "Authenticite"), rows);
    }

    // ===================== Inventaire physique =====================

    private VBox buildCountTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");
        boolean canEdit = AuthService.canManageInventory(AppSession.getCurrentUser());

        Label help = new Label("1. Imprimez ou exportez la feuille de comptage.  2. Saisissez les quantites comptees "
                + "(lignes laissees vides = non comptees, inchangees).  3. Validez : les ecarts sont corriges et traces.");
        help.setWrapText(true);
        help.setStyle("-fx-text-fill: #5C6F80;");

        Button reloadBtn = new Button("Nouvelle feuille de comptage");
        reloadBtn.getStyleClass().add("btn-secondary");
        reloadBtn.setOnAction(e -> refreshCountSheet());
        Button printBtn = new Button("Imprimer la feuille / PDF");
        printBtn.getStyleClass().add("btn-secondary");
        printBtn.setOnAction(e -> ReportOutput.printText(printBtn, "Feuille d'inventaire", buildCountSheetText()));
        Button exportBtn = new Button("Exporter (Excel)");
        exportBtn.getStyleClass().add("btn-secondary");
        exportBtn.setOnAction(e -> exportCountSheet(exportBtn));
        Button applyBtn = new Button("Valider l'inventaire");
        applyBtn.getStyleClass().add("btn-primary");
        applyBtn.setDisable(!canEdit);
        applyBtn.setOnAction(e -> applyInventory());

        TableColumn<CountRow, String> medCol = new TableColumn<>("Medicament");
        medCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().batch.getMedicationName()));
        TableColumn<CountRow, String> lotCol = new TableColumn<>("Lot");
        lotCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().batch.getBatchNumber()));
        TableColumn<CountRow, String> expCol = new TableColumn<>("Peremption");
        expCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().batch.getExpiryDate() != null
                ? c.getValue().batch.getExpiryDate() + (c.getValue().batch.isExpired() ? " [EXPIRE]" : "") : "-"));
        TableColumn<CountRow, String> theoCol = new TableColumn<>("Stock theorique");
        theoCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().batch.getRemainingLabel()));
        TableColumn<CountRow, String> boxesCol = new TableColumn<>("Compte (boites)");
        boxesCol.setCellFactory(col -> editableCell(true));
        TableColumn<CountRow, String> unitsCol = new TableColumn<>("Compte (unites hors boite)");
        unitsCol.setCellFactory(col -> editableCell(false));
        TableColumn<CountRow, String> diffCol = new TableColumn<>("Ecart");
        diffCol.setCellValueFactory(c -> {
            CountRow r = c.getValue();
            SimpleStringProperty p = new SimpleStringProperty();
            Runnable upd = () -> {
                Integer counted = r.countedStockUnits();
                if (counted == null) {
                    p.set("");
                } else {
                    int d = counted - r.batch.getQuantityRemaining();
                    p.set(d == 0 ? "OK" : (d > 0 ? "+" : "-") + Medication.formatUnits(Math.abs(d), r.batch.getUnitsPerBox()));
                }
            };
            r.countedBoxes.addListener((o, a, b) -> upd.run());
            r.countedUnits.addListener((o, a, b) -> upd.run());
            upd.run();
            return p;
        });
        countTable.getColumns().setAll(List.of(medCol, lotCol, expCol, theoCol, boxesCol, unitsCol, diffCol));
        countTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(countTable, Priority.ALWAYS);

        box.getChildren().addAll(help, new HBox(8, reloadBtn, printBtn, exportBtn, applyBtn), countTable, countSummary);
        return box;
    }

    private TableCell<CountRow, String> editableCell(boolean boxes) {
        return new TableCell<>() {
            private final TextField field = new TextField();
            private CountRow bound;

            {
                field.setPrefWidth(70);
                field.textProperty().addListener((o, a, b) -> {
                    if (bound != null) {
                        (boxes ? bound.countedBoxes : bound.countedUnits).set(b);
                    }
                });
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                bound = null;
                if (empty || getIndex() < 0 || getIndex() >= getTableView().getItems().size()) {
                    setGraphic(null);
                    return;
                }
                CountRow row = getTableView().getItems().get(getIndex());
                if (!boxes && row.batch.getUnitsPerBox() <= 1) {
                    setGraphic(null);
                    return;
                }
                field.setText((boxes ? row.countedBoxes : row.countedUnits).get());
                bound = row;
                setGraphic(field);
            }
        };
    }

    private void refreshCountSheet() {
        try {
            List<CountRow> rows = new ArrayList<>();
            for (StockBatch b : medDao.findBatches(null, false)) {
                rows.add(new CountRow(b));
            }
            countTable.setItems(FXCollections.observableArrayList(rows));
            countSummary.setText(rows.size() + " lot(s) a compter. Valeur theorique du stock vendable : "
                    + currencyService.formatBase(medDao.computeStockValueBase()));
        } catch (Exception e) {
            countSummary.setText("Base indisponible : " + e.getMessage());
        }
    }

    private String buildCountSheetText() {
        StringBuilder sb = new StringBuilder();
        sb.append("FEUILLE D'INVENTAIRE - ").append(AppSession.getPharmacySettings().getPharmacyName()).append("\n");
        sb.append("Date : ").append(LocalDateTime.now().format(DT)).append("     Compte par : ______________\n\n");
        sb.append(ReportOutput.padRight("Medicament", 30)).append(ReportOutput.padRight("Lot", 16))
                .append(ReportOutput.padRight("Peremption", 12)).append(ReportOutput.padLeft("Theorique", 16))
                .append("   Compte\n");
        sb.append("-".repeat(90)).append("\n");
        for (CountRow r : countTable.getItems()) {
            StockBatch b = r.batch;
            sb.append(ReportOutput.padRight(b.getMedicationName(), 30))
                    .append(ReportOutput.padRight(b.getBatchNumber(), 16))
                    .append(ReportOutput.padRight(b.getExpiryDate() != null ? b.getExpiryDate().toString() : "-", 12))
                    .append(ReportOutput.padLeft(b.getRemainingLabel(), 16))
                    .append("   ____________\n");
        }
        return sb.toString();
    }

    private void exportCountSheet(Button owner) {
        List<List<String>> rows = new ArrayList<>();
        for (CountRow r : countTable.getItems()) {
            StockBatch b = r.batch;
            int upb = Math.max(1, b.getUnitsPerBox());
            rows.add(List.of(b.getMedicationName(), b.getBatchNumber(),
                    b.getExpiryDate() != null ? b.getExpiryDate().toString() : "",
                    String.valueOf(b.getQuantityRemaining() / upb), String.valueOf(b.getQuantityRemaining() % upb),
                    r.countedBoxes.get(), r.countedUnits.get()));
        }
        ReportOutput.exportCsv(owner.getScene().getWindow(), "inventaire-" + java.time.LocalDate.now(),
                List.of("Medicament", "Lot", "Peremption", "Theorique boites", "Theorique unites",
                        "Compte boites", "Compte unites"), rows);
    }

    private void applyInventory() {
        List<MedicationAndBatchDao.CountLine> lines = new ArrayList<>();
        int gaps = 0;
        for (CountRow r : countTable.getItems()) {
            Integer counted = r.countedStockUnits();
            if (counted == null) {
                continue;
            }
            if (counted < 0) {
                UiUtils.showError("Inventaire", "Quantite negative pour le lot " + r.batch.getBatchNumber());
                return;
            }
            lines.add(new MedicationAndBatchDao.CountLine(r.batch.getId(), counted));
            if (counted != r.batch.getQuantityRemaining()) {
                gaps++;
            }
        }
        if (lines.isEmpty()) {
            UiUtils.showInfo("Inventaire", "Aucune quantite saisie.");
            return;
        }
        if (!UiUtils.confirm("Valider l'inventaire", lines.size() + " lot(s) comptes, dont " + gaps
                + " avec ecart.\nLe stock de ces lots sera remplace par les quantites comptees. Continuer ?")) {
            return;
        }
        try {
            var user = AppSession.getCurrentUser();
            String ref = "INV-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"));
            int changed = medDao.applyInventory(lines, ref, user != null ? user.getId() : null);
            auditDao.recordAuditLog(user != null ? user.getId() : null, user != null ? user.getUsername() : "system",
                    "INVENTORY", "STOCK", ref, lines.size() + " lots comptes, " + changed + " corriges");
            UiUtils.showInfo("Inventaire valide", "Reference " + ref + " : " + changed + " lot(s) corrige(s).\n"
                    + "Le detail est dans l'onglet Historique des ajustements.");
            refresh();
        } catch (Exception e) {
            UiUtils.showError("Inventaire", e.getMessage());
        }
    }

    // ===================== Historique des ajustements =====================

    private VBox buildAdjustmentsTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        Button exportBtn = new Button("Exporter (Excel)");
        exportBtn.getStyleClass().add("btn-secondary");
        exportBtn.setOnAction(e -> {
            List<List<String>> rows = new ArrayList<>();
            for (MedicationAndBatchDao.AdjustmentRow r : adjustTable.getItems()) {
                rows.add(List.of(r.createdAt != null ? r.createdAt.format(DT) : "", r.medicationName, r.batchNumber,
                        String.valueOf(r.quantityBefore), String.valueOf(r.quantityAfter), String.valueOf(r.difference),
                        ReportOutput.num(r.valueDifferenceBase), r.reason, r.inventoryRef != null ? r.inventoryRef : "",
                        r.username != null ? r.username : "", r.notes != null ? r.notes : ""));
            }
            ReportOutput.exportCsv(exportBtn.getScene().getWindow(), "ajustements-stock-" + java.time.LocalDate.now(),
                    List.of("Date", "Medicament", "Lot", "Avant (unites)", "Apres (unites)", "Ecart (unites)",
                            "Valeur ecart", "Motif", "Ref inventaire", "Utilisateur", "Commentaire"), rows);
        });

        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> dCol = new TableColumn<>("Date");
        dCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().createdAt != null ? c.getValue().createdAt.format(DT) : ""));
        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> mCol = new TableColumn<>("Medicament");
        mCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().medicationName));
        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> lCol = new TableColumn<>("Lot");
        lCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().batchNumber));
        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> bCol = new TableColumn<>("Avant -> Apres");
        bCol.setCellValueFactory(c -> new SimpleStringProperty(
                Medication.formatUnits(c.getValue().quantityBefore, c.getValue().unitsPerBox) + " -> "
                        + Medication.formatUnits(c.getValue().quantityAfter, c.getValue().unitsPerBox)));
        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> vCol = new TableColumn<>("Valeur ecart");
        vCol.setCellValueFactory(c -> new SimpleStringProperty(currencyService.formatBase(c.getValue().valueDifferenceBase)));
        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> rCol = new TableColumn<>("Motif");
        rCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().reason
                + (c.getValue().inventoryRef != null ? " (" + c.getValue().inventoryRef + ")" : "")));
        TableColumn<MedicationAndBatchDao.AdjustmentRow, String> uCol = new TableColumn<>("Par");
        uCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().username));
        adjustTable.getColumns().setAll(List.of(dCol, mCol, lCol, bCol, vCol, rCol, uCol));
        adjustTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(adjustTable, Priority.ALWAYS);

        box.getChildren().addAll(new HBox(8, exportBtn), adjustTable);
        return box;
    }

    public void refresh() {
        refreshMedications();
        refreshBatches();
        try {
            stockValueLabel.setText("Valeur du stock vendable (cout d'achat) : "
                    + currencyService.formatBase(medDao.computeStockValueBase()));
        } catch (Exception e) {
            stockValueLabel.setText("");
        }
        refreshCountSheet();
        try {
            adjustTable.setItems(FXCollections.observableArrayList(medDao.findAdjustments(300)));
        } catch (Exception ignored) {
        }
    }
}
