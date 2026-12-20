package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.model.Sale;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.CurrencyService;
import com.papaver.pharma.service.PosService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;

public class SalesHistoryView {
    private final SaleAndAuditDao saleDao = new SaleAndAuditDao();
    private final PosService posService = new PosService();
    private final CurrencyService currencyService = new CurrencyService();

    private final TableView<Sale> salesTable = new TableView<>();

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));

        Label title = new Label("Historique des Ventes & Tickets");
        title.getStyleClass().add("page-title");

        VBox card = new VBox(10);
        card.getStyleClass().add("card");
        VBox.setVgrow(card, Priority.ALWAYS);

        Button refreshBtn = new Button("Actualiser");
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setOnAction(e -> refresh());

        Button receiptBtn = new Button("Voir Ticket");
        receiptBtn.getStyleClass().add("btn-primary");
        receiptBtn.setOnAction(e -> showSelectedReceipt());

        Button cancelBtn = new Button("Annuler Vente (Retour Stock)");
        cancelBtn.getStyleClass().add("btn-danger");
        cancelBtn.setDisable(!AuthService.canCancelSales(AppSession.getCurrentUser()));
        cancelBtn.setOnAction(e -> cancelSelectedSale());

        HBox bar = new HBox(8, refreshBtn, receiptBtn, cancelBtn);

        TableColumn<Sale, String> recCol = new TableColumn<>("N° Ticket");
        recCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getReceiptNumber() + (c.getValue().isSyncedFromOffline() ? " [Sync]" : "")));
        TableColumn<Sale, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getSoldAt() != null
                        ? c.getValue().getSoldAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                        : "-"));
        TableColumn<Sale, String> patCol = new TableColumn<>("Patient / Assurance");
        patCol.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().getPatientName() != null ? c.getValue().getPatientName() : "Comptoir")
                        + (c.getValue().getInsuranceProviderName() != null
                        ? " (" + c.getValue().getInsuranceProviderName() + ")" : "")));
        TableColumn<Sale, String> payCol = new TableColumn<>("Paiement");
        payCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getPaymentMethod().getLabel()
                        + (c.getValue().getMobileMoneyOperator() != null
                        ? " - " + c.getValue().getMobileMoneyOperator() : "")));
        TableColumn<Sale, String> insAmtCol = new TableColumn<>("Part Assurance");
        insAmtCol.setCellValueFactory(c -> new SimpleStringProperty(
                currencyService.formatBase(c.getValue().getInsuranceCoveredBase())));
        TableColumn<Sale, String> dueCol = new TableColumn<>("Net Patient");
        dueCol.setCellValueFactory(c -> new SimpleStringProperty(
                currencyService.formatBase(c.getValue().getPatientDueBase())));
        TableColumn<Sale, String> statusCol = new TableColumn<>("Statut");
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));

        salesTable.getColumns().setAll(recCol, dateCol, patCol, payCol, insAmtCol, dueCol, statusCol);
        salesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(salesTable, Priority.ALWAYS);

        card.getChildren().addAll(bar, salesTable);
        root.getChildren().addAll(title, card);
        refresh();
        return root;
    }

    private void showSelectedReceipt() {
        Sale sel = salesTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        String text = posService.formatReceipt(sel, AppSession.getPharmacySettings(), AppSession.getActiveCurrency());
        UiUtils.showReceiptDialog("Ticket " + sel.getReceiptNumber(), text);
    }

    private void cancelSelectedSale() {
        Sale sel = salesTable.getSelectionModel().getSelectedItem();
        if (sel == null) {
            return;
        }
        if (sel.getStatus() == Sale.Status.ANNULEE) {
            UiUtils.showInfo("Deja annulee", "Cette vente est deja annulee.");
            return;
        }
        if (!UiUtils.confirm("Annuler la vente",
                "Confirmer l'annulation du ticket " + sel.getReceiptNumber() + " et la remise en stock des lots ?")) {
            return;
        }
        try {
            saleDao.cancelSaleAndRestoreStock(sel.getId());
            saleDao.recordAuditLog(
                    AppSession.getCurrentUser().getId(),
                    AppSession.getCurrentUser().getUsername(),
                    "CANCEL_SALE",
                    "SALE",
                    sel.getReceiptNumber(),
                    "Vente annulee et stock restaure");
            refresh();
        } catch (Exception e) {
            UiUtils.showError("Erreur annulation", e.getMessage());
        }
    }

    public void refresh() {
        try {
            salesTable.setItems(FXCollections.observableArrayList(saleDao.findRecentSales(100)));
        } catch (Exception ignored) {
        }
    }
}
