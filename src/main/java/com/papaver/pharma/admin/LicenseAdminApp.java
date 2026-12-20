package com.papaver.pharma.admin;

import com.papaver.pharma.license.LicenseCodec;
import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.PrivateKey;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Outil de l'editeur (cote admin) : genere les codes d'activation d'un an.
 *
 * <p>Il a besoin de la cle privee %USERPROFILE%\.papaver-admin\licence-privee.key,
 * qui ne doit jamais etre publiee ni envoyee a un client. Chaque code emis est
 * note dans %USERPROFILE%\.papaver-admin\licences-emises.csv.</p>
 */
public class LicenseAdminApp extends Application {

    private static final Path ADMIN_DIR = Path.of(System.getProperty("user.home"), ".papaver-admin");
    private static final Path PRIVATE_KEY = ADMIN_DIR.resolve("licence-privee.key");
    private static final Path HISTORY = ADMIN_DIR.resolve("licences-emises.csv");
    private static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ObservableList<String[]> history = FXCollections.observableArrayList();
    private PrivateKey privateKey;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        stage.setTitle("Papaver-Pharma - Generateur de licences (admin)");
        try {
            privateKey = LicenseCodec.privateKeyFromBase64(Files.readString(PRIVATE_KEY));
        } catch (Exception e) {
            Alert a = new Alert(Alert.AlertType.ERROR, "Cle privee introuvable ou illisible :\n" + PRIVATE_KEY
                    + "\n\nSans elle, aucun code ne peut etre genere. Restaurez-la depuis votre sauvegarde.");
            a.setHeaderText("Generateur indisponible");
            a.showAndWait();
            return;
        }
        loadHistory();

        TextField machineField = new TextField();
        machineField.setPromptText("Ex. 7K2M-Q9XA-4TBC");
        TextField clientField = new TextField();
        clientField.setPromptText("Nom de la pharmacie / du client");
        TextField phoneField = new TextField();
        phoneField.setPromptText("Numero WhatsApp du client, ex. 63 52 16 49");
        DatePicker expiryPicker = new DatePicker(LocalDate.now().plusYears(1));
        Label expiryHint = new Label("Nouvelle licence : 1 an a partir d'aujourd'hui.");
        expiryHint.setWrapText(true);

        // Renouvellement : si ce poste a deja une licence, on prolonge d'un an a partir de sa fin.
        machineField.textProperty().addListener((obs, o, n) -> {
            String id = LicenseCodec.normalize(n);
            LocalDate last = lastExpiryFor(id);
            String client = lastClientFor(id);
            if (client != null && clientField.getText().isBlank()) {
                clientField.setText(client);
            }
            if (last != null && last.isAfter(LocalDate.now())) {
                expiryPicker.setValue(last.plusYears(1));
                expiryHint.setText("Renouvellement : licence actuelle jusqu'au " + last.format(FR)
                        + ", prolongee d'un an.");
            } else {
                expiryPicker.setValue(LocalDate.now().plusYears(1));
                expiryHint.setText(last != null
                        ? "Licence precedente terminee le " + last.format(FR) + " : 1 an a partir d'aujourd'hui."
                        : "Nouvelle licence : 1 an a partir d'aujourd'hui.");
            }
        });

        TextArea codeArea = new TextArea();
        codeArea.setEditable(false);
        codeArea.setWrapText(true);
        codeArea.setPrefRowCount(4);
        codeArea.setStyle("-fx-font-family: Consolas, monospace; -fx-font-size: 14px;");

