package com.papaver.pharma;

import com.papaver.pharma.config.DatabaseConfig;
import javafx.application.Application;

/**
 * Point d'entree principal compatible lancement direct sans configuration module-path manuelle.
 */
public final class Launcher {
    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        if (args != null && args.length > 0 && "--init-db".equals(args[0])) {
            DatabaseConfig.initializeSchemaAndSeed();
            DatabaseConfig.close();
            System.out.println("Papaver-Pharma: schema MySQL initialise avec succes.");
            return;
        }
        Application.launch(PapaverApplication.class, args);
    }
}
