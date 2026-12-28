package com.papaver.pharma.ui;

import com.papaver.pharma.backup.DatabaseBackup;
import com.papaver.pharma.backup.ProductDatabase;
import com.papaver.pharma.backup.TableExport;
import com.papaver.pharma.config.AppSession;
import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.dao.SaleAndAuditDao;
import com.papaver.pharma.service.OfflineSyncService;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.function.Consumer;

/** Onglet "Sauvegarde" des parametres : exporter la base, ou la remplacer par un fichier. */
final class BackupView {
    private final Runnable onImported;
    private final ProgressIndicator spinner = new ProgressIndicator();
    private final Label status = new Label();
    private final VBox content = new VBox(18);
    private File lastFolder;

    /** @param onImported appele apres un import : la session en cours n'est plus valable */
    BackupView(Runnable onImported) {
        this.onImported = onImported;
    }

    VBox createView() {
        GridPane exports = new GridPane();
        exports.setHgap(16);
        exports.setVgap(12);
        exportRow(exports, 0, "Sauvegarder (.sql)", "btn-primary", "sql", "Sauvegarde SQL",
                "Copie complète, photos comprises. C'est le fichier à garder pour tout restaurer.", DatabaseBackup::exportSql);
        exportRow(exports, 1, "Exporter vers Excel", "btn-secondary", "xlsx", "Classeur Excel",
                "Une feuille par table. Sans les mots de passe ni les photos.", TableExport::exportExcel);
        exportRow(exports, 2, "Exporter vers Access", "btn-secondary", "accdb", "Base Access",
                "Base Access prête à ouvrir. Sans les mots de passe ni les photos.", TableExport::exportAccess);

        Button importBtn = new Button("Importer une base (.sql)");
        importBtn.getStyleClass().add("btn-danger");
        importBtn.setOnAction(e -> chooseAndImport());
        Label importHelp = new Label("Remplace toutes les données actuelles par celles du fichier. "
                + "La base actuelle est d'abord sauvegardée automatiquement.");
        importHelp.setWrapText(true);

        Label exportTitle = new Label("Exporter");
        exportTitle.getStyleClass().add("product-card-title");
        Label importTitle = new Label("Importer");
        importTitle.getStyleClass().add("product-card-title");
        Label privacy = new Label("Ces fichiers contiennent des données de patients : gardez-les en lieu sûr.");
        privacy.getStyleClass().add("kpi-label");

        GridPane shared = new GridPane();
        shared.setHgap(16);
        shared.setVgap(12);
        exportRow(shared, 0, "Exporter les produits (.zip)", "btn-secondary", "zip", "Base de produits",
                "Produits, prix et photos, sans stock. Pour équiper une autre pharmacie.", p -> ProductDatabase.export(p, false));
        exportRow(shared, 1, "Exporter produits + stock (.zip)", "btn-secondary", "zip", "Base de produits",
                "Les mêmes, avec les lots, quantités et dates de péremption.", p -> ProductDatabase.export(p, true));
        Button productsBtn = new Button("Importer des produits (.zip)");
        productsBtn.setMinWidth(210);
        productsBtn.setOnAction(e -> chooseAndImportProducts());
        Label productsHelp = new Label("Ajoute les produits absents, sans rien effacer ni modifier.");
        productsHelp.setWrapText(true);
        shared.addRow(2, productsBtn, productsHelp);
        Button sheetBtn = new Button("Importer Excel ou CSV");
        sheetBtn.getStyleClass().add("btn-primary");
        sheetBtn.setMinWidth(210);
        sheetBtn.setOnAction(e -> chooseAndImportSheet());
        Label sheetHelp = new Label("Votre propre liste de produits (.xlsx ou .csv), avec prix, quantités et péremptions.");
        sheetHelp.setWrapText(true);
        shared.addRow(3, sheetBtn, sheetHelp);
        exportRow(shared, 4, "Modèle Excel à remplir", "btn-secondary", "csv", "Fichier CSV",
                "Un fichier vide avec les bons titres de colonnes, à ouvrir dans Excel.", ProductDatabase::writeTemplate);
        Label sharedTitle = new Label("Partager la base de produits");
        sharedTitle.getStyleClass().add("product-card-title");
        Label sharedHelp = new Label("Ces fichiers ne contiennent ni patients, ni ventes, ni comptes.");
        sharedHelp.getStyleClass().add("kpi-label");

        spinner.setPrefSize(22, 22);
        status.setWrapText(true);
        status.setMinHeight(Region.USE_PREF_SIZE);
        HBox progress = new HBox(10, spinner, status);
        progress.setAlignment(Pos.CENTER_LEFT);
        spinner.setVisible(false);

        content.getChildren().setAll(sharedTitle, shared, sharedHelp, exportTitle, exports, privacy, importTitle, new VBox(8, importHelp, importBtn));
        VBox card = new VBox(18, content, progress);
        card.setPadding(new Insets(18));
        card.getStyleClass().add("card");
        ScrollPane scroll = new ScrollPane(card);
        scroll.getStyleClass().add("plain-scroll");
        scroll.setFitToWidth(true);
        return new VBox(scroll);
    }

    private interface Export {
        void write(Path target) throws Exception;
    }

    private void exportRow(GridPane grid, int row, String text, String style, String extension, String type, String help, Export export) {
        Button b = new Button(text);
        b.getStyleClass().add(style);
        b.setMinWidth(210);
        b.setOnAction(e -> {
            FileChooser chooser = chooser(type, extension);
            chooser.setTitle(text);
            chooser.setInitialFileName("iddopharm-" + LocalDate.now() + "." + extension);
            File file = chooser.showSaveDialog(content.getScene().getWindow());
            if (file == null) {
                return;
            }
            lastFolder = file.getParentFile();
            run("Export en cours...", () -> {
                export.write(file.toPath());
                audit("EXPORT_DB", file.getName());
                return file;
            }, f -> status.setText("Fichier enregistré : " + f + " (" + Math.max(1, f.length() / 1024) + " Ko)"));
        });
        Label l = new Label(help);
        l.setWrapText(true);
        grid.addRow(row, b, l);
    }

