package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.dao.SettingsAndCurrencyDao;
import com.papaver.pharma.model.Currency;
import com.papaver.pharma.model.User;
import com.papaver.pharma.service.OfflineSyncService;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainShell {
    private final SettingsAndCurrencyDao settingsDao = new SettingsAndCurrencyDao();
    private final OfflineSyncService offlineSyncService = new OfflineSyncService();

    private final BorderPane root = new BorderPane();
    private final StackPane contentArea = new StackPane();
    private final List<Button> navButtons = new ArrayList<>();

    private final Label statusPill = new Label();
    private final Button syncBtn = new Button("Synchroniser (0)");
    private final ToggleButton offlineToggle = new ToggleButton("Passer hors-ligne");
    private final AtomicBoolean statusCheckRunning = new AtomicBoolean(false);
    private Timeline statusTimer;
    private final ComboBox<Currency> currencyQuickCombo = new ComboBox<>();
    private final Label pharmacyHeaderLabel = new Label();

    private final DashboardView dashboardView;
    private final PosView posView;
    private final InventoryView inventoryView;
    private final PatientsInsuranceView patientsInsuranceView;
    private final SuppliersOrdersView suppliersOrdersView;
    private final SalesHistoryView salesHistoryView;
    private final SettingsView settingsView;
    private final CashRegisterView cashRegisterView;
    private final ReportsView reportsView;

    private final Runnable onLogout;

    public MainShell(Runnable onLogout) {
        this.onLogout = onLogout;
        this.dashboardView = new DashboardView();
        this.posView = new PosView(this::onDataMutated);
        this.inventoryView = new InventoryView();
        this.patientsInsuranceView = new PatientsInsuranceView();
        this.suppliersOrdersView = new SuppliersOrdersView();
        this.salesHistoryView = new SalesHistoryView();
        this.settingsView = new SettingsView(this::onSettingsUpdated);
        this.cashRegisterView = new CashRegisterView(() -> posView.refresh());
        this.reportsView = new ReportsView();
    }

    public Parent createView() {
        loadInitialSessionSettings();

        VBox sidebar = buildSidebar();
        HBox topbar = buildTopbar();

        root.setLeft(sidebar);
        BorderPane centerWrapper = new BorderPane();
        centerWrapper.setTop(topbar);
        centerWrapper.setCenter(contentArea);
        root.setCenter(centerWrapper);

        // Ouvre directement sur le Point de Vente (POS) pour la reactivite au comptoir
        switchToPos();
        refreshStatusBar();
        startStatusTimer();
        return root;
    }

    private VBox buildSidebar() {
        VBox sidebar = new VBox(6);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(235);

        VBox logoCard = new VBox(6);
        logoCard.setAlignment(Pos.CENTER);
        logoCard.setStyle("-fx-background-color: #FFFFFF; -fx-background-radius: 8; -fx-padding: 6;");
        try (InputStream in = getClass().getResourceAsStream("/images/papaver-logo.jpg")) {
            if (in != null) {
                ImageView iv = new ImageView(new Image(in));
                iv.setFitWidth(196);
                iv.setPreserveRatio(true);
                iv.setSmooth(true);
                logoCard.getChildren().add(iv);
            }
        } catch (Exception ignored) {
        }

        Label brand = new Label("PHARMACIE PAPAVER");
        brand.getStyleClass().add("brand-title");
        Label sub = new Label("Dr NGUEYANOUBA K. IDDO");
        sub.getStyleClass().add("brand-subtitle");

        Button btnPos = navButton("Point de Vente (POS)", this::switchToPos);
        Button btnCash = navButton("Caisse & Cloture", this::switchToCash);
        Button btnDash = navButton("Tableau de Bord", this::switchToDashboard);
        Button btnRep = navButton("Rapports & Analyses", this::switchToReports);
        btnRep.setDisable(!com.papaver.pharma.service.AuthService.canManageSettings(AppSession.getCurrentUser()));
        Button btnInv = navButton("Stocks & Inventaire", this::switchToInventory);
        Button btnPat = navButton("Patients & Assurances", this::switchToPatients);
        Button btnSup = navButton("Grossistes & Commandes", this::switchToSuppliers);
        Button btnHist = navButton("Historique & Tickets", this::switchToHistory);
        Button btnSet = navButton("Parametres & Devises", this::switchToSettings);

        VBox spacer = new VBox();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        User user = AppSession.getCurrentUser();
        Label userLbl = new Label(user != null ? user.getFullName() : "");
        userLbl.setStyle("-fx-text-fill: #FFFFFF; -fx-font-weight: bold; -fx-font-size: 12px;");
        userLbl.setWrapText(true);
        Label roleLbl = new Label(user != null ? user.getRole().getLabel() : "");
        roleLbl.setStyle("-fx-text-fill: #A7F3D0; -fx-font-size: 11px;");

        Button logoutBtn = new Button("Deconnexion");
        logoutBtn.getStyleClass().add("btn-secondary");
        logoutBtn.setMaxWidth(Double.MAX_VALUE);
        logoutBtn.setOnAction(e -> {
            AppSession.clear();
            onLogout.run();
        });

        sidebar.getChildren().addAll(
                logoCard, brand, sub, new Separator(),
                btnPos, btnCash, btnDash, btnRep, btnInv, btnPat, btnSup, btnHist, btnSet,
                spacer, new Separator(), userLbl, roleLbl, logoutBtn
        );
        return sidebar;
    }

    private HBox buildTopbar() {
        HBox bar = new HBox(12);
        bar.getStyleClass().add("topbar");
        bar.setAlignment(Pos.CENTER_LEFT);

        pharmacyHeaderLabel.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-text-fill: #004E6A;");

        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        currencyQuickCombo.setPrefWidth(180);
        currencyQuickCombo.setOnAction(e -> {
            Currency sel = currencyQuickCombo.getValue();
            if (sel != null) {
                AppSession.setActiveCurrency(sel);
                posView.refresh();
                dashboardView.refresh();
            }
        });

        offlineToggle.setSelected(AppSession.isForceOfflineMode());
        offlineToggle.setOnAction(e -> {
            AppSession.setForceOfflineMode(offlineToggle.isSelected());
            refreshStatusBar();
        });
        updateOfflineToggle();

        syncBtn.setOnAction(e -> syncOfflineQueue());
        statusPill.setTooltip(tooltip("Etat de la connexion a la base de donnees MySQL. "
                + "Hors-ligne, les ventes restent enregistrees sur ce poste et seront envoyees plus tard."));

        bar.getChildren().addAll(
                pharmacyHeaderLabel, spacer,
                new Label("Devise :"), currencyQuickCombo,
                offlineToggle, syncBtn, statusPill
        );
        return bar;
    }

    private Button navButton(String text, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("nav-button");
        b.setOnAction(e -> {
            navButtons.forEach(nb -> nb.getStyleClass().remove("nav-button-active"));
            b.getStyleClass().add("nav-button-active");
            action.run();
        });
        navButtons.add(b);
        return b;
    }

    private void switchToPos() {
        setActiveNav(0);
        contentArea.getChildren().setAll(posView.createView());
    }

    private void switchToCash() {
        setActiveNav(1);
        contentArea.getChildren().setAll(cashRegisterView.createView());
    }

    private void switchToReports() {
        setActiveNav(3);
        contentArea.getChildren().setAll(reportsView.createView());
    }

    private void switchToDashboard() {
        setActiveNav(2);
        contentArea.getChildren().setAll(dashboardView.createView());
    }

    private void switchToInventory() {
        setActiveNav(4);
        contentArea.getChildren().setAll(inventoryView.createView());
    }

    private void switchToPatients() {
        setActiveNav(5);
        contentArea.getChildren().setAll(patientsInsuranceView.createView());
    }

    private void switchToSuppliers() {
        setActiveNav(6);
        contentArea.getChildren().setAll(suppliersOrdersView.createView());
    }

    private void switchToHistory() {
        setActiveNav(7);
        contentArea.getChildren().setAll(salesHistoryView.createView());
    }

    private void switchToSettings() {
        setActiveNav(8);
        contentArea.getChildren().setAll(settingsView.createView());
    }

    private void setActiveNav(int idx) {
        for (int i = 0; i < navButtons.size(); i++) {
            navButtons.get(i).getStyleClass().remove("nav-button-active");
            if (i == idx) {
                navButtons.get(i).getStyleClass().add("nav-button-active");
            }
        }
    }

    private void loadInitialSessionSettings() {
        try {
            var settings = settingsDao.getPharmacySettings();
            AppSession.setPharmacySettings(settings);
            pharmacyHeaderLabel.setText(settings.getPharmacyName());

            List<Currency> currencies = settingsDao.findAllCurrencies(true);
            currencyQuickCombo.setItems(FXCollections.observableArrayList(currencies));
            currencies.stream()
                    .filter(c -> c.getCode().equals(settings.getDefaultCurrencyCode()))
                    .findFirst()
                    .ifPresent(c -> {
                        AppSession.setActiveCurrency(c);
                        currencyQuickCombo.setValue(c);
                    });
        } catch (Exception e) {
            pharmacyHeaderLabel.setText("Pharmacie Papaver Centrale");
        }
    }

    private void onDataMutated() {
        refreshStatusBar();
    }

    private void onSettingsUpdated() {
        loadInitialSessionSettings();
        posView.refresh();
    }

    private void syncOfflineQueue() {
        try {
            if (AppSession.isForceOfflineMode()) {
                UiUtils.showError("Mode Hors-Ligne", "Desactivez d'abord le mode hors-ligne pour synchroniser avec MySQL.");
                return;
            }
            int synced = offlineSyncService.syncPendingSales();
            refreshStatusBar();
            posView.refresh();
            UiUtils.showInfo("Synchronisation terminee", synced + " vente(s) hors-ligne synchronisee(s) vers MySQL.");
        } catch (Exception e) {
            UiUtils.showError("Echec synchronisation", e.getMessage());
        }
    }

    /** Verifie MySQL et la file hors-ligne en arriere-plan pour ne jamais bloquer l'ecran. */
    private void refreshStatusBar() {
        updateOfflineToggle();
        if (!statusCheckRunning.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            boolean reachable = false;
            int pending = 0;
            try {
                reachable = DatabaseConfig.isDatabaseReachable();
                pending = offlineSyncService.getPendingCount();
            } catch (Exception ignored) {
                // l'etat affiche restera "hors-ligne"
            } finally {
                statusCheckRunning.set(false);
            }
            boolean r = reachable;
            int p = pending;
            Platform.runLater(() -> applyStatus(r, p));
        }, "papaver-status-check");
        t.setDaemon(true);
        t.start();
    }

    private void startStatusTimer() {
        if (statusTimer != null) {
            statusTimer.stop();
        }
        statusTimer = new Timeline(new KeyFrame(Duration.seconds(15), e -> refreshStatusBar()));
        statusTimer.setCycleCount(Timeline.INDEFINITE);
        statusTimer.play();
    }

    private void updateOfflineToggle() {
        boolean forced = AppSession.isForceOfflineMode();
        offlineToggle.setSelected(forced);
        offlineToggle.setText(forced ? "Revenir en ligne" : "Passer hors-ligne");
        offlineToggle.getStyleClass().removeAll("btn-secondary", "btn-offline-active");
        offlineToggle.getStyleClass().add(forced ? "btn-offline-active" : "btn-secondary");
        offlineToggle.setTooltip(tooltip(forced
                ? "Le mode hors-ligne est active : les ventes sont gardees sur ce poste. Cliquez pour reutiliser MySQL."
                : "Continuer a vendre sans MySQL (coupure reseau, panne du serveur). Les ventes seront synchronisees ensuite."));
    }

    private void applyStatus(boolean reachable, int pending) {
        boolean forced = AppSession.isForceOfflineMode();
        syncBtn.getStyleClass().removeAll("btn-warning", "sync-ok", "sync-waiting");
        if (pending == 0) {
            syncBtn.setText("\u2713 Tout est synchronise");
            syncBtn.getStyleClass().add("sync-ok");
            syncBtn.setDisable(true);
            syncBtn.setTooltip(tooltip("Aucune vente en attente : toutes les ventes sont enregistrees dans MySQL."));
        } else if (reachable) {
            syncBtn.setText("Synchroniser " + pending + " vente" + (pending > 1 ? "s" : ""));
            syncBtn.getStyleClass().add("btn-warning");
            syncBtn.setDisable(false);
            syncBtn.setTooltip(tooltip(pending + " vente(s) faite(s) hors-ligne attendent d'etre envoyees dans MySQL. Cliquez pour les envoyer."));
        } else {
            syncBtn.setText(pending + " vente" + (pending > 1 ? "s" : "") + " en attente");
            syncBtn.getStyleClass().add("sync-waiting");
            syncBtn.setDisable(true);
            syncBtn.setTooltip(tooltip(forced
                    ? "Ces ventes seront envoyees dans MySQL des que vous reviendrez en ligne."
                    : "MySQL est injoignable. Ces ventes seront envoyees des que la connexion reviendra."));
        }

        if (reachable) {
            statusPill.setText("\u25CF MySQL en ligne");
            statusPill.getStyleClass().setAll("pill-online");
        } else {
            statusPill.setText(forced ? "\u25CF Hors-ligne (volontaire)" : "\u25CF MySQL injoignable");
            statusPill.getStyleClass().setAll("pill-offline");
        }
    }

    private static Tooltip tooltip(String text) {
        Tooltip t = new Tooltip(text);
        t.setWrapText(true);
        t.setMaxWidth(320);
        t.setShowDelay(Duration.millis(300));
        return t;
    }
}
