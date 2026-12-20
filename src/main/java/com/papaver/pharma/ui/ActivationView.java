package com.papaver.pharma.ui;

import com.papaver.pharma.config.AppInfo;
import com.papaver.pharma.license.LicenseCodec;
import com.papaver.pharma.license.LicenseService;
import com.papaver.pharma.license.LicenseService.Status;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Optional;

/** Ecran d'activation : identifiant du poste, contact du support, saisie du code. */
public final class ActivationView {

    private static final DateTimeFormatter FR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ActivationView() {
    }

    /** Ecran plein qui remplace la connexion quand l'essai ou la licence est termine. */
    public static Parent createBlockingView(LicenseService license, Status status, Runnable onActivated) {
        VBox card = buildCard(license, status, onActivated, null);
        card.setMaxWidth(620);
        StackPane root = new StackPane(card);
        root.getStyleClass().add("activation-root");
        root.setPadding(new Insets(30));
        return root;
    }

    /** Fenetre d'activation ouverte depuis le bandeau (essai en cours ou renouvellement). */
    public static void showDialog(Window owner, LicenseService license, Status status, Runnable onActivated) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("Activation de Papaver-Pharma");
        VBox card = buildCard(license, status, () -> {
            stage.close();
            onActivated.run();
        }, stage::close);
        StackPane root = new StackPane(card);
        root.getStyleClass().add("activation-root");
        root.setPadding(new Insets(20));
        Scene scene = new Scene(root, 640, 600);
        scene.getStylesheets().add(Objects.requireNonNull(
                ActivationView.class.getResource("/styles/papaver.css")).toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    private static VBox buildCard(LicenseService license, Status status, Runnable onActivated, Runnable onClose) {
        Label title = new Label(title(status));
        title.getStyleClass().add("page-title");
        title.setWrapText(true);

        Label message = new Label(message(status));
        message.setWrapText(true);
        message.setMinHeight(Region.USE_PREF_SIZE);

        Label step1 = new Label("1. Envoyez cet identifiant pour recevoir votre code :");
        step1.getStyleClass().add("activation-step");
        Label machine = new Label(license.machineId());
        machine.getStyleClass().add("activation-machine-id");
        Button copy = new Button("Copier");
        copy.getStyleClass().add("btn-secondary");
        copy.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(license.machineId());
            Clipboard.getSystemClipboard().setContent(content);
            copy.setText("Copie !");
        });
        HBox machineRow = new HBox(12, machine, copy);
        HBox whatsappRow = new HBox(10);
        for (String number : AppInfo.supportWhatsapp()) {
            Button whatsapp = new Button("WhatsApp " + number);
            whatsapp.getStyleClass().add("btn-primary");
            whatsapp.setOnAction(e -> UiUtils.openUrl("https://wa.me/" + number.replaceAll("\\D", "") + "?text="
                    + URLEncoder.encode("Bonjour, je souhaite activer Papaver-Pharma pour 1 an.\n"
                    + "Identifiant du poste : " + license.machineId(), StandardCharsets.UTF_8).replace("+", "%20")));
            whatsappRow.getChildren().add(whatsapp);
        }
        whatsappRow.setManaged(!whatsappRow.getChildren().isEmpty());
        machineRow.setAlignment(Pos.CENTER_LEFT);
        Label contact = new Label(AppInfo.supportContactLine());
        contact.getStyleClass().add("activation-contact");
        contact.setWrapText(true);
        contact.setMinHeight(Region.USE_PREF_SIZE);

        Label step2 = new Label("2. Collez ici le message ou le code reçu :");
        step2.getStyleClass().add("activation-step");
        TextArea codeField = new TextArea();
        codeField.setPromptText("XXXXXX-XXXXXX-XXXXXX-...");
        codeField.setWrapText(true);
        codeField.setPrefRowCount(3);
        codeField.getStyleClass().add("activation-code");

        Label feedback = new Label();
        feedback.setWrapText(true);
        feedback.setMinHeight(Region.USE_PREF_SIZE);

        Button activate = new Button("Activer");
        activate.getStyleClass().add("btn-primary");
        activate.setDefaultButton(true);
        activate.setOnAction(e -> {
            Optional<LocalDate> expiry = license.activate(LicenseCodec.extractCode(codeField.getText()));
            if (expiry.isPresent()) {
                feedback.getStyleClass().setAll("activation-ok");
                feedback.setText("Licence activee jusqu'au " + expiry.get().format(FR_DATE) + ". Merci !");
                UiUtils.showInfo("Licence activee",
                        "Papaver-Pharma est active sur ce poste jusqu'au " + expiry.get().format(FR_DATE) + ".");
                onActivated.run();
            } else {
                feedback.getStyleClass().setAll("activation-error");
                feedback.setText("Code refuse. Verifiez qu'il a ete copie en entier et qu'il a bien ete genere "
                        + "pour l'identifiant " + license.machineId() + ".");
            }
        });

        HBox actions = new HBox(10, activate);
        if (onClose != null) {
            Button later = new Button(status.isBlocked() ? "Fermer" : "Plus tard");
            later.getStyleClass().add("btn-secondary");
            later.setOnAction(e -> onClose.run());
            actions.getChildren().add(later);
        }

        Label version = new Label("Papaver-Pharma " + AppInfo.version());
        version.getStyleClass().add("kpi-label");

        VBox card = new VBox(12, title, message, step1, machineRow, whatsappRow, contact, step2, codeField, feedback, actions, version);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(26));
        return card;
    }

    private static String title(Status s) {
        return switch (s.kind()) {
            case TRIAL -> "Version d'essai : " + s.daysLeft() + " jour" + (s.daysLeft() > 1 ? "s" : "") + " restant" + (s.daysLeft() > 1 ? "s" : "");
            case ACTIVE -> "Renouveler la licence";
            case TRIAL_EXPIRED -> "La periode d'essai est terminee";
            case LICENSE_EXPIRED -> "La licence a expire";
            case CLOCK_TAMPERED -> "Date de l'ordinateur incorrecte";
        };
    }

    private static String message(Status s) {
        return switch (s.kind()) {
            case TRIAL -> "Vous utilisez la version d'essai gratuite de " + LicenseService.TRIAL_DAYS
                    + " jours. Pour continuer ensuite, activez une licence d'un an.";
            case ACTIVE -> "Votre licence se termine le " + s.expiry().format(FR_DATE) + " (dans " + s.daysLeft()
                    + " jour" + (s.daysLeft() > 1 ? "s" : "") + "). Renouvelez-la pour continuer sans interruption.";
            case TRIAL_EXPIRED -> "Les " + LicenseService.TRIAL_DAYS + " jours d'essai sont ecoules. "
                    + "Vos donnees sont conservees : activez une licence d'un an pour continuer a utiliser Papaver-Pharma.";
            case LICENSE_EXPIRED -> "Votre licence s'est terminee le " + s.expiry().format(FR_DATE) + ". "
                    + "Vos donnees sont conservees : renouvelez la licence pour un an pour continuer.";
            case CLOCK_TAMPERED -> "La date de cet ordinateur est anterieure a sa derniere utilisation. "
                    + "Corrigez la date et l'heure de Windows puis relancez Papaver-Pharma, ou contactez le support.";
        };
    }
}