        Button copyBtn = new Button("Copier le code");
        copyBtn.setDisable(true);
        copyBtn.setOnAction(e -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(codeArea.getText());
            Clipboard.getSystemClipboard().setContent(c);
            copyBtn.setText("Copie !");
        });

        Button whatsappBtn = new Button("Envoyer par WhatsApp");
        whatsappBtn.disableProperty().bind(copyBtn.disableProperty());
        whatsappBtn.setOnAction(e -> {
            String phone = whatsappNumber(phoneField.getText());
            if (phone.length() < 10) {
                error("Numero WhatsApp manquant", "Saisissez le numero WhatsApp du client (8 chiffres pour le Tchad, "
                        + "sinon avec l'indicatif du pays).");
                return;
            }
            String expiry = LicenseCodec.expiryOf(codeArea.getText()).map(d -> d.format(FR)).orElse("");
            String message = "Bonjour " + clean(clientField.getText()) + ",\n"
                    + "Voici votre code d'activation Papaver-Pharma, valable jusqu'au " + expiry + " :\n\n"
                    + codeArea.getText() + "\n\n"
                    + "Copiez ce message, collez-le dans l'écran d'activation puis cliquez sur Activer.";
            getHostServices().showDocument("https://wa.me/" + phone + "?text="
                    + URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20"));
        });

        Button generate = new Button("Generer le code");
        generate.setDefaultButton(true);
        generate.setStyle("-fx-font-weight: bold;");
        generate.setOnAction(e -> {
            String id = LicenseCodec.normalize(machineField.getText());
            if (!id.matches("[0-9A-HJKMNP-TV-Z]{12}")) {
                error("Identifiant invalide", "L'identifiant du poste fait 12 caracteres (ex. 7K2M-Q9XA-4TBC).");
                return;
            }
            String formattedId = id.substring(0, 4) + "-" + id.substring(4, 8) + "-" + id.substring(8);
            LocalDate expiry = expiryPicker.getValue();
            if (expiry == null || !expiry.isAfter(LocalDate.now())) {
                error("Date invalide", "La date de fin doit etre dans le futur.");
                return;
            }
            try {
                String code = LicenseCodec.createCode(privateKey, formattedId, expiry);
                if (LicenseCodec.verify(code, formattedId).isEmpty()) {
                    error("Erreur", "Le code genere ne correspond pas a la cle publique de l'application.");
                    return;
                }
                codeArea.setText(code);
                copyBtn.setDisable(false);
                copyBtn.setText("Copier le code");
                saveHistory(new String[]{LocalDateTime.now().format(STAMP), formattedId,
                        clean(clientField.getText()), clean(phoneField.getText()), expiry.toString(), code});
            } catch (Exception ex) {
                error("Erreur", ex.getMessage());
            }
        });

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(10);
        form.addRow(0, new Label("Identifiant du poste"), machineField);
        form.addRow(1, new Label("Client"), clientField);
        form.addRow(2, new Label("WhatsApp"), phoneField);
        form.addRow(3, new Label("Valable jusqu'au"), expiryPicker);
        form.add(expiryHint, 1, 4);
        GridPane.setHgrow(machineField, Priority.ALWAYS);

        TableView<String[]> table = new TableView<>(history);
        table.getColumns().add(col("Date", 0, 120));
        table.getColumns().add(col("Poste", 1, 130));
        table.getColumns().add(col("Client", 2, 180));
        table.getColumns().add(col("Telephone", 3, 120));
        table.getColumns().add(col("Fin de licence", 4, 110));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(220);
        table.getSelectionModel().selectedItemProperty().addListener((obs, o, row) -> {
            if (row != null && row.length > 5) {
                machineField.setText(row[1]);
                clientField.setText(row[2]);
                phoneField.setText(row[3]);
                codeArea.setText(row[5]);
                copyBtn.setDisable(false);
                copyBtn.setText("Copier le code");
            }
        });

        Label title = new Label("Generer un code d'activation");
        title.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        Label help = new Label("Le client vous donne l'identifiant affiche sur son ecran d'activation. "
                + "Envoyez-lui le code genere (WhatsApp, SMS, e-mail) : il le colle dans Papaver-Pharma.");
        help.setWrapText(true);

        HBox actions = new HBox(10, generate, whatsappBtn, copyBtn);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox root = new VBox(12, title, help, form, actions, codeArea, new Label("Codes deja emis (cliquez pour revoir un code)"), table);
        root.setPadding(new Insets(20));
        stage.setScene(new Scene(root, 760, 720));
        stage.show();
    }

    private TableColumn<String[], String> col(String name, int index, double width) {
        TableColumn<String[], String> c = new TableColumn<>(name);
        c.setCellValueFactory(cd -> new SimpleStringProperty(index < cd.getValue().length ? cd.getValue()[index] : ""));
        c.setPrefWidth(width);
        return c;
    }

    private LocalDate lastExpiryFor(String normalizedId) {
        LocalDate best = null;
        for (String[] row : history) {
            if (row.length > 4 && LicenseCodec.normalize(row[1]).equals(normalizedId)) {
                LocalDate d = LocalDate.parse(row[4]);
                if (best == null || d.isAfter(best)) {
                    best = d;
                }
            }
        }
        return best;
    }

    private String lastClientFor(String normalizedId) {
        for (String[] row : history) {
            if (row.length > 2 && LicenseCodec.normalize(row[1]).equals(normalizedId) && !row[2].isBlank()) {
                return row[2];
            }
        }
        return null;
    }

    private void loadHistory() {
        history.clear();
        if (!Files.exists(HISTORY)) {
            return;
        }
        try {
            List<String[]> rows = new ArrayList<>();
            for (String line : Files.readAllLines(HISTORY, StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("date;")) {
                    continue;
                }
                rows.add(line.split(";", -1));
            }
            java.util.Collections.reverse(rows);
            history.addAll(rows);
        } catch (Exception e) {
            error("Historique illisible", e.getMessage());
        }
    }

    private void saveHistory(String[] row) throws Exception {
        Files.createDirectories(ADMIN_DIR);
        if (!Files.exists(HISTORY)) {
            Files.writeString(HISTORY, "date;poste;client;telephone;fin_licence;code\n", StandardCharsets.UTF_8);
        }
        Files.writeString(HISTORY, String.join(";", row) + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        history.add(0, row);
    }

    /** Chiffres seuls avec indicatif ; un numero local de 8 chiffres est complete avec celui du Tchad (235). */
    static String whatsappNumber(String raw) {
        String digits = Objects.requireNonNullElse(raw, "").replaceAll("\\D", "").replaceFirst("^00", "");
        return digits.length() == 8 ? "235" + digits : digits;
    }

    private static String clean(String s) {
        return Objects.requireNonNullElse(s, "").replace(';', ',').replace('\n', ' ').trim();
    }

    private static void error(String title, String message) {
        Alert a = new Alert(Alert.AlertType.ERROR, message);
        a.setHeaderText(title);
        a.showAndWait();
    }
}
