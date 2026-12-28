package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.config.LocalDatabase;
import com.papaver.pharma.model.User;
import org.slf4j.LoggerFactory;
import com.papaver.pharma.service.RecoveryService;
import com.papaver.pharma.model.Role;
import com.papaver.pharma.service.AuthService;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.stage.Window;

import java.io.InputStream;
import java.time.Year;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Ecran de connexion en deux panneaux : identite de la pharmacie a gauche, formulaire a droite.
 */
public class LoginView {
    private final AuthService authService = new AuthService();
    private final Consumer<User> onLoginSuccess;

    private final TextField usernameField = new TextField();
    private final PasswordField passwordField = new PasswordField();
    private final TextField passwordVisibleField = new TextField();
    private final Label errorLabel = new Label();
    private final Circle statusDot = new Circle(4);
    private final Label statusText = new Label("Base de données injoignable");
    private final HBox statusBar = new HBox(8);
    private final Button signUpBtn = new Button("S'inscrire");

    // Icones Material (trace 24 x 24)
    private static final String LOCK = "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z";
    private static final String EYE = "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z";
    private static final String EYE_OFF = EYE + "M3 2.5L21.5 21l-1.4 1.4L1.6 3.9z";

    public LoginView(Consumer<User> onLoginSuccess) {
        this.onLoginSuccess = onLoginSuccess;
    }

    public Parent createView() {
        GridPane root = new GridPane();
        ColumnConstraints brandCol = new ColumnConstraints();
        brandCol.setPercentWidth(46);
        ColumnConstraints formCol = new ColumnConstraints();
        formCol.setPercentWidth(54);
        root.getColumnConstraints().addAll(brandCol, formCol);
        RowConstraints row = new RowConstraints();
        row.setVgrow(Priority.ALWAYS);
        row.setFillHeight(true);
        root.getRowConstraints().add(row);

        root.add(buildBrandPanel(), 0, 0);
        root.add(buildFormPanel(), 1, 0);

        refreshDbStatus();
        Platform.runLater(() -> {
            usernameField.requestFocus();
            offerFirstAdmin();
        });
        return root;
    }

    // ------------------------------------------------------------------ panneau marque

    private VBox buildBrandPanel() {
        VBox panel = new VBox(26);
        panel.getStyleClass().add("login-brand");
        panel.setMaxHeight(Double.MAX_VALUE);
        panel.setMinWidth(0);
        panel.setAlignment(Pos.CENTER_LEFT);

        Label tagline = new Label("La gestion d'officine,\npensée par un pharmacien.");
        tagline.getStyleClass().add("login-tagline");
        tagline.setWrapText(true);
        tagline.setMinHeight(Region.USE_PREF_SIZE);
        VBox points = new VBox(12,
                point("Vente au comptoir et caisse"),
                point("Stocks, péremptions et alertes"),
                point("Assurances, grossistes et rapports"));
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        Region topSpacer = new Region();
        VBox.setVgrow(topSpacer, Priority.ALWAYS);

        Label footer = new Label("© " + Year.now() + " IddoPharm - Dr NGUEYANOUBA K. IDDO");
        footer.getStyleClass().add("login-brand-footer");

        panel.getChildren().addAll(topSpacer, loadImage("iddopharm-icon.png", 96), tagline, points, spacer, footer);
        return panel;
    }

    private Label point(String text) {
        Label l = new Label(text, new Circle(4));
        l.getGraphic().getStyleClass().add("login-point-dot");
        l.getStyleClass().add("login-point");
        return l;
    }

    // ------------------------------------------------------------------ panneau formulaire