    private FileChooser chooser(String type, String extension) {
        FileChooser chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(type, "*." + extension));
        File start = lastFolder != null ? lastFolder : new File(System.getProperty("user.home"), "Documents");
        if (Files.isDirectory(start.toPath())) {
            chooser.setInitialDirectory(start);
        }
        return chooser;
    }

    private void chooseAndImportProducts() {
        FileChooser chooser = chooser("Base de produits", "zip");
        chooser.setTitle("Importer des produits");
        File file = chooser.showOpenDialog(content.getScene().getWindow());
        if (file == null) {
            return;
        }
        boolean stock;
        try {
            stock = ProductDatabase.hasStock(file.toPath()) && UiUtils.confirm("Importer le stock",
                    "Ce fichier contient aussi du stock.\n\nL'ajouter pour les produits qui n'ont encore aucun lot ici ?"
                            + "\nRépondez Annuler pour n'importer que les produits.");
        } catch (Exception e) {
            UiUtils.showError("Fichier illisible", e.getMessage());
            return;
        }
        boolean withStock = stock;
        run("Import des produits...", () -> {
            ProductDatabase.Report report = ProductDatabase.importZip(file.toPath(), withStock);
            audit("IMPORT_PRODUCTS", file.getName());
            return report;
        }, r -> status.setText(r.added() + " produit(s) ajouté(s), " + r.alreadyThere() + " déjà présent(s), "
                + r.lots() + " lot(s) et " + r.photos() + " photo(s) importés. Vérifiez les prix avant de vendre."));
    }

    private void chooseAndImportSheet() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Importer une liste de produits");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel ou CSV", "*.xlsx", "*.csv"));
        File file = chooser.showOpenDialog(content.getScene().getWindow());
        if (file == null) {
            return;
        }
        run("Import des produits...", () -> {
            ProductDatabase.SheetReport result = ProductDatabase.importSpreadsheet(file.toPath());
            audit("IMPORT_PRODUCTS", file.getName());
            return result;
        }, r -> UiUtils.showInfo("Import terminé", r.report().added() + " produit(s) ajouté(s), "
                + r.report().alreadyThere() + " déjà présent(s), " + r.report().lots() + " lot(s) de stock.\n\n"
                + (r.withoutExpiry() > 0 ? r.withoutExpiry() + " quantité(s) ignorée(s) : date de péremption absente ou illisible.\n" : "")
                + (r.withoutPrice() > 0 ? r.withoutPrice() + " ligne(s) sans prix de vente : à compléter dans Stocks.\n" : "")));
    }

    private void chooseAndImport() {
        int pending = new OfflineSyncService().getPendingCount();
        if (pending > 0) {
            UiUtils.showError("Ventes en attente", pending + " vente(s) faite(s) hors-ligne ne sont pas encore enregistrées "
                    + "dans la base. Attendez leur envoi avant d'importer une autre base.");
            return;
        }
        FileChooser chooser = chooser("Sauvegarde SQL", "sql");
        chooser.setTitle("Importer une base");
        File file = chooser.showOpenDialog(content.getScene().getWindow());
        if (file == null || !UiUtils.confirm("Remplacer la base", "Toutes les données de « "
                + DatabaseConfig.loadSettings().getDatabase() + " » seront remplacées par celles de " + file.getName()
                + ".\n\nFermez d'abord IddoPharm sur les autres postes. Ensuite, il faudra se reconnecter avec "
                + "un compte de la base importée.\n\nContinuer ?")) {
            return;
        }
        // Aucune vente ni saisie pendant le remplacement de la base
        Parent screen = content.getScene().getRoot();
        screen.setDisable(true);
        run("Import en cours, ne fermez pas l'application...", () -> DatabaseBackup.importSql(file.toPath()), safety -> {
            screen.setDisable(false);
            UiUtils.showInfo("Base importée", "Les données de " + file.getName() + " sont en place.\n\n"
                    + "L'ancienne base est sauvegardée ici :\n" + safety);
            onImported.run();
        }, () -> screen.setDisable(false));
    }

    private interface Work<T> {
        T run() throws Exception;
    }

    private <T> void run(String message, Work<T> work, Consumer<T> onDone) {
        run(message, work, onDone, () -> { });
    }

    private <T> void run(String message, Work<T> work, Consumer<T> onDone, Runnable onFailed) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.run();
            }
        };
        content.setDisable(true);
        spinner.setVisible(true);
        status.setText(message);
        task.setOnSucceeded(e -> {
            finish("");
            onDone.accept(task.getValue());
        });
        task.setOnFailed(e -> {
            finish("");
            onFailed.run();
            UiUtils.showError("Opération impossible", String.valueOf(task.getException().getMessage()));
        });
        // pas un thread "daemon" : fermer la fenetre ne doit pas couper un import au milieu
        new Thread(task, "papaver-backup").start();
    }

    private void finish(String message) {
        content.setDisable(false);
        spinner.setVisible(false);
        status.setText(message);
    }

    private static void audit(String action, String details) {
        var user = AppSession.getCurrentUser();
        if (user != null) {
            new SaleAndAuditDao().recordAuditLog(user.getId(), user.getUsername(), action, "DATABASE", null, details);
        }
    }
}
