package com.papaver.pharma.ui;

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

/** Creation du premier administrateur, et remplacement obligatoire d'un mot de passe d'exemple. */
final class AccountForms {
    private AccountForms() {
    }

    private interface Action {
        void run() throws Exception;
    }

    /** @return vrai si le compte a ete cree */
    static boolean createFirstAdmin(Window owner, AuthService auth) {
        TextField name = new TextField();
        TextField username = new TextField("admin");
        PasswordField password = new PasswordField();
        PasswordField again = new PasswordField();
        VBox form = new VBox(6, new Label("Votre nom"), name, new Label("Identifiant"), username,
                new Label("Mot de passe (8 caractères au moins)"), password, new Label("Répétez le mot de passe"), again);
        return show(owner, "Créer le compte administrateur",
                "Un seul compte pour commencer : il a tous les droits. Notez bien son mot de passe.\n"
                        + "Vous créerez ensuite les comptes de l'équipe dans Paramètres > Equipe & Roles. "
                        + "Les anciens comptes d'exemple, s'il y en a, seront désactivés.", form, "Créer le compte",
                () -> auth.createFirstAdmin(name.getText(), username.getText(), checked(password, again)));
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
        box.setPrefWidth(420);
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.getDialogPane().setContent(box);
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
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
                e.consume();
            }
        });
        return dialog.showAndWait().orElse(null) == ok;
    }
}
