package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.dao.SupplierAndOrderDao;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.PurchaseOrder;
import com.papaver.pharma.model.Supplier;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class SuppliersOrdersView {
    private final SupplierAndOrderDao dao = new SupplierAndOrderDao();
    private final MedicationAndBatchDao medDao = new MedicationAndBatchDao();
    private final SaleAndAuditDao auditDao = new SaleAndAuditDao();
    private final CurrencyService currencyService = new CurrencyService();

    private final TableView<PurchaseOrder> ordersTable = new TableView<>();
    private final TableView<Supplier> suppliersTable = new TableView<>();

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));

        Label title = new Label("Grossistes & Approvisionnements");
        title.getStyleClass().add("page-title");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);

        tabs.getTabs().addAll(
                new Tab("Commandes Grossistes", buildOrdersTab()),
                new Tab("Repertoire Grossistes", buildSuppliersTab())
        );

        root.getChildren().addAll(title, tabs);
        refresh();
        return root;
    }

    private VBox buildOrdersTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        boolean canEdit = AuthService.canManageInventory(AppSession.getCurrentUser());

        Button newOrderBtn = new Button("+ Nouvelle Commande");
        newOrderBtn.getStyleClass().add("btn-primary");
        newOrderBtn.setDisable(!canEdit);
        newOrderBtn.setOnAction(e -> showNewOrderDialog());

        Button receiveBtn = new Button("Receptionner en Stock");
        receiveBtn.getStyleClass().add("btn-warning");
        receiveBtn.setDisable(!canEdit);
        receiveBtn.setOnAction(e -> receiveSelectedOrder());

        HBox bar = new HBox(8, newOrderBtn, receiveBtn);

        TableColumn<PurchaseOrder, String> numCol = new TableColumn<>("N° Commande");
        numCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getOrderNumber()));
        TableColumn<PurchaseOrder, String> supCol = new TableColumn<>("Grossiste");
        supCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSupplierName()));
        TableColumn<PurchaseOrder, String> statusCol = new TableColumn<>("Statut");
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));
        TableColumn<PurchaseOrder, String> itemsCol = new TableColumn<>("Lignes");
        itemsCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getItems().size())));
        TableColumn<PurchaseOrder, String> totalCol = new TableColumn<>("Montant Total");
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(
                currencyService.formatBase(c.getValue().getTotalCostBase())));
        TableColumn<PurchaseOrder, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getOrderedAt() != null
                        ? c.getValue().getOrderedAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                        : "-"));

        ordersTable.getColumns().addAll(numCol, supCol, statusCol, itemsCol, totalCol, dateCol);
        ordersTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(ordersTable, Priority.ALWAYS);

        box.getChildren().addAll(bar, ordersTable);
        return box;
    }

    private VBox buildSuppliersTab() {
        VBox box = new VBox(10);
        box.setPadding(new Insets(12));
        box.getStyleClass().add("card");

        boolean canEdit = AuthService.canManageInventory(AppSession.getCurrentUser());

        Button addBtn = new Button("+ Nouveau Grossiste");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setDisable(!canEdit);
        addBtn.setOnAction(e -> showSupplierDialog(null));

        Button editBtn = new Button("Modifier");
        editBtn.getStyleClass().add("btn-secondary");
        editBtn.setDisable(!canEdit);
        editBtn.setOnAction(e -> {
            Supplier sel = suppliersTable.getSelectionModel().getSelectedItem();
            if (sel != null) showSupplierDialog(sel);
        });

        HBox bar = new HBox(8, addBtn, editBtn);

        TableColumn<Supplier, String> codeCol = new TableColumn<>("Code");
        codeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCode()));
        TableColumn<Supplier, String> nameCol = new TableColumn<>("Grossiste");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        TableColumn<Supplier, String> cityCol = new TableColumn<>("Ville");
        cityCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCity()));
        TableColumn<Supplier, String> phoneCol = new TableColumn<>("Telephone");
        phoneCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPhone()));
        TableColumn<Supplier, String> termsCol = new TableColumn<>("Conditions");
        termsCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPaymentTerms()));

        suppliersTable.getColumns().addAll(codeCol, nameCol, cityCol, phoneCol, termsCol);
        suppliersTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(suppliersTable, Priority.ALWAYS);

        box.getChildren().addAll(bar, suppliersTable);
        return box;
    }

    private void showNewOrderDialog() {
        try {
            List<Supplier> suppliers = dao.findAllSuppliers(true);
            List<Medication> meds = medDao.searchMedications("", true);
            if (suppliers.isEmpty() || meds.isEmpty()) {
                UiUtils.showError("Prerequis", "Veuillez enregistrer au moins un grossiste et un medicament.");
                return;
            }

            Dialog<PurchaseOrder> dialog = new Dialog<>();
            dialog.setTitle("Nouvelle Commande Grossiste");
            ButtonType saveBtn = new ButtonType("Creer Commande", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

            VBox content = new VBox(10);
            content.setPadding(new Insets(14));
            content.setPrefWidth(640);

            ComboBox<Supplier> supCombo = new ComboBox<>(FXCollections.observableArrayList(suppliers));
            supCombo.getSelectionModel().selectFirst();
            TextField notesF = new TextField();
            notesF.setPromptText("Notes de livraison / urgence");

            ComboBox<Medication> medCombo = new ComboBox<>(FXCollections.observableArrayList(meds));
            medCombo.getSelectionModel().selectFirst();
            TextField qtyF = new TextField("30");
            qtyF.setPrefWidth(70);
            TextField lotF = new TextField("LOT-" + LocalDate.now().toString().replace("-", ""));
            lotF.setPrefWidth(120);
            DatePicker expPicker = new DatePicker(LocalDate.now().plusMonths(18));

            ObservableList<PurchaseOrder.Item> orderItems = FXCollections.observableArrayList();
            TableView<PurchaseOrder.Item> itemsTable = new TableView<>(orderItems);
            itemsTable.setPrefHeight(180);

            TableColumn<PurchaseOrder.Item, String> mCol = new TableColumn<>("Medicament");
            mCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMedicationName()));
            TableColumn<PurchaseOrder.Item, String> qCol = new TableColumn<>("Qte");
            qCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getQuantityOrdered())));
            TableColumn<PurchaseOrder.Item, String> lCol = new TableColumn<>("Lot prevu");
            lCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getBatchNumber()));
            TableColumn<PurchaseOrder.Item, String> eCol = new TableColumn<>("Peremption");
            eCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getExpiryDate())));
            itemsTable.getColumns().addAll(mCol, qCol, lCol, eCol);
            itemsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

            Button addLineBtn = new Button("+ Ajouter Ligne");
            addLineBtn.getStyleClass().add("btn-secondary");
            addLineBtn.setOnAction(e -> {
                Medication m = medCombo.getValue();
                int q = UiUtils.parseInt(qtyF.getText(), 0);
                if (m != null && q > 0) {
                    PurchaseOrder.Item item = new PurchaseOrder.Item();
                    item.setMedicationId(m.getId());
                    item.setMedicationName(m.getCommercialName());
                    item.setQuantityOrdered(q);
                    item.setUnitCostBase(m.getPurchasePriceBase());
                    item.setBatchNumber(lotF.getText().trim());
                    item.setExpiryDate(expPicker.getValue());
                    orderItems.add(item);
                }
            });

            HBox addBar = new HBox(6, medCombo, qtyF, lotF, expPicker, addLineBtn);
            content.getChildren().addAll(
                    new Label("Grossiste :"), supCombo,
                    new Label("Ajouter un produit :"), addBar,
                    itemsTable,
                    new Label("Notes :"), notesF
            );
            dialog.getDialogPane().setContent(content);

            dialog.setResultConverter(bt -> {
                if (bt == saveBtn && !orderItems.isEmpty() && supCombo.getValue() != null) {
                    PurchaseOrder po = new PurchaseOrder();
                    po.setOrderNumber("PO-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
                    po.setSupplierId(supCombo.getValue().getId());
                    po.setUserId(AppSession.getCurrentUser().getId());
                    po.setStatus(PurchaseOrder.Status.ENVOYEE);
                    po.setNotes(notesF.getText().trim());
                    po.setItems(new ArrayList<>(orderItems));
                    return po;
                }
                return null;
            });

            dialog.showAndWait().ifPresent(po -> {
                try {
                    dao.createPurchaseOrder(po);
                    auditDao.recordAuditLog(AppSession.getCurrentUser().getId(), AppSession.getCurrentUser().getUsername(),
                            "CREATE_PO", "PURCHASE_ORDER", po.getOrderNumber(), "Grossiste ID=" + po.getSupplierId());
                    refresh();
                } catch (Exception e) {
                    UiUtils.showError("Erreur commande", e.getMessage());
                }
            });
        } catch (Exception e) {
            UiUtils.showError("Erreur", e.getMessage());
        }
    }

    private void receiveSelectedOrder() {
        PurchaseOrder sel = ordersTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        if (sel.getStatus() == PurchaseOrder.Status.RECUE) {
            UiUtils.showInfo("Deja recue", "Cette commande est deja en stock.");
            return;
        }
        if (!UiUtils.confirm("Confirmer reception",
                "Receptionner la commande " + sel.getOrderNumber() + " et creer les lots en stock ?")) {
            return;
        }
        try {
            dao.receivePurchaseOrder(sel.getId());
            auditDao.recordAuditLog(AppSession.getCurrentUser().getId(), AppSession.getCurrentUser().getUsername(),
                    "RECEIVE_PO", "PURCHASE_ORDER", sel.getOrderNumber(), "Entree stock automatique");
            UiUtils.showInfo("Reception effectuee", "Les lots ont ete ajoutes au stock.");
            refresh();
        } catch (Exception e) {
            UiUtils.showError("Erreur reception", e.getMessage());
        }
    }

    private void showSupplierDialog(Supplier existing) {
        Dialog<Supplier> dialog = new Dialog<>();
        dialog.setTitle(existing == null ? "Nouveau Grossiste" : "Modifier Grossiste");
        ButtonType saveBtn = new ButtonType("Enregistrer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));

        TextField codeF = new TextField(existing != null ? existing.getCode() : "");
        TextField nameF = new TextField(existing != null ? existing.getName() : "");
        TextField cityF = new TextField(existing != null ? existing.getCity() : "");
        TextField phoneF = new TextField(existing != null ? existing.getPhone() : "");
        TextField emailF = new TextField(existing != null ? existing.getEmail() : "");
        TextField termsF = new TextField(existing != null ? existing.getPaymentTerms() : "30 jours");

        grid.addRow(0, new Label("Code * :"), codeF);
        grid.addRow(1, new Label("Nom * :"), nameF);
        grid.addRow(2, new Label("Ville :"), cityF);
        grid.addRow(3, new Label("Telephone :"), phoneF);
        grid.addRow(4, new Label("Email :"), emailF);
        grid.addRow(5, new Label("Conditions paiement :"), termsF);
        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(bt -> {
            if (bt == saveBtn) {
                Supplier s = existing != null ? existing : new Supplier();
                s.setCode(codeF.getText().trim());
                s.setName(nameF.getText().trim());
                s.setCity(cityF.getText().trim());
                s.setPhone(phoneF.getText().trim());
                s.setEmail(emailF.getText().trim());
                s.setPaymentTerms(termsF.getText().trim());
                s.setActive(true);
                return s;
            }
            return null;
        });

        dialog.showAndWait().ifPresent(s -> {
            if (s.getCode().isBlank() || s.getName().isBlank()) {
                UiUtils.showError("Champs requis", "Code et nom requis.");
                return;
            }
            try {
                dao.saveSupplier(s);
                refresh();
            } catch (Exception e) {
                UiUtils.showError("Erreur grossiste", e.getMessage());
            }
        });
    }

    public void refresh() {
        try {
            ordersTable.setItems(FXCollections.observableArrayList(dao.findAllPurchaseOrders()));
            suppliersTable.setItems(FXCollections.observableArrayList(dao.findAllSuppliers(false)));
        } catch (Exception ignored) {
        }
    }
}
