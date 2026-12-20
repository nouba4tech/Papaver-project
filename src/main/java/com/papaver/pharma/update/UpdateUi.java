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

/** Fenetre de progression : telechargement, installation, redemarrage. */
public final class UpdateUi {
    private static final Logger LOG = LoggerFactory.getLogger(UpdateUi.class);

    private UpdateUi() {
    }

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
                Platform.runLater(() -> info.setText("Installation... l'application va redemarrer."));
                LocalDatabase.stop();
                service.launchInstallerAndRestart(msi);
                Thread.sleep(800);
                Platform.runLater(() -> {
                    Platform.exit();
                    System.exit(0);
                });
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
}
