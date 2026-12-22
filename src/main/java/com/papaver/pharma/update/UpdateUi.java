package com.papaver.pharma.update;

import com.papaver.pharma.config.LocalDatabase;
import com.papaver.pharma.ui.UiUtils;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Mise a jour cote interface.
 *
 * <p>Le telechargement se fait en arriere-plan, sans fenetre ({@link #downloadInBackground}) :
 * l'application reste utilisable. La petite fenetre n'apparait que pour l'installation,
 * qui ne dure que quelques secondes une fois le fichier pret.</p>
 */
public final class UpdateUi {
    private static final Logger LOG = LoggerFactory.getLogger(UpdateUi.class);

    private UpdateUi() {
    }

    /**
     * Telecharge la mise a jour dans un fil separe, puis appelle {@code onReady} (sur le fil JavaFX)
     * avec le MSI verifie. En cas d'echec, rien n'est affiche : le telechargement reprendra
     * au prochain demarrage ou a la prochaine verification.
     */
    public static void downloadInBackground(UpdateService service, UpdateService.Release release,
                                            Consumer<Path> onReady) {
        Thread t = new Thread(() -> {
            try {
                Path msi = service.download(release, p -> { });
                Platform.runLater(() -> onReady.accept(msi));
            } catch (Exception e) {
                LOG.info("Mise a jour {} non telechargee pour l'instant : {}", release.version(), e.getMessage());
            }
        }, "papaver-update-download");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /**
     * Installe tout de suite (bouton "Mettre a jour maintenant") : telecharge ce qui manque
     * en montrant la progression, puis installe et redemarre.
     */
    public static void installNow(Window owner, UpdateService service, UpdateService.Release release) {
        Stage stage = new Stage(StageStyle.UTILITY);
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }
        stage.setTitle("Mise a jour de Papaver-Pharma");
        stage.setOnCloseRequest(e -> e.consume());

        Label title = new Label("Mise a jour vers la version " + release.version());
        title.getStyleClass().add("activation-step");
        Label info = new Label("Telechargement en cours... L'application redemarrera toute seule.");
        info.setWrapText(true);
        ProgressBar bar = new ProgressBar(0);
        bar.setPrefWidth(380);

        VBox box = new VBox(12, title, info, bar);
        box.setPadding(new Insets(22));
        box.getStyleClass().add("card");
        Scene scene = new Scene(box, 440, 150);
        scene.getStylesheets().add(Objects.requireNonNull(
                UpdateUi.class.getResource("/styles/papaver.css")).toExternalForm());
        stage.setScene(scene);
        stage.show();

        Thread worker = new Thread(() -> {
            try {
                Path msi = service.download(release, p -> Platform.runLater(() -> bar.setProgress(p)));
                Platform.runLater(() -> {
                    bar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
                    info.setText("Installation... l'application va redemarrer.");
                });
                installAndExit(service, msi);
            } catch (Exception e) {
                LOG.warn("Mise a jour echouee : {}", e.getMessage());
                Platform.runLater(() -> {
                    stage.setOnCloseRequest(null);
                    stage.close();
                    UiUtils.showError("Mise a jour impossible",
                            "La mise a jour n'a pas pu etre installee : " + e.getMessage()
                                    + "\nVous pouvez continuer a utiliser la version actuelle.");
                });
            }
        }, "papaver-update");
        worker.setDaemon(true);
        worker.start();
    }

    /** Ferme la base, lance l'installateur detache et quitte l'application. */
    private static void installAndExit(UpdateService service, Path msi) throws Exception {
        LocalDatabase.stop();
        service.launchInstallerAndRestart(msi);
        Thread.sleep(800);
        Platform.runLater(() -> {
            Platform.exit();
            System.exit(0);
        });
    }
}
