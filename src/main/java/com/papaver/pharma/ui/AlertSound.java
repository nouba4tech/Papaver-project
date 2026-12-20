package com.papaver.pharma.ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Toolkit;

/** Joue le son d'avertissement de Windows (celui choisi dans les reglages de sons du poste). */
final class AlertSound {
    private static final Logger LOG = LoggerFactory.getLogger(AlertSound.class);

    private AlertSound() {
    }

    static void play() {
        Thread t = new Thread(() -> {
            try {
                Toolkit toolkit = Toolkit.getDefaultToolkit();
                if (toolkit.getDesktopProperty("win.sound.exclamation") instanceof Runnable sound) {
                    sound.run();
                } else {
                    toolkit.beep();
                }
            } catch (Throwable e) {
                LOG.warn("Son d'alerte indisponible: {}", e.getMessage());
            }
        }, "papaver-alert-sound");
        t.setDaemon(true);
        t.start();
    }
}
