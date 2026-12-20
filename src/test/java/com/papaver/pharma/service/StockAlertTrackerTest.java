package com.papaver.pharma.service;

import com.papaver.pharma.model.Medication;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockAlertTrackerTest {

    private static Medication med(long id, int stock, int unitsPerBox) {
        Medication m = new Medication();
        m.setId(id);
        m.setAvailableStock(stock);
        m.setUnitsPerBox(unitsPerBox);
        return m;
    }

    @Test
    void thresholdIsCountedInBoxes() {
        assertTrue(StockAlertTracker.isCritical(med(1, 5, 1), 5));
        assertFalse(StockAlertTracker.isCritical(med(1, 6, 1), 5));
        assertTrue(StockAlertTracker.isCritical(med(1, 150, 30), 5));
        assertFalse(StockAlertTracker.isCritical(med(1, 151, 30), 5));
    }

    @Test
    void ringsOncePerProductThenAgainWhenOutOfStock() {
        StockAlertTracker t = new StockAlertTracker();
        assertFalse(t.update(List.of()));
        assertTrue(t.update(List.of(med(1, 5, 1))));
        assertFalse(t.update(List.of(med(1, 4, 1))));
        assertTrue(t.update(List.of(med(1, 4, 1), med(2, 3, 1))));
        assertTrue(t.update(List.of(med(1, 0, 1), med(2, 3, 1))));
        assertFalse(t.update(List.of(med(1, 0, 1), med(2, 3, 1))));
    }

    @Test
    void ringsAgainAfterRestocking() {
        StockAlertTracker t = new StockAlertTracker();
        assertTrue(t.update(List.of(med(1, 5, 1))));
        assertFalse(t.update(List.of()));
        assertTrue(t.update(List.of(med(1, 5, 1))));
    }
}
