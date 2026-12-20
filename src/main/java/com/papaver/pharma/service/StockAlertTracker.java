package com.papaver.pharma.service;

import com.papaver.pharma.model.Medication;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Retient les produits deja signales pour ne sonner qu'une fois par produit :
 * au passage sous le seuil, puis de nouveau s'il tombe en rupture.
 * Un produit reapprovisionne sera signale de nouveau a la prochaine baisse.
 */
public final class StockAlertTracker {
    /** Seuil d'alerte par defaut, en boites. */
    public static final int DEFAULT_THRESHOLD = 5;

    /** Produit signale -> etait-il deja en rupture ? */
    private Map<Long, Boolean> signalled = new HashMap<>();

    public static boolean isCritical(Medication m, int thresholdBoxes) {
        return m.isEverStocked() && m.getAvailableStock() <= (long) thresholdBoxes * Math.max(1, m.getUnitsPerBox());
    }

    /**
     * @param critical tous les produits actuellement sous le seuil
     * @return vrai s'il y a quelque chose de nouveau a signaler
     */
    public boolean update(List<Medication> critical) {
        boolean isNew = false;
        Map<Long, Boolean> current = new HashMap<>();
        for (Medication m : critical) {
            boolean out = m.getAvailableStock() <= 0;
            Boolean before = signalled.get(m.getId());
            if (before == null || (out && !before)) {
                isNew = true;
            }
            current.put(m.getId(), out);
        }
        signalled = current;
        return isNew;
    }
}
