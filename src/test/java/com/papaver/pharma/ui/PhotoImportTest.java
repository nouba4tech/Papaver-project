package com.papaver.pharma.ui;

import com.papaver.pharma.model.Medication;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoImportTest {
    private static Medication med(long id, String name, String barcode) {
        Medication m = new Medication();
        m.setId(id);
        m.setCommercialName(name);
        m.setBarcode(barcode);
        return m;
    }

    private final List<Medication> meds = List.of(
            med(1, "Doliprane 1000 mg", "3400930001011"),
            med(2, "Doliprane 2,4 %", "3400930009999"),
            med(3, "Duphalac 10 g/15 ml", null),
            med(4, "Rocéphine 1 g", null));

    @Test
    void matchesByBarcodeNameOrUniqueBrand() {
        assertEquals(1, PhotoImport.match(meds, "3400930001011").orElseThrow().getId());
        assertEquals(1, PhotoImport.match(meds, "doliprane 1000 MG").orElseThrow().getId());
        assertEquals(3, PhotoImport.match(meds, "Duphalac 10 g-15 ml").orElseThrow().getId());
        assertEquals(3, PhotoImport.match(meds, "duphalac").orElseThrow().getId());
        assertEquals(4, PhotoImport.match(meds, "Rocephine").orElseThrow().getId());
        // deux Doliprane : le nom seul est ambigu
        assertTrue(PhotoImport.match(meds, "Doliprane").isEmpty());
        assertTrue(PhotoImport.match(meds, "IMG_2034").isEmpty());
    }

    /** Boite rouge sur fond gris uni : le fond devient blanc et la boite est recadree au centre. */
    @Test
    void replacesPlainBackgroundAndFrames() {
        BufferedImage src = new BufferedImage(1000, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = src.createGraphics();
        g.setColor(new Color(150, 150, 140));
        g.fillRect(0, 0, 1000, 800);
        g.setColor(new Color(200, 30, 30));
        g.fillRect(100, 500, 300, 200); // boite dans un coin
        g.dispose();

        BufferedImage out = PhotoImport.clean(src);
        assertEquals(PhotoImport.W, out.getWidth());
        assertEquals(PhotoImport.H, out.getHeight());
        assertEquals(0xFFFFFF, out.getRGB(5, 5) & 0xFFFFFF, "fond blanc");
        int center = out.getRGB(PhotoImport.W / 2, PhotoImport.H / 2);
        assertTrue(((center >> 16) & 0xFF) > 150 && ((center >> 8) & 0xFF) < 80, "boite au centre");
    }
}
