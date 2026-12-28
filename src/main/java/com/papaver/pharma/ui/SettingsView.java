package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.dao.SettingsAndCurrencyDao;
import com.papaver.pharma.dao.UserDao;
import com.papaver.pharma.model.Currency;
import com.papaver.pharma.model.PharmacySettings;
import com.papaver.pharma.model.Role;
import com.papaver.pharma.model.User;
import com.papaver.pharma.service.AuthService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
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
import java.util.List;

public class SettingsView {
    private final SettingsAndCurrencyDao settingsDao = new SettingsAndCurrencyDao();
    private final UserDao userDao = new UserDao();
    private final AuthService authService = new AuthService();
    private final Runnable onSettingsUpdatedCallback;

    private final TextField pharmacyNameF = new TextField();
    private final TextField addressF = new TextField();
    private final TextField phoneF = new TextField();
    private final TextField taxIdF = new TextField();
    private final TextField footerF = new TextField();
    private final TextField stockAlertF = new TextField();
    private final ComboBox<Currency> defaultCurrencyCombo = new ComboBox<>();

    private final TableView<Currency> currencyTable = new TableView<>();
    private final TableView<User> userTable = new TableView<>();

    private final BackupView backupView;

    /** @param onDatabaseReplaced appele apres un import de base : il faut se reconnecter */
    public SettingsView(Runnable onSettingsUpdatedCallback, Runnable onDatabaseReplaced) {
        this.backupView = new BackupView(onDatabaseReplaced);
        this.onSettingsUpdatedCallback = onSettingsUpdatedCallback;
    }

