package com.papaver.pharma;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.config.LocalDatabase;
import com.papaver.pharma.license.LicenseService;
import com.papaver.pharma.ui.ActivationView;
import com.papaver.pharma.ui.LoginView;
import com.papaver.pharma.ui.MainShell;
import com.papaver.pharma.update.UpdateService;
import com.papaver.pharma.update.UpdateUi;
import javafx.application.Platform;
import javafx.application.Application;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.image.Image;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.Objects;

public class PapaverApplication extends Application {
    private static final Logger LOG = LoggerFactory.getLogger(PapaverApplication.class);

    private Stage primaryStage;
    private final LicenseService license = new LicenseService();
    private final UpdateService updates = new UpdateService();
    /** Session ouverte (null sur l'ecran de connexion ou d'activation). */
    private MainShell currentShell;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        loadBundledFonts();
        brandEveryWindow();
        primaryStage.setTitle("IddoPharm — La gestion d'officine");
        primaryStage.setMinWidth(1120);
        primaryStage.setMinHeight(720);
        Label wait = new Label("Préparation de la base de données...");
        VBox splash = new VBox(16, new ProgressIndicator(), wait);
        splash.setAlignment(Pos.CENTER);
        setSceneRoot(splash, 900, 650);
        primaryStage.show();

        // Hors du fil d'affichage : au tout premier lancement, la base se cree en quelques secondes
        Thread t = new Thread(() -> {
            try {
                LocalDatabase.prepare();
                DatabaseConfig.initializeSchemaAndSeed();
            } catch (Exception e) {
                LOG.warn("Initialisation MySQL differee (l'utilisateur pourra configurer la connexion au login): {}", e.getMessage());
            }
            Platform.runLater(() -> {
                showEntry();
                checkForUpdateAsync();
            });
        }, "papaver-demarrage");
        t.setDaemon(true);
        t.start();
    }

    /** Ecran d'activation si l'essai ou la licence est termine, sinon connexion. */
    private void showEntry() {
        LicenseService.Status status = license.status();
        if (status.isBlocked()) {
            currentShell = null;
            setSceneRoot(ActivationView.createBlockingView(license, status, this::showEntry), 900, 650);
        } else {
            showLogin();
        }
    }

    private void showLogin() {
        currentShell = null;
        LoginView loginView = new LoginView(user -> showMainShell());
        setSceneRoot(loginView.createView(), 900, 650);
    }

    private void showMainShell() {
        if (license.status().isBlocked()) {
            showEntry();
            return;
        }
        MainShell shell = new MainShell(this::showEntry, license, updates);
        currentShell = shell;
        setSceneRoot(shell.createView(), 1280, 820);
        primaryStage.setMaximized(true);
    }

    /**
     * Au demarrage : si une nouvelle version existe, elle se telecharge en arriere-plan
     * (l'application reste utilisable). Une fois prete, elle s'installe tout de suite si
     * personne n'est connecte ; sinon un bandeau propose de redemarrer pour l'installer.
     */
    private void checkForUpdateAsync() {
        Thread t = new Thread(() -> updates.findNewer().ifPresent(release ->
                UpdateUi.downloadInBackground(updates, release, msi -> {
                    if (currentShell == null) {
                        UpdateUi.installNow(primaryStage, updates, release);
                    } else {
                        currentShell.showUpdateAvailable(release);
                    }
                })), "papaver-update-check");
        t.setDaemon(true);
        t.start();
    }

    private void setSceneRoot(Parent root, double width, double height) {
        Scene scene = new Scene(root, width, height);
        String css = Objects.requireNonNull(getClass().getResource("/styles/papaver.css")).toExternalForm();
        scene.getStylesheets().add(css);
        primaryStage.setScene(scene);
    }

    @Override
    public void stop() {
        DatabaseConfig.close();
        LocalDatabase.stop();
    }

    /** Icone et charte graphique sur chaque fenetre, y compris les boites de dialogue. */
    private void brandEveryWindow() {
        Image icon = null;
        try (InputStream in = getClass().getResourceAsStream("/images/iddopharm-icon.png")) {
            if (in != null) {
                icon = new Image(in);
            }
        } catch (Exception e) {
            LOG.warn("Chargement icone impossible: {}", e.getMessage());
        }
        Image appIcon = icon;
        String css = Objects.requireNonNull(getClass().getResource("/styles/papaver.css")).toExternalForm();
        Window.getWindows().addListener((ListChangeListener<Window>) change -> {
            while (change.next()) {
                for (Window window : change.getAddedSubList()) {
                    if (window instanceof Stage s) {
                        if (appIcon != null && s.getIcons().isEmpty()) {
                            s.getIcons().add(appIcon);
                        }
                        if (s.getScene() != null && !s.getScene().getStylesheets().contains(css)) {
                            s.getScene().getStylesheets().add(css);
                        }
                    }
                }
            }
        });
    }

    private void loadBundledFonts() {
        String[] fonts = {
                "/fonts/Poppins-Regular.ttf",
                "/fonts/Poppins-Medium.ttf",
                "/fonts/Poppins-SemiBold.ttf",
                "/fonts/Poppins-Bold.ttf"
        };
        for (String path : fonts) {
            try (InputStream in = getClass().getResourceAsStream(path)) {
                if (in != null) {
                    Font.loadFont(in, 13);
                }
            } catch (Exception e) {
                LOG.warn("Impossible de charger la police {}: {}", path, e.getMessage());
            }
        }
    }
}
