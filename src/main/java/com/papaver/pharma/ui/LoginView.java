package com.papaver.pharma.ui;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.model.User;
import com.papaver.pharma.service.AuthService;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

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
    private final Label statusText = new Label();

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
        javafx.application.Platform.runLater(usernameField::requestFocus);
        return root;
    }

    // ------------------------------------------------------------------ panneau marque

    private VBox buildBrandPanel() {
        VBox panel = new VBox(26);
        panel.getStyleClass().add("login-brand");
        panel.setMaxHeight(Double.MAX_VALUE);
        panel.setMinWidth(0);
        panel.setAlignment(Pos.CENTER_LEFT);

        StackPane logoCard = new StackPane(loadLogo(300));
        logoCard.getStyleClass().add("login-logo-card");
        logoCard.setMaxWidth(Region.USE_PREF_SIZE);

        Label tagline = new Label("Votre officine,\nsimple et sous controle.");
        tagline.getStyleClass().add("login-tagline");
        tagline.setWrapText(true);
        tagline.setMinHeight(Region.USE_PREF_SIZE);
        Label taglineSub = new Label("Comptoir, stocks, assurances et caisse reunis dans un seul outil, meme sans Internet.");
        taglineSub.getStyleClass().add("login-tagline-sub");
        taglineSub.setWrapText(true);
        taglineSub.setMinHeight(Region.USE_PREF_SIZE);

        VBox features = new VBox(16,
                feature("1", "Comptoir rapide & tiers-payant", "Vente a la boite ou a l'unite, Mobile Money, part assurance calculee."),
                feature("2", "Stocks surs et traces", "Lots, peremptions, authenticite et inventaire physique."),
                feature("3", "Caisse et rapports", "Ouverture, cloture avec ecart, marges et exports Excel."));

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        Region topSpacer = new Region();
        VBox.setVgrow(topSpacer, Priority.ALWAYS);

        Label footer = new Label("© " + Year.now() + " Pharmacie Papaver - Dr NGUEYANOUBA K. IDDO");
        footer.getStyleClass().add("login-brand-footer");

        panel.getChildren().addAll(topSpacer, logoCard, new VBox(10, tagline, taglineSub), features, spacer, footer);
        return panel;
    }

    private HBox feature(String number, String title, String text) {
        Label icon = new Label(number);
        icon.getStyleClass().add("login-feature-icon");
        Label t = new Label(title);
        t.getStyleClass().add("login-feature-title");
        Label d = new Label(text);
        d.getStyleClass().add("login-feature-text");
        d.setWrapText(true);
        d.setMinHeight(Region.USE_PREF_SIZE);
        VBox texts = new VBox(2, t, d);
        texts.setMinWidth(0);
        HBox.setHgrow(texts, Priority.ALWAYS);
        HBox box = new HBox(14, icon, texts);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    // ------------------------------------------------------------------ panneau formulaire

    private StackPane buildFormPanel() {
        Label title = new Label("Connexion");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Identifiez-vous pour ouvrir votre session de travail.");
        subtitle.getStyleClass().add("login-subtitle");
        subtitle.setWrapText(true);
        subtitle.setMinHeight(Region.USE_PREF_SIZE);

        usernameField.setPromptText("Votre identifiant");
        usernameField.getStyleClass().add("login-input");

        passwordField.setPromptText("Votre mot de passe");
        passwordField.getStyleClass().add("login-input-password");
        passwordVisibleField.setPromptText("Votre mot de passe");
        passwordVisibleField.getStyleClass().add("login-input");
        passwordVisibleField.textProperty().bindBidirectional(passwordField.textProperty());
        passwordVisibleField.setVisible(false);
        passwordVisibleField.setManaged(false);

        Button eyeBtn = new Button("Afficher");
        eyeBtn.getStyleClass().add("login-eye");
        eyeBtn.setFocusTraversable(false);
        eyeBtn.setOnAction(e -> {
            boolean show = !passwordVisibleField.isVisible();
            passwordVisibleField.setVisible(show);
            passwordVisibleField.setManaged(show);
            passwordField.setVisible(!show);
            passwordField.setManaged(!show);
            eyeBtn.setText(show ? "Masquer" : "Afficher");
            (show ? passwordVisibleField : passwordField).requestFocus();
            (show ? passwordVisibleField : passwordField).end();
        });
        StackPane passwordStack = new StackPane(passwordField, passwordVisibleField, eyeBtn);
        StackPane.setAlignment(eyeBtn, Pos.CENTER_RIGHT);
        StackPane.setMargin(eyeBtn, new Insets(0, 6, 0, 0));
        passwordField.setStyle("-fx-padding: 11 80 11 14;");
        passwordVisibleField.setStyle("-fx-padding: 11 80 11 14;");

        errorLabel.getStyleClass().add("login-error");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(Double.MAX_VALUE);
        showError(null);

        Button loginBtn = new Button("Se connecter");
        loginBtn.getStyleClass().add("login-submit");
        loginBtn.setMaxWidth(Double.MAX_VALUE);
        loginBtn.setDefaultButton(true);
        loginBtn.setOnAction(e -> attemptLogin());

        Label demoTitle = new Label("COMPTES DE DEMONSTRATION");
        demoTitle.getStyleClass().add("login-demo-title");
        FlowPane chips = new FlowPane(8, 8,
                chip("Administrateur", "admin", "admin123"),
                chip("Pharmacien", "pharmacien", "pharma123"),
                chip("Caissier", "caissier", "caisse123"),
                chip("Stock", "stock", "stock123"));

        Button dbConfigBtn = new Button("Configurer MySQL");
        dbConfigBtn.getStyleClass().add("login-link");
        dbConfigBtn.setOnAction(e -> {
            UiUtils.showDbConfigDialog();
            refreshDbStatus();
        });
        statusText.getStyleClass().add("login-status-text");
        Region statusSpacer = new Region();
        HBox.setHgrow(statusSpacer, Priority.ALWAYS);
        HBox statusBar = new HBox(8, statusDot, statusText, statusSpacer, dbConfigBtn);
        statusBar.setAlignment(Pos.CENTER_LEFT);

        VBox form = new VBox(
                new VBox(6, title, subtitle),
                gap(26),
                fieldLabel("Identifiant"), gap(6), usernameField,
                gap(16),
                fieldLabel("Mot de passe"), gap(6), passwordStack,
                gap(14),
                errorLabel,
                gap(8),
                loginBtn,
                gap(30),
                demoTitle, gap(8), chips,
                gap(30),
                statusBar);
        form.setMaxWidth(400);
        form.setMaxHeight(Region.USE_PREF_SIZE);
        form.setFillWidth(true);

        StackPane side = new StackPane(form);
        side.getStyleClass().add("login-form-side");
        side.setPadding(new Insets(40, 44, 40, 44));
        side.setMinWidth(0);
        side.setAlignment(Pos.CENTER);
        return side;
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

    private Button chip(String label, String user, String pass) {
        Button b = new Button(label);
        b.getStyleClass().add("login-chip");
        b.setFocusTraversable(false);
        b.setOnAction(e -> {
            usernameField.setText(user);
            passwordField.setText(pass);
            showError(null);
            passwordField.requestFocus();
        });
        return b;
    }

    private void attemptLogin() {
        showError(null);
        if (usernameField.getText().isBlank() || passwordField.getText().isEmpty()) {
            showError("Saisissez votre identifiant et votre mot de passe.");
            return;
        }
        try {
            Optional<User> userOpt = authService.authenticate(usernameField.getText(), passwordField.getText());
            if (userOpt.isPresent()) {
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

    private void showError(String message) {
        boolean has = message != null && !message.isBlank();
        errorLabel.setText(has ? message : "");
        errorLabel.setVisible(has);
        errorLabel.setManaged(has);
    }

    private ImageView loadLogo(double fitWidth) {
        ImageView view = new ImageView();
        try (InputStream in = getClass().getResourceAsStream("/images/papaver-logo.jpg")) {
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
        if (DatabaseConfig.isDatabaseReachable()) {
            statusDot.getStyleClass().setAll("login-status-dot-ok");
            statusText.setText("Base MySQL connectee (" + DatabaseConfig.loadSettings().getHost() + ":"
                    + DatabaseConfig.loadSettings().getPort() + ")");
        } else {
            statusDot.getStyleClass().setAll("login-status-dot-ko");
            statusText.setText("Base MySQL injoignable - mode hors-ligne");
        }
    }
}
