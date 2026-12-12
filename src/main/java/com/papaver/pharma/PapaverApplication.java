package com.papaver.pharma;

import com.papaver.pharma.config.DatabaseConfig;
import com.papaver.pharma.ui.LoginView;
import com.papaver.pharma.ui.MainShell;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.Objects;

public class PapaverApplication extends Application {
    private static final Logger LOG = LoggerFactory.getLogger(PapaverApplication.class);

    private Stage primaryStage;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        loadBundledFonts();
        try (InputStream iconStream = getClass().getResourceAsStream("/images/papaver-logo.jpg")) {
            if (iconStream != null) {
                primaryStage.getIcons().add(new Image(iconStream));
            }
        } catch (Exception e) {
            LOG.warn("Chargement icone impossible: {}", e.getMessage());
        }
        try {
            DatabaseConfig.initializeSchemaAndSeed();
        } catch (Exception e) {
            LOG.warn("Initialisation MySQL differee (l'utilisateur pourra configurer la connexion au login): {}", e.getMessage());
        }

        primaryStage.setTitle("Pharmacie Papaver — Gestion Officine & POS MySQL");
        primaryStage.setMinWidth(1120);
        primaryStage.setMinHeight(720);
        showLogin();
        primaryStage.show();
    }

    private void showLogin() {
        LoginView loginView = new LoginView(user -> showMainShell());
        setSceneRoot(loginView.createView(), 900, 650);
    }

    private void showMainShell() {
        MainShell shell = new MainShell(this::showLogin);
        setSceneRoot(shell.createView(), 1280, 820);
        primaryStage.setMaximized(true);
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