    private StackPane buildFormPanel() {
        Label title = new Label("Connexion");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Bienvenue ! Identifiez-vous pour commencer.");
        subtitle.getStyleClass().add("login-subtitle");
        subtitle.setWrapText(true);
        subtitle.setMinHeight(Region.USE_PREF_SIZE);
        StackPane logo = new StackPane(loadImage("iddopharm-wordmark.png", 290));
        usernameField.getStyleClass().add("login-input");

        passwordField.getStyleClass().add("login-input-password");
        passwordVisibleField.getStyleClass().add("login-input");
        passwordVisibleField.textProperty().bindBidirectional(passwordField.textProperty());
        passwordVisibleField.setVisible(false);
        passwordVisibleField.setManaged(false);

        Button eyeBtn = new Button();
        eyeBtn.setGraphic(icon(EYE, "login-eye-icon"));
        eyeBtn.setTooltip(new Tooltip("Afficher ou masquer le mot de passe"));
        eyeBtn.getStyleClass().add("login-eye");
        eyeBtn.setFocusTraversable(false);
        eyeBtn.setOnAction(e -> {
            boolean show = !passwordVisibleField.isVisible();
            passwordVisibleField.setVisible(show);
            passwordVisibleField.setManaged(show);
            passwordField.setVisible(!show);
            passwordField.setManaged(!show);
            eyeBtn.setGraphic(icon(show ? EYE_OFF : EYE, "login-eye-icon"));
            (show ? passwordVisibleField : passwordField).requestFocus();
            (show ? passwordVisibleField : passwordField).end();
        });
        SVGPath lock = icon(LOCK, "login-lock-icon");
        lock.setMouseTransparent(true);
        StackPane passwordStack = new StackPane(passwordField, passwordVisibleField, lock, eyeBtn);
        StackPane.setAlignment(lock, Pos.CENTER_LEFT);
        StackPane.setMargin(lock, new Insets(0, 0, 0, 14));
        StackPane.setAlignment(eyeBtn, Pos.CENTER_RIGHT);
        StackPane.setMargin(eyeBtn, new Insets(0, 6, 0, 0));
        passwordField.setStyle("-fx-padding: 13 52 13 42; -fx-font-size: 10px;"); // points plus petits, meme hauteur
        passwordVisibleField.setStyle("-fx-padding: 11 52 11 42;");

        errorLabel.getStyleClass().add("login-error");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(Double.MAX_VALUE);
        showError(null);

        Button loginBtn = new Button("Se connecter");
        loginBtn.getStyleClass().add("login-submit");
        loginBtn.setMaxWidth(Double.MAX_VALUE);
        loginBtn.setDefaultButton(true);
        loginBtn.setOnAction(e -> attemptLogin());

        Button dbConfigBtn = new Button("Configurer MySQL");
        dbConfigBtn.getStyleClass().add("login-link");
        dbConfigBtn.setOnAction(e -> {
            UiUtils.showDbConfigDialog();
            refreshDbStatus();
            offerFirstAdmin();
        });
        signUpBtn.getStyleClass().add("login-signup");
        signUpBtn.setMaxWidth(Double.MAX_VALUE);
        signUpBtn.setOnAction(e -> signUp());
        Button forgotBtn = new Button("Mot de passe oublié ?");
        forgotBtn.getStyleClass().add("login-link");
        forgotBtn.setOnAction(e -> {
            if (AccountForms.forgottenPassword(window(), usernameField.getText())) {
                showError(null);
                passwordField.clear();
                UiUtils.showInfo("Mot de passe", "Votre nouveau mot de passe est enregistré : connectez-vous.");
            }
        });
        HBox forgotRow = new HBox(forgotBtn);
        forgotRow.setAlignment(Pos.CENTER_RIGHT);
        Button localDbBtn = new Button("Utiliser une base sur ce PC");
        localDbBtn.getStyleClass().add("login-link");
        localDbBtn.setVisible(LocalDatabase.isBundled());
        localDbBtn.setManaged(LocalDatabase.isBundled());
        localDbBtn.setOnAction(e -> useLocalDatabase(localDbBtn));
        statusText.getStyleClass().add("login-status-text");
        Region statusSpacer = new Region();
        HBox.setHgrow(statusSpacer, Priority.ALWAYS);
        statusBar.getChildren().setAll(statusDot, statusText, statusSpacer, new VBox(2, dbConfigBtn, localDbBtn));
        statusBar.setAlignment(Pos.CENTER_LEFT);

        VBox form = new VBox(
                logo,
                gap(26),
                title,
                gap(6),
                subtitle,
                gap(28),
                fieldLabel("Identifiant"), gap(6), usernameField,
                gap(16),
                fieldLabel("Mot de passe"), gap(6), passwordStack,
                gap(4),
                forgotRow,
                errorLabel,
                gap(8),
                loginBtn,
                gap(10),
                signUpBtn,
                gap(24),
                statusBar);
        form.setFillWidth(true);
        form.getStyleClass().add("login-card");
        form.setMaxWidth(500);
        form.setMaxHeight(Region.USE_PREF_SIZE);

        Label footer = new Label(footerText());
        footer.getStyleClass().add("login-form-footer");
        footer.setWrapText(true);
        footer.setMaxWidth(500);

        VBox column = new VBox(18, form, footer);
        column.setAlignment(Pos.CENTER);
        column.setMaxWidth(500);
        column.setMaxHeight(Region.USE_PREF_SIZE);

        StackPane side = new StackPane(column);
        side.getStyleClass().add("login-form-side");
        side.setPadding(new Insets(32, 40, 32, 40));
        side.setMinWidth(0);
        side.setAlignment(Pos.CENTER);
        return side;
    }

    /** "Version 1.2.2 - Contactez le support au ..." */
    private static String footerText() {
        String version = com.papaver.pharma.config.AppInfo.isInstalledBuild()
                ? "Version " + com.papaver.pharma.config.AppInfo.version() : "Version de développement";
        String support = com.papaver.pharma.config.AppInfo.supportContactLine();
        return support == null || support.isBlank() ? version : version + "   ·   " + support;
    }

    private Label fieldLabel(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("login-field-label");
        return l;
    }