    public Parent createView() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(18));

        Label title = new Label("Parametres Officine, Multi-Devises & Utilisateurs");
        title.getStyleClass().add("page-title");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);

        tabs.getTabs().addAll(
                new Tab("Officine & MySQL", buildPharmacyTab()),
                new Tab("Devises & Taux", buildCurrencyTab()),
                new Tab("Equipe & Roles", buildUsersTab()),
                new Tab("Sauvegarde", backupView.createView())
        );

        root.getChildren().addAll(title, tabs);
        refresh();
        return root;
    }

    private VBox buildPharmacyTab() {
        VBox card = new VBox(12);
        card.setPadding(new Insets(16));
        card.getStyleClass().add("card");

        boolean canEdit = AuthService.canManageSettings(AppSession.getCurrentUser());

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.addRow(0, new Label("Nom de la Pharmacie :"), pharmacyNameF);
        grid.addRow(1, new Label("Adresse :"), addressF);
        grid.addRow(2, new Label("Telephone :"), phoneF);
        grid.addRow(3, new Label("NIF / RCCM :"), taxIdF);
        grid.addRow(4, new Label("Devise principale :"), defaultCurrencyCombo);
        grid.addRow(5, new Label("Pied de ticket :"), footerF);
        grid.addRow(6, new Label("Alerte sonore à partir de (boîtes restantes) :"), stockAlertF);

        Button saveBtn = new Button("Enregistrer Parametres");
        saveBtn.getStyleClass().add("btn-primary");
        saveBtn.setDisable(!canEdit);
        saveBtn.setOnAction(e -> savePharmacySettings());

        Button mysqlBtn = new Button("Configurer Connexion MySQL...");
        mysqlBtn.getStyleClass().add("btn-secondary");
        mysqlBtn.setDisable(!canEdit);
        mysqlBtn.setOnAction(e -> UiUtils.showDbConfigDialog());

        HBox actions = new HBox(10, saveBtn, mysqlBtn);
        card.getChildren().addAll(grid, actions);
        return card;
    }

    private VBox buildCurrencyTab() {
        VBox card = new VBox(10);
        card.setPadding(new Insets(12));
        card.getStyleClass().add("card");

        boolean canEdit = AuthService.canManageSettings(AppSession.getCurrentUser());
        Button addBtn = new Button("+ Ajouter / Modifier Devise");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setDisable(!canEdit);
        addBtn.setOnAction(e -> showCurrencyDialog(currencyTable.getSelectionModel().getSelectedItem()));

        TableColumn<Currency, String> codeCol = new TableColumn<>("Code");
        codeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getCode()));
        TableColumn<Currency, String> nameCol = new TableColumn<>("Devise");
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        TableColumn<Currency, String> symCol = new TableColumn<>("Symbole");
        symCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getSymbol()));
        TableColumn<Currency, String> rateCol = new TableColumn<>("Taux / Base (1 unit)");
        rateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getExchangeRateToBase().toPlainString()));
        TableColumn<Currency, String> decCol = new TableColumn<>("Decimales");
        decCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().getDecimalPlaces())));

        currencyTable.getColumns().setAll(codeCol, nameCol, symCol, rateCol, decCol);
        currencyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(currencyTable, Priority.ALWAYS);

        card.getChildren().addAll(addBtn, currencyTable);
        return card;
    }

    private VBox buildUsersTab() {
        VBox card = new VBox(10);
        card.setPadding(new Insets(12));
        card.getStyleClass().add("card");

        boolean isAdmin = AppSession.getCurrentUser() != null
                && AppSession.getCurrentUser().getRole() == Role.ADMIN;

        Button addBtn = new Button("+ Nouvel utilisateur");
        addBtn.getStyleClass().add("btn-primary");
        addBtn.setDisable(!isAdmin);
        addBtn.setOnAction(e -> showCreateUserDialog());

        Button recoveryBtn = new Button("Mot de passe oublié : mes informations");
        recoveryBtn.getStyleClass().add("btn-secondary");
        recoveryBtn.setDisable(!isAdmin);
        recoveryBtn.setOnAction(e -> AccountForms.completeRecovery(recoveryBtn.getScene().getWindow(),
                AppSession.getCurrentUser()));

        Button editBtn = new Button("Modifier");
        editBtn.getStyleClass().add("btn-secondary");
        editBtn.disableProperty().bind(userTable.getSelectionModel().selectedItemProperty().isNull().or(
                javafx.beans.binding.Bindings.createBooleanBinding(() -> !isAdmin)));
        userTable.setRowFactory(tv -> {
            javafx.scene.control.TableRow<User> row = new javafx.scene.control.TableRow<>();
            row.setOnMouseClicked(ev -> {
                if (isAdmin && ev.getClickCount() == 2 && !row.isEmpty()) {
                    showEditUserDialog(row.getItem());
                }
            });
            return row;
        });
        editBtn.setOnAction(e -> showEditUserDialog(userTable.getSelectionModel().getSelectedItem()));

        TableColumn<User, String> uCol = new TableColumn<>("Identifiant");
        uCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getUsername()));
        TableColumn<User, String> nCol = new TableColumn<>("Nom complet");
        nCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFullName()));
        TableColumn<User, String> rCol = new TableColumn<>("Role");
        rCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getRole().getLabel()));
        TableColumn<User, String> sCol = new TableColumn<>("Statut");
        sCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().isActive() ? "Actif" : "Desactive"));

        userTable.getColumns().setAll(uCol, nCol, rCol, sCol);
        userTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        VBox.setVgrow(userTable, Priority.ALWAYS);

        Label hint = new Label(isAdmin
                ? "Créez un compte par personne. Un compte désactivé ne peut plus se connecter, mais son historique reste."
                : "Seul un administrateur peut gérer les comptes.");
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #5C6F80;");
        card.getChildren().addAll(new HBox(8, addBtn, editBtn, recoveryBtn), hint, userTable);
        return card;
    }

    private void savePharmacySettings() {
        try {
            PharmacySettings s = AppSession.getPharmacySettings();
            s.setPharmacyName(pharmacyNameF.getText().trim());
            s.setAddress(addressF.getText().trim());
            s.setPhone(phoneF.getText().trim());
            s.setTaxId(taxIdF.getText().trim());
            s.setReceiptFooter(footerF.getText().trim());
            s.setStockAlertThreshold(Math.max(0, UiUtils.parseInt(stockAlertF.getText(), s.getStockAlertThreshold())));
            if (defaultCurrencyCombo.getValue() != null) {
                s.setDefaultCurrencyCode(defaultCurrencyCombo.getValue().getCode());
                AppSession.setActiveCurrency(defaultCurrencyCombo.getValue());
            }
            settingsDao.updatePharmacySettings(s);
            AppSession.setPharmacySettings(s);
            if (onSettingsUpdatedCallback != null) {
                onSettingsUpdatedCallback.run();
            }
            UiUtils.showInfo("Parametres enregistres", "Configuration de l'officine mise a jour.");
        } catch (Exception e) {
            UiUtils.showError("Erreur sauvegarde", e.getMessage());
        }
    }

    private void showCurrencyDialog(Currency existing) {
        Dialog<Currency> dialog = new Dialog<>();
        dialog.setTitle("Configurer Devise");
        ButtonType saveBtn = new ButtonType("Enregistrer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(14));

        TextField codeF = new TextField(existing != null ? existing.getCode() : "");
        TextField nameF = new TextField(existing != null ? existing.getName() : "");
        TextField symF = new TextField(existing != null ? existing.getSymbol() : "");
        TextField rateF = new TextField(existing != null ? existing.getExchangeRateToBase().toPlainString() : "1.0");
        TextField decF = new TextField(existing != null ? String.valueOf(existing.getDecimalPlaces()) : "0");

        grid.addRow(0, new Label("Code ISO (ex: XOF, MAD) :"), codeF);
        grid.addRow(1, new Label("Nom :"), nameF);
        grid.addRow(2, new Label("Symbole :"), symF);
        grid.addRow(3, new Label("Taux vs Base :"), rateF);
        grid.addRow(4, new Label("Decimales (0 ou 2) :"), decF);
        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(bt -> {
            if (bt == saveBtn) {
                return new Currency(
                        codeF.getText().trim().toUpperCase(),
                        nameF.getText().trim(),
                        symF.getText().trim(),
                        UiUtils.parseDecimal(rateF.getText(), BigDecimal.ONE),
                        UiUtils.parseInt(decF.getText(), 0),
                        true
                );
            }
            return null;
        });

        dialog.showAndWait().ifPresent(c -> {
            try {
                settingsDao.saveOrUpdateCurrency(c);
                refresh();
                if (onSettingsUpdatedCallback != null) onSettingsUpdatedCallback.run();
            } catch (Exception e) {
                UiUtils.showError("Erreur devise", e.getMessage());
            }
        });
    }

    private static final String ROLES_HELP = """
            Administrateur : tous les droits, dont les paramètres et les comptes.
            Pharmacien : tout sauf les paramètres et les comptes.
            Caissier : vente, caisse et patients ; stocks et rapports en lecture.
            Gestionnaire de stock : stocks et grossistes ; rapports en lecture.
            Consultation : tableau de bord, rapports et stocks en lecture.""";

    private void showCreateUserDialog() {
        TextField userF = new TextField();
        userF.setPromptText("ex. aicha.caisse");
        TextField nameF = new TextField();
        PasswordField passF = new PasswordField();
        passF.setPromptText("8 caractères au moins");
        PasswordField againF = new PasswordField();
        ComboBox<Role> roleBox = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        roleBox.getItems().remove(Role.ADMIN);
        roleBox.setValue(Role.CAISSIER);

        GridPane grid = userGrid();
        grid.addRow(0, new Label("Nom complet :"), nameF);
        grid.addRow(1, new Label("Identifiant :"), userF);
        grid.addRow(2, new Label("Mot de passe :"), passF);
        grid.addRow(3, new Label("Répétez :"), againF);
        grid.addRow(4, new Label("Rôle :"), roleBox);
        if (userDialog("Nouvel utilisateur", "Créer le compte", grid, () -> {
            if (!passF.getText().equals(againF.getText())) {
                throw new IllegalArgumentException("Les deux mots de passe sont différents.");
            }
            authService.createUser(nameF.getText(), userF.getText(), passF.getText(), roleBox.getValue());
        })) {
            refresh();
            UiUtils.showInfo("Compte créé", "Le compte « " + userF.getText().trim() + " » peut maintenant se connecter.");
        }
    }

    /** Nom, rôle, activation et mot de passe. Il reste toujours au moins un administrateur actif. */
    private void showEditUserDialog(User user) {
        if (user == null) {
            return;
        }
        boolean self = AppSession.getCurrentUser().getId() == user.getId();
        TextField nameF = new TextField(user.getFullName());
        ComboBox<Role> roleBox = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        if (user.getRole() != Role.ADMIN) {
            roleBox.getItems().remove(Role.ADMIN);
        }
        roleBox.setValue(user.getRole());
        roleBox.setDisable(self);
        CheckBox activeBox = new CheckBox("Compte actif (décocher pour bloquer la connexion)");
        activeBox.setSelected(user.isActive());
        activeBox.setDisable(self);
        PasswordField passF = new PasswordField();
        passF.setPromptText("Vide = inchangé");
        PasswordField againF = new PasswordField();

        GridPane grid = userGrid();
        grid.addRow(0, new Label("Identifiant :"), new Label(user.getUsername()));
        grid.addRow(1, new Label("Nom complet :"), nameF);
        grid.addRow(2, new Label("Rôle :"), roleBox);
        grid.addRow(3, new Label("Nouveau mot de passe :"), passF);
        grid.addRow(4, new Label("Répétez :"), againF);
        grid.add(activeBox, 1, 5);
        if (userDialog("Modifier " + user.getUsername(), "Enregistrer", grid, () -> {
            if (!passF.getText().equals(againF.getText())) {
                throw new IllegalArgumentException("Les deux mots de passe sont différents.");
            }
            authService.updateUser(user, nameF.getText(), roleBox.getValue(), activeBox.isSelected(), passF.getText());
        })) {
            refresh();
        }
    }

    private interface UserAction {
        void run() throws Exception;
    }

    private static GridPane userGrid() {
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        return grid;
    }

    /** Fenetre de compte : l'erreur s'affiche dans la fenetre, qui reste ouverte pour corriger. */
    private boolean userDialog(String title, String okText, GridPane grid, UserAction action) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);
        Label help = new Label(ROLES_HELP);
        help.setWrapText(true);
        help.setStyle("-fx-text-fill: #5C6F80; -fx-font-size: 11px;");
        Label error = new Label();
        error.getStyleClass().add("login-error");
        error.setWrapText(true);
        error.setMaxWidth(Double.MAX_VALUE);
        error.setVisible(false);
        error.setManaged(false);
        VBox box = new VBox(12, grid, help, error);
        box.setPadding(new Insets(16));
        box.setPrefWidth(470);
        dialog.getDialogPane().setContent(box);
        dialog.getDialogPane().getStylesheets().add(
                java.util.Objects.requireNonNull(getClass().getResource("/styles/papaver.css")).toExternalForm());
        javafx.scene.control.Button okButton = (javafx.scene.control.Button) dialog.getDialogPane().lookupButton(ok);
        okButton.addEventFilter(javafx.event.ActionEvent.ACTION, e -> {
            try {
                action.run();
            } catch (Exception ex) {
                error.setText(ex.getMessage());
                error.setVisible(true);
                error.setManaged(true);
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
                e.consume();
            }
        });
        return dialog.showAndWait().orElse(ButtonType.CANCEL) == ok;
    }

    public void refresh() {
        try {
            List<Currency> currencies = settingsDao.findAllCurrencies(false);
            currencyTable.setItems(FXCollections.observableArrayList(currencies));
            defaultCurrencyCombo.setItems(FXCollections.observableArrayList(currencies));

            PharmacySettings s = settingsDao.getPharmacySettings();
            AppSession.setPharmacySettings(s);
            pharmacyNameF.setText(s.getPharmacyName());
            addressF.setText(s.getAddress());
            phoneF.setText(s.getPhone());
            taxIdF.setText(s.getTaxId());
            footerF.setText(s.getReceiptFooter());
            stockAlertF.setText(String.valueOf(s.getStockAlertThreshold()));
            currencies.stream()
                    .filter(c -> c.getCode().equals(s.getDefaultCurrencyCode()))
                    .findFirst()
                    .ifPresent(defaultCurrencyCombo::setValue);

            userTable.setItems(FXCollections.observableArrayList(userDao.findAll()));
        } catch (Exception ignored) {
        }
    }
}
