package com.papaver.pharma.ui;

import com.papaver.pharma.service.RecoveryService;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import java.io.File;
import java.sql.SQLException;
import java.util.List;
import com.papaver.pharma.model.User;
import com.papaver.pharma.service.AuthService;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Objects;

/** Creation de l'administrateur, mot de passe oublie, remplacement d'un mot de passe d'exemple. */
final class AccountForms {
    private AccountForms() {
    }

    private interface Action {
        void run() throws Exception;
    }

    /** @return l'identifiant du compte cree, avec son mot de passe, ou null si abandon */
    static String[] createFirstAdmin(Window owner, AuthService auth) {
        TextField name = new TextField();
        TextField username = new TextField("admin");
        PasswordField password = new PasswordField();
        PasswordField again = new PasswordField();
        RecoveryFields recovery = new RecoveryFields();
        VBox form = new VBox(6, pair("Votre nom", name, "Identifiant", username),
                pair("Mot de passe (8 caractères au moins)", password, "Répétez le mot de passe", again));
        form.getChildren().addAll(recovery.nodes());
        boolean created = show(owner, "Créer le compte administrateur",
                "C'est l'unique compte administrateur : il a tous les droits. Vous créerez ensuite les comptes "
                        + "de l'équipe dans Paramètres > Equipe & Roles.\n"
                        + "L'e-mail et la CNI serviront si vous oubliez votre mot de passe.", form, "Créer le compte",
                () -> {
                    String chosen = checked(password, again);
                    recovery.check();
                    auth.createFirstAdmin(name.getText(), username.getText(), chosen);
                    recovery.save(username.getText());
                });
        return created ? new String[]{username.getText().trim(), password.getText()} : null;
    }

    /** Enregistre (ou remplace) les informations de recuperation de l'administrateur connecte. */
    static void completeRecovery(Window owner, User admin) {
        RecoveryFields recovery = new RecoveryFields();
        VBox form = new VBox(6);
        form.getChildren().addAll(recovery.nodes());
        show(owner, "Mot de passe oublié : vos informations",
                "Enregistrez votre e-mail et votre CNI : ils permettront de choisir un nouveau mot de passe "
                        + "si vous l'oubliez.", form, "Enregistrer",
                () -> recovery.save(admin.getUsername()));
    }

    /** @return vrai si le mot de passe a ete change */
    static boolean forgottenPassword(Window owner, String typedUsername) {
        TextField username = new TextField(typedUsername);
        RecoveryFields recovery = new RecoveryFields();
        PasswordField password = new PasswordField();
        PasswordField again = new PasswordField();
        VBox form = new VBox(6, new Label("Identifiant"), username);
        form.getChildren().addAll(recovery.nodes());
        form.getChildren().add(pair("Nouveau mot de passe (8 au moins)", password, "Répétez le mot de passe", again));
        return show(owner, "Mot de passe administrateur oublié",
                "Réservé à l'administrateur. Les autres comptes demandent un nouveau mot de passe à "
                        + "l'administrateur.", form, "Changer le mot de passe",
                () -> new RecoveryService().resetPassword(username.getText(), recovery.email.getText(),
                        recovery.idNumber.getText(), recovery.photo, checked(password, again)));
    }

    /** Deux champs cote a cote : le formulaire tient sur un petit ecran. */
    private static HBox pair(String label1, Node field1, String label2, Node field2) {
        VBox left = new VBox(6, new Label(label1), field1);
        VBox right = new VBox(6, new Label(label2), field2);
        left.setPrefWidth(270);
        right.setPrefWidth(270);
        HBox.setHgrow(left, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        return new HBox(12, left, right);
    }

    /** E-mail, numero de CNI et photo de la CNI. */
    private static final class RecoveryFields {
        final TextField email = new TextField();
        final TextField idNumber = new TextField();
        byte[] photo;
        private final Label photoName = new Label("Aucune photo choisie");

        List<Node> nodes() {
            Button choose = new Button("Choisir la photo de la CNI");
            choose.setOnAction(e -> {
                FileChooser chooser = new FileChooser();
                chooser.setTitle("Photo de la CNI");
                chooser.getExtensionFilters().add(
                        new FileChooser.ExtensionFilter("Images", "*.jpg", "*.jpeg", "*.png", "*.bmp"));
                File file = chooser.showOpenDialog(choose.getScene().getWindow());
                if (file != null) {
                    try {
                        photo = PhotoImport.shrinkToJpeg(file);
                        photoName.setText(file.getName());
                    } catch (Exception ex) {
                        UiUtils.showError("Photo illisible", ex.getMessage());
                    }
                }
            });
            HBox row = new HBox(10, choose, photoName);
            row.setAlignment(Pos.CENTER_LEFT);
            return List.of(pair("Adresse e-mail", email, "Numéro de la CNI", idNumber), row);
        }

        void check() {
            RecoveryService.check(email.getText(), idNumber.getText(), photo);
        }

        void save(String username) throws SQLException {
            new RecoveryService().save(username, email.getText(), idNumber.getText(), photo);
        }
    }

    /** @return vrai si le mot de passe a ete change */
    static boolean replaceExamplePassword(Window owner, AuthService auth, User user) {
        PasswordField password = new PasswordField();
        PasswordField again = new PasswordField();
        VBox form = new VBox(6, new Label("Nouveau mot de passe (8 caractères au moins)"), password,
                new Label("Répétez le mot de passe"), again);
        return show(owner, "Choisissez votre mot de passe",
                "Le mot de passe actuel est un exemple connu de tous. Remplacez-le pour continuer.", form, "Enregistrer",
                () -> auth.changePassword(user, checked(password, again)));
    }

    private static String checked(PasswordField password, PasswordField again) {
        if (!password.getText().equals(again.getText())) {
            throw new IllegalArgumentException("Les deux mots de passe sont différents.");
        }
        return password.getText();
    }

    private static boolean show(Window owner, String title, String intro, VBox form, String okText, Action action) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        Label introLabel = new Label(intro);
        introLabel.setWrapText(true);
        Label error = new Label();
        error.getStyleClass().add("login-error");
        error.setWrapText(true);
        error.setMaxWidth(Double.MAX_VALUE);
        error.setMinHeight(Region.USE_PREF_SIZE);
        error.setVisible(false);
        error.setManaged(false);

        VBox box = new VBox(14, introLabel, form, error);
        box.setPadding(new Insets(20));
        box.setPrefWidth(600);
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE));
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("plain-scroll");
        // la fenetre prend la hauteur du formulaire, sans depasser celle de l'ecran
        scroll.setMaxHeight(Screen.getPrimary().getVisualBounds().getHeight() - 140);
        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().getStylesheets().add(
                Objects.requireNonNull(AccountForms.class.getResource("/styles/papaver.css")).toExternalForm());

        Button okButton = (Button) dialog.getDialogPane().lookupButton(ok);
        okButton.getStyleClass().add("btn-primary");
        okButton.addEventFilter(ActionEvent.ACTION, e -> {
            try {
                action.run();
            } catch (Exception ex) {
                error.setText(ex.getMessage());
                error.setVisible(true);
                error.setManaged(true);
                scroll.setVvalue(1);
                e.consume();
            }
        });
        return dialog.showAndWait().orElse(null) == ok;
    }
}
