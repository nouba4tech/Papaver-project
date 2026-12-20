package com.papaver.pharma.ui;

import com.papaver.pharma.config.DatabaseConfig;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.Optional;

public final class UiUtils {

    private UiUtils() {
    }

    public static void showInfo(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    public static void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    public static boolean confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        Optional<ButtonType> res = alert.showAndWait();
        return res.isPresent() && res.get() == ButtonType.OK;
    }

    public static void showReceiptDialog(String title, String receiptText) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        TextArea area = new TextArea(receiptText);
        area.setEditable(false);
        area.getStyleClass().add("receipt-area");
        area.setPrefColumnCount(44);
        area.setPrefRowCount(24);
        javafx.scene.control.Button printBtn = new javafx.scene.control.Button("Imprimer le ticket / PDF");
        printBtn.getStyleClass().add("btn-primary");
        printBtn.setOnAction(e -> ReportOutput.printText(area, title, receiptText));
        VBox box = new VBox(8, area, printBtn);
        box.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(box);
        dialog.showAndWait();
    }

    /** Ouvre une adresse dans le navigateur par defaut. */
    public static void openUrl(String url) {
        try {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        } catch (Exception e) {
            showError("Navigateur", "Impossible d'ouvrir le navigateur : " + e.getMessage());
        }
    }

    public static BigDecimal parseDecimal(String raw, BigDecimal fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return new BigDecimal(raw.trim().replace(",", ".").replace(" ", ""));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static boolean showDbConfigDialog() {
        DatabaseConfig.DbSettings current = DatabaseConfig.loadSettings();
        Dialog<DatabaseConfig.DbSettings> dialog = new Dialog<>();
        dialog.setTitle("Configuration MySQL");
        dialog.setHeaderText("Parametres de connexion au serveur MySQL");

        ButtonType saveBtn = new ButtonType("Enregistrer & Tester", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveBtn, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(16));

        TextField hostField = new TextField(current.getHost());
        TextField portField = new TextField(String.valueOf(current.getPort()));
        TextField dbField = new TextField(current.getDatabase());
        TextField userField = new TextField(current.getUser());
        PasswordField passField = new PasswordField();
        passField.setText(current.getPassword());

        grid.addRow(0, new Label("Hote MySQL :"), hostField);
        grid.addRow(1, new Label("Port :"), portField);
        grid.addRow(2, new Label("Base de donnees :"), dbField);
        grid.addRow(3, new Label("Utilisateur :"), userField);
        grid.addRow(4, new Label("Mot de passe :"), passField);
        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(bt -> {
            if (bt == saveBtn) {
                DatabaseConfig.DbSettings s = new DatabaseConfig.DbSettings();
                s.setHost(hostField.getText().trim());
                s.setPort(parseInt(portField.getText(), 3306));
                s.setDatabase(dbField.getText().trim());
                s.setUser(userField.getText().trim());
                s.setPassword(passField.getText());
                s.setAutoInit(true);
                return s;
            }
            return null;
        });

        Optional<DatabaseConfig.DbSettings> result = dialog.showAndWait();
        if (result.isPresent()) {
            try {
                DatabaseConfig.saveSettings(result.get());
                DatabaseConfig.initializeSchemaAndSeed();
                showInfo("Connexion MySQL reussie", "Base de donnees initialisee et prete.");
                return true;
            } catch (Exception e) {
                showError("Echec connexion MySQL", e.getMessage());
            }
        }
        return false;
    }
}
