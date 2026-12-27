package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppInfo;
import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.license.LicenseService;
import com.papaver.pharma.update.UpdateService;
import com.papaver.pharma.update.UpdateUi;
import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.dao.SettingsAndCurrencyDao;
import com.papaver.pharma.model.Currency;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.model.User;
import com.papaver.pharma.service.AuthService;
import com.papaver.pharma.service.OfflineSyncService;
import com.papaver.pharma.service.StockAlertTracker;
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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class MainShell {
    private final SettingsAndCurrencyDao settingsDao = new SettingsAndCurrencyDao();
    private final OfflineSyncService offlineSyncService = new OfflineSyncService();

    private final BorderPane root = new BorderPane();
    private final StackPane contentArea = new StackPane();
    private final List<Button> navButtons = new ArrayList<>();

    private final Label statusPill = new Label();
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

    private final LicenseService license;
    private final UpdateService updates;
    private final VBox bannerArea = new VBox();
    private final HBox licenceBanner = new HBox(12);
    private final HBox updateBanner = new HBox(12);
    private final HBox stockBanner = new HBox(12);
    private final MedicationAndBatchDao medDao = new MedicationAndBatchDao();
    private final StockAlertTracker stockAlerts = new StockAlertTracker();
    private Button inventoryButton;
    private boolean loggedOut;
    private Timeline updateTimer;

    public MainShell(Runnable onLogout, LicenseService license, UpdateService updates) {
        this.license = license;
        this.updates = updates;
        this.onLogout = onLogout;
        this.dashboardView = new DashboardView();
        this.posView = new PosView(this::onDataMutated);
        this.inventoryView = new InventoryView();
        this.patientsInsuranceView = new PatientsInsuranceView();
        this.suppliersOrdersView = new SuppliersOrdersView();
        this.salesHistoryView = new SalesHistoryView();
        this.settingsView = new SettingsView(this::onSettingsUpdated, this::logout);
        this.cashRegisterView = new CashRegisterView(() -> posView.refresh());
        this.reportsView = new ReportsView();
    }

    public Parent createView() {
        loadInitialSessionSettings();

        VBox sidebar = buildSidebar();
        HBox topbar = buildTopbar();

        root.setLeft(sidebar);
        BorderPane centerWrapper = new BorderPane();
        bannerArea.getChildren().addAll(stockBanner, updateBanner, licenceBanner, topbar);
        hideStockBanner();
        refreshLicenceBanner();
        updateBanner.setVisible(false);
        updateBanner.setManaged(false);
        centerWrapper.setTop(bannerArea);
        centerWrapper.setCenter(contentArea);
        root.setCenter(centerWrapper);

        // Premier ecran autorise : le point de vente pour ceux qui vendent, sinon le tableau de bord.
        navButtons.get(0).fire();
        refreshStatusBar();
        startStatusTimer();
        startUpdateTimer();
        return root;
    }

    private VBox buildSidebar() {
        VBox sidebar = new VBox(8);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(238);
        sidebar.setMinWidth(238);

        HBox logo = new HBox();
        logo.setAlignment(Pos.CENTER);
        try (InputStream in = getClass().getResourceAsStream("/images/iddopharm-wordmark.png")) {
            if (in != null) {
                ImageView iv = new ImageView(new Image(in));
                iv.setFitWidth(200);
                iv.setPreserveRatio(true);
                iv.setSmooth(true);
                logo.getChildren().add(iv);
            }
        } catch (Exception ignored) {
        }

        User user = AppSession.getCurrentUser();
        boolean sells = AuthService.canSell(user);
        VBox nav = new VBox(2);
        addSection(nav, sells, "VENTE");
        addNav(nav, sells, "Point de vente", Icons.CART, posView::createView);
        addNav(nav, sells, "Caisse", Icons.CASH, cashRegisterView::createView);
        addNav(nav, sells, "Historique des ventes", Icons.HISTORY, salesHistoryView::createView);
        addNav(nav, sells, "Patients et assurances", Icons.PEOPLE, patientsInsuranceView::createView);
        addSection(nav, true, "GESTION");
        addNav(nav, true, "Tableau de bord", Icons.DASHBOARD, dashboardView::createView);
        inventoryButton = addNav(nav, true, "Stocks", Icons.BOX, inventoryView::createView);
        addNav(nav, AuthService.canManageInventory(user), "Grossistes", Icons.TRUCK,
                suppliersOrdersView::createView);
        addNav(nav, true, "Rapports", Icons.CHART, reportsView::createView);
        addSection(nav, AuthService.canManageSettings(user), "ADMINISTRATION");
        addNav(nav, AuthService.canManageSettings(user), "Paramètres", Icons.SETTINGS, settingsView::createView);

        // Le menu defile si la fenetre est trop basse : le compte et la deconnexion restent visibles.
        ScrollPane scroll = new ScrollPane(nav);
        scroll.getStyleClass().add("sidebar-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        String name = user != null ? user.getFullName() : "";
        Label avatar = new Label(initials(name));
        avatar.getStyleClass().add("user-avatar");
        Label userLbl = new Label(name);
        userLbl.getStyleClass().add("user-name");
        userLbl.setTooltip(tooltip(name));
        Label roleLbl = new Label(user != null ? user.getRole().getLabel() : "");
        roleLbl.getStyleClass().add("user-role");
        VBox who = new VBox(userLbl, roleLbl);
        who.setMinWidth(0);
        HBox identity = new HBox(10, avatar, who);
        identity.setAlignment(Pos.CENTER_LEFT);

        Button logoutBtn = new Button("Déconnexion", Icons.of(Icons.LOGOUT, "nav-icon"));
        logoutBtn.setMaxWidth(Double.MAX_VALUE);
        logoutBtn.setOnAction(e -> logout());
        VBox userCard = new VBox(10, identity, logoutBtn);
        userCard.getStyleClass().add("user-card");

        sidebar.getChildren().addAll(logo, scroll, userCard);
        return sidebar;
    }

    private static String initials(String name) {
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].isEmpty() ? "?" : parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase(Locale.FRENCH);
    }

    private void addSection(VBox nav, boolean allowed, String text) {
        if (allowed) {
            Label l = new Label(text);
            l.getStyleClass().add("nav-section");
            nav.getChildren().add(l);
        }
    }

    private void logout() {
        loggedOut = true;
        if (statusTimer != null) {
            statusTimer.stop();
        }
        if (updateTimer != null) {
            updateTimer.stop();
        }
        AppSession.clear();
        onLogout.run();
    }

    private HBox buildTopbar() {
        HBox bar = new HBox(12);
        bar.getStyleClass().add("topbar");
        bar.setAlignment(Pos.CENTER_LEFT);

        pharmacyHeaderLabel.getStyleClass().add("topbar-title");
        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH));
        Label date = new Label(today.substring(0, 1).toUpperCase(Locale.FRENCH) + today.substring(1));
        date.getStyleClass().add("topbar-date");
        VBox heading = new VBox(pharmacyHeaderLabel, date);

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

        // N'apparait qu'en cas de probleme (MySQL injoignable ou ventes en attente d'envoi).
        statusPill.setVisible(false);
        statusPill.setManaged(false);
        statusPill.setTooltip(tooltip("Les ventes faites pendant une coupure de la base MySQL sont gardees sur ce poste "
                + "et envoyees automatiquement des que la connexion revient."));

        bar.getChildren().addAll(
                heading, spacer,
                new Label("Devise :"), currencyQuickCombo,
                statusPill
        );
        return bar;
    }

    /** Ajoute une entree de menu ; un ecran interdit au role connecte n'apparait pas du tout. */
    private Button addNav(VBox nav, boolean allowed, String text, String icon, Supplier<Parent> view) {
        Button b = new Button(text, Icons.of(icon, "nav-icon"));
        b.getStyleClass().add("nav-button");
        b.setOnAction(e -> {
            navButtons.forEach(nb -> nb.getStyleClass().remove("nav-button-active"));
            b.getStyleClass().add("nav-button-active");
            contentArea.getChildren().setAll(view.get());
        });
        if (allowed) {
            navButtons.add(b);
            nav.getChildren().add(b);
        }
        return b;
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
            pharmacyHeaderLabel.setText("Ma Pharmacie");
        }
    }

    private void onDataMutated() {
        refreshStatusBar();
    }

    private void onSettingsUpdated() {
        loadInitialSessionSettings();
        posView.refresh();
    }

    /** Verifie MySQL et la file hors-ligne en arriere-plan pour ne jamais bloquer l'ecran. */
    private void refreshStatusBar() {
        if (!statusCheckRunning.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            boolean reachable = false;
            int pending = 0;
            List<Medication> critical = null;
            try {
                reachable = DatabaseConfig.isDatabaseReachable();
                pending = offlineSyncService.getPendingCount();
                if (reachable && pending > 0) {
                    int synced = offlineSyncService.syncPendingSales();
                    pending = offlineSyncService.getPendingCount();
                    if (synced > 0) {
                        Platform.runLater(posView::refresh);
                    }
                }
                if (reachable) {
                    int threshold = AppSession.getPharmacySettings().getStockAlertThreshold();
                    critical = medDao.searchMedications("", true).stream()
                            .filter(m -> StockAlertTracker.isCritical(m, threshold))
                            .sorted(Comparator.comparingInt(Medication::getAvailableStock))
                            .toList();
                }
            } catch (Exception ignored) {
                // l'etat affiche restera "hors-ligne"
            } finally {
                statusCheckRunning.set(false);
            }
            boolean r = reachable;
            int p = pending;
            List<Medication> low = critical;
            Platform.runLater(() -> {
                if (loggedOut) {
                    return;
                }
                applyStatus(r, p);
                if (low != null) {
                    applyStockAlerts(low);
                }
                // Essai ou licence termine en cours de session : on attend que le panier soit vide.
                if (license.status().isBlocked() && !posView.hasCart()) {
                    logout();
                }
            });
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

    private void applyStatus(boolean reachable, int pending) {
        boolean problem = !reachable || pending > 0;
        statusPill.setVisible(problem);
        statusPill.setManaged(problem);
        if (!problem) {
            return;
        }
        String waiting = pending > 0 ? " - " + pending + " vente" + (pending > 1 ? "s" : "") + " en attente d'envoi" : "";
        statusPill.setText(reachable ? "\u25CF Envoi des ventes en cours" + waiting : "\u25CF Base MySQL injoignable" + waiting);
        statusPill.getStyleClass().setAll("pill-offline");
    }

    // ------------------------------------------------------------------ alerte de stock faible

    private void applyStockAlerts(List<Medication> critical) {
        boolean isNew = stockAlerts.update(critical);
        if (critical.isEmpty()) {
            hideStockBanner();
            return;
        }
        if (!isNew && !stockBanner.isVisible()) {
            return; // deja vu par l'utilisateur
        }
        int shown = 4;
        String names = critical.stream().limit(shown)
                .map(m -> m.getCommercialName() + (m.getAvailableStock() <= 0 ? " (rupture)" : " (reste " + m.getStockLabel() + ")"))
                .collect(Collectors.joining(", "));
        int others = critical.size() - shown;
        Label label = new Label("Stock faible : " + names
                + (others > 0 ? " et " + others + " autre" + (others > 1 ? "s" : "") : ""));
        label.getStyleClass().add("stock-banner-text");
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(label, Priority.ALWAYS);
        Button see = new Button("Voir les stocks");
        see.getStyleClass().add("btn-danger");
        see.setMinWidth(Region.USE_PREF_SIZE);
        see.setOnAction(e -> {
            hideStockBanner();
            inventoryButton.fire();
        });
        Button close = new Button("J'ai vu");
        close.getStyleClass().add("btn-secondary");
        close.setMinWidth(Region.USE_PREF_SIZE);
        close.setOnAction(e -> hideStockBanner());
        stockBanner.getStyleClass().setAll("stock-banner");
        stockBanner.setAlignment(Pos.CENTER_LEFT);
        stockBanner.getChildren().setAll(label, see, close);
        stockBanner.setVisible(true);
        stockBanner.setManaged(true);
        if (isNew) {
            AlertSound.play();
        }
    }

    private void hideStockBanner() {
        stockBanner.setVisible(false);
        stockBanner.setManaged(false);
    }

    // ------------------------------------------------------------------ licence et mises a jour

    private void refreshLicenceBanner() {
        LicenseService.Status status = license.status();
        licenceBanner.getChildren().clear();
        licenceBanner.getStyleClass().setAll("licence-banner");
        licenceBanner.setAlignment(Pos.CENTER_LEFT);
        boolean show = status.needsBanner();
        licenceBanner.setVisible(show);
        licenceBanner.setManaged(show);
        if (!show) {
            return;
        }
        String text = status.kind() == LicenseService.Kind.TRIAL
                ? "Version d'essai : " + status.daysLeft() + " jour" + (status.daysLeft() > 1 ? "s" : "")
                + " restant" + (status.daysLeft() > 1 ? "s" : "") + ". Activez une licence pour continuer ensuite."
                : "Votre licence se termine dans " + status.daysLeft() + " jour" + (status.daysLeft() > 1 ? "s" : "")
                + ". Pensez a la renouveler.";
        Label label = new Label(text);
        label.getStyleClass().add("licence-banner-text");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button activate = new Button(status.kind() == LicenseService.Kind.TRIAL ? "Activer" : "Renouveler");
        activate.getStyleClass().add("btn-warning");
        activate.setOnAction(e -> ActivationView.showDialog(licenceBanner.getScene().getWindow(), license,
                license.status(), this::refreshLicenceBanner));
        licenceBanner.getChildren().addAll(label, spacer, activate);
    }

    /** Une nouvelle version est disponible pendant qu'une session est ouverte. */
    public void showUpdateAvailable(UpdateService.Release release) {
        updateBanner.getChildren().clear();
        updateBanner.getStyleClass().setAll("update-banner");
        updateBanner.setAlignment(Pos.CENTER_LEFT);
        Label label = new Label("Nouvelle version " + release.version() + " prete a installer (version actuelle "
                + AppInfo.version() + "). Elle s'installera au prochain demarrage.");
        label.getStyleClass().add("update-banner-text");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button now = new Button("Mettre a jour maintenant");
        now.getStyleClass().add("btn-primary");
        now.setOnAction(e -> {
            if (UiUtils.confirm("Mettre a jour", "L'application va se fermer quelques instants pour installer la version "
                    + release.version() + ". Terminez d'abord la vente en cours. Continuer ?")) {
                UpdateUi.installNow(updateBanner.getScene().getWindow(), updates, release);
            }
        });
        updateBanner.getChildren().addAll(label, spacer, now);
        updateBanner.setVisible(true);
        updateBanner.setManaged(true);
    }

    /** Verifie les nouvelles versions toutes les 6 heures pendant la session. */
    private void startUpdateTimer() {
        updateTimer = new Timeline(new KeyFrame(Duration.hours(6), e -> {
            Thread t = new Thread(() -> updates.findNewer()
                    .ifPresent(r -> UpdateUi.downloadInBackground(updates, r, msi -> showUpdateAvailable(r))),
                    "papaver-update-check");
            t.setDaemon(true);
            t.start();
        }));
        updateTimer.setCycleCount(Timeline.INDEFINITE);
        updateTimer.play();
    }

    private static Tooltip tooltip(String text) {
        Tooltip t = new Tooltip(text);
        t.setWrapText(true);
        t.setMaxWidth(320);
        t.setShowDelay(Duration.millis(300));
        return t;
    }
}