    private Region gap(double h) {
        Region r = new Region();
        r.setMinHeight(h);
        r.setPrefHeight(h);
        return r;
    }

    private void attemptLogin() {
        showError(null);
        if (usernameField.getText().isBlank() || passwordField.getText().isEmpty()) {
            showError("Saisissez votre identifiant et votre mot de passe.");
            return;
        }
        try {
            Optional<User> userOpt = authService.authenticate(usernameField.getText(), passwordField.getText());
            if (userOpt.isPresent() && AuthService.isExamplePassword(passwordField.getText())
                    && !AccountForms.replaceExamplePassword(window(), authService, userOpt.get())) {
                AppSession.setCurrentUser(null);
                passwordField.clear();
                return;
            }
            if (userOpt.isPresent()) {
                offerRecoveryInfo(userOpt.get());
                onLoginSuccess.accept(userOpt.get());
            } else {
                showError("Identifiant ou mot de passe incorrect.");
                passwordField.clear();
                passwordField.requestFocus();
            }
        } catch (Exception ex) {
            showError("Connexion a la base impossible : " + ex.getMessage());
        }
    }

    private Window window() {
        return usernameField.getScene() != null ? usernameField.getScene().getWindow() : null;
    }

    /** Premier lancement : aucun compte en base, on propose de creer l'administrateur. */
    private void offerFirstAdmin() {
        try {
            if (DatabaseConfig.isDatabaseReachable() && authService.needsFirstAdmin()) {
                createAdminAndLogin();
            }
        } catch (Exception e) {
            showError("Lecture des comptes impossible : " + e.getMessage());
        }
    }

    private void signUp() {
        showError(null);
        try {
            if (!DatabaseConfig.isDatabaseReachable()) {
                showError("Base de données injoignable.");
            } else if (authService.needsFirstAdmin()) {
                createAdminAndLogin();
            } else {
                UiUtils.showInfo("S'inscrire", "Le compte administrateur de cette pharmacie existe déjà.\n\n"
                        + "Demandez-lui de créer votre compte dans Paramètres > Equipe & Roles.");
            }
        } catch (Exception e) {
            showError("Lecture des comptes impossible : " + e.getMessage());
        }
    }

    private void createAdminAndLogin() {
        String[] created = AccountForms.createFirstAdmin(window(), authService);
        if (created != null) {
            usernameField.setText(created[0]);
            passwordField.setText(created[1]);
            attemptLogin();
        }
    }

    /** Comptes crees avant la recuperation du mot de passe : on demande les informations. */
    private void offerRecoveryInfo(User user) {
        try {
            if (user.getRole() == Role.ADMIN && !new RecoveryService().isConfigured(user.getId())) {
                AccountForms.completeRecovery(window(), user);
            }
        } catch (Exception e) {
            LoggerFactory.getLogger(LoginView.class).warn("Informations de recuperation illisibles", e);
        }
    }

    private void useLocalDatabase(Button button) {
        if (!UiUtils.confirm("Base sur ce PC", "Ce poste utilisera sa propre base, installée avec l'application.\n\n"
                + "Si votre officine a déjà des données sur un serveur MySQL, répondez Non : elles n'y seraient pas.")) {
            return;
        }
        button.setDisable(true);
        statusText.setText("Préparation de la base...");
        Thread t = new Thread(() -> {
            String error = null;
            try {
                LocalDatabase.use();
                DatabaseConfig.initializeSchemaAndSeed();
            } catch (Exception e) {
                error = e.getMessage();
            }
            String result = error;
            Platform.runLater(() -> {
                button.setDisable(false);
                statusText.setText("Base de données injoignable");
                showError(result);
                refreshDbStatus();
                offerFirstAdmin();
            });
        }, "papaver-base-locale");
        t.start();
    }

    private void showError(String message) {
        boolean has = message != null && !message.isBlank();
        errorLabel.setText(has ? message : "");
        errorLabel.setVisible(has);
        errorLabel.setManaged(has);
    }

    private ImageView loadImage(String name, double fitWidth) {
        ImageView view = new ImageView();
        try (InputStream in = getClass().getResourceAsStream("/images/" + name)) {
            if (in != null) {
                view.setImage(new Image(in));
                view.setFitWidth(fitWidth);
                view.setPreserveRatio(true);
                view.setSmooth(true);
            }
        } catch (Exception ignored) {
        }
        return view;
    }

    private void refreshDbStatus() {
        boolean ko = !DatabaseConfig.isDatabaseReachable();
        statusDot.getStyleClass().setAll("login-status-dot-ko");
        statusBar.setVisible(ko);
        statusBar.setManaged(ko);
    }

    private static SVGPath icon(String path, String styleClass) {
        SVGPath svg = new SVGPath();
        svg.setContent(path);
        svg.getStyleClass().add(styleClass);
        return svg;
    }
}
