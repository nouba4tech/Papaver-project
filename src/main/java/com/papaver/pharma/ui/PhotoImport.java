package com.papaver.pharma.ui;

import com.papaver.pharma.model.Medication;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Import de photos en lot : chaque fichier d'un dossier est associe a un produit
 * par son nom ("Doliprane 1000 mg.jpg") ou son code-barres ("3400930001011.jpg"),
 * puis nettoye (fond uni remplace par du blanc, recadrage, format commun).
 */
final class PhotoImport {
    static final Set<String> EXTENSIONS = Set.of("jpg", "jpeg", "png", "bmp", "gif");

    /** Taille commune des photos enregistrees. */
    static final int W = 640;
    static final int H = 480;
    private static final int MARGIN = 20;
    /** Ecart de couleur toleree pour reconnaitre le fond. */
    private static final int TOLERANCE = 38;
    /** En dessous, le fond n'est pas assez net pour etre retire proprement. */
    private static final double MIN_BORDER = 0.97;
    /** Au-dessus, la decoupe laisserait des traces (mesure : photo sur fond blanc 5, fond bois 34, ombres 54). */
    private static final double MAX_RAGGED = 11;

    private PhotoImport() {
    }

    record Result(int imported, List<String> unmatched, List<String> failed) {
    }

    static boolean isImage(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return f.isFile() && dot > 0 && EXTENSIONS.contains(n.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    static String baseName(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /**
     * Produit correspondant a un nom de fichier (sans extension) : code-barres exact,
     * sinon nom commercial complet, sinon nom sans dosage s'il ne designe qu'un produit.
     */
    static Optional<Medication> match(List<Medication> meds, String fileBase) {
        String base = fileBase.trim();
        if (base.matches("\\d{6,}")) {
            for (Medication m : meds) {
                if (m.getBarcode() != null && m.getBarcode().trim().equals(base)) {
                    return Optional.of(m);
                }
            }
        }
        String slug = ProductImages.slug(base);
        if (slug.isEmpty()) {
            return Optional.empty();
        }
        for (Medication m : meds) {
            if (m.getCommercialName() != null && ProductImages.slug(m.getCommercialName()).equals(slug)) {
                return Optional.of(m);
            }
        }
        List<Medication> byBrand = new ArrayList<>();
        for (Medication m : meds) {
            if (m.getCommercialName() != null && ProductImages.slug(brand(m.getCommercialName())).equals(slug)) {
                byBrand.add(m);
            }
        }
        return byBrand.size() == 1 ? Optional.of(byBrand.get(0)) : Optional.empty();
    }

    /** "Doliprane 1000 mg" -> "Doliprane" ; "Bactrim Forte 800/160 mg" -> "Bactrim Forte". */
    static String brand(String name) {
        return name.replaceFirst("\\s+\\d.*$", "").trim();
    }

    // ------------------------------------------------------------------ nettoyage

    /** Lit, nettoie et convertit une photo en JPEG au format commun. */
    static byte[] cleanToJpeg(File file) throws IOException {
        BufferedImage src = ImageIO.read(file);
        if (src == null) {
            throw new IOException("Ce fichier n'est pas une image JPG, PNG, BMP ou GIF.");
        }
        BufferedImage out = clean(src);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "jpg", bytes);
        return bytes.toByteArray();
    }

    /** Photo gardee telle quelle (CNI), seulement reduite a 1400 pixels de cote. */
    static byte[] shrinkToJpeg(File file) throws IOException {
        BufferedImage src = ImageIO.read(file);
        if (src == null) {
            throw new IOException("Ce fichier n'est pas une image lisible.");
        }
        double k = Math.min(1.0, 1400.0 / Math.max(src.getWidth(), src.getHeight()));
        BufferedImage out = new BufferedImage((int) Math.max(1, src.getWidth() * k),
                (int) Math.max(1, src.getHeight() * k), BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = out.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, out.getWidth(), out.getHeight(), java.awt.Color.WHITE, null);
        g.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "jpg", bytes);
        return bytes.toByteArray();
    }

    /** Image copiee dans le presse-papiers : memes nettoyage et format qu'un fichier. */
    static byte[] cleanToJpeg(javafx.scene.image.Image image) throws IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        javafx.scene.image.PixelReader pixels = image.getPixelReader();
        if (pixels == null || w < 1 || h < 1) {
            throw new IOException("L'image copiée est illisible.");
        }
        BufferedImage src = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                src.setRGB(x, y, pixels.getArgb(x, y));
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(clean(src), "jpg", bytes);
        return bytes.toByteArray();
    }

    /**
     * Si le fond est uni (coins de meme couleur, tout le tour reconnu), il est remplace par du
     * blanc a partir des bords et l'image est recadree sur le produit ; sinon (bois, tissu...)
     * la photo est gardee entiere, sans traces de detourage. Dans tous les cas, la photo est centree sur un
     * fond blanc de {@value #W} x {@value #H}.
     */
    static BufferedImage clean(BufferedImage original) {
        BufferedImage img = toRgb(shrink(original, 1200));
        int w = img.getWidth();
        int h = img.getHeight();
        int[] px = img.getRGB(0, 0, w, h, null, 0, w);

        int[] corners = {px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1]};
        int bg = average(corners);
        boolean uniform = true;
        for (int c : corners) {
            uniform &= distance(c, bg) < TOLERANCE;
        }

        int minX = 0;
        int minY = 0;
        int maxX = w - 1;
        int maxY = h - 1;
        boolean[] background = uniform ? floodFromBorders(px, w, h, bg) : null;
        if (background != null && borderCoverage(background, w, h) >= MIN_BORDER
                && raggedness(background, w, h) <= MAX_RAGGED) {
            minX = w;
            minY = h;
            maxX = -1;
            maxY = -1;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    if (background[i]) {
                        px[i] = 0xFFFFFF;
                    } else {
                        minX = Math.min(minX, x);
                        maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y);
                        maxY = Math.max(maxY, y);
                    }
                }
            }
            if (maxX < minX || (maxX - minX) * (maxY - minY) < w * h / 50) {
                // presque tout ressemble au fond : on garde la photo telle quelle
                px = img.getRGB(0, 0, w, h, null, 0, w);
                minX = 0;
                minY = 0;
                maxX = w - 1;
                maxY = h - 1;
            }
            img.setRGB(0, 0, w, h, px, 0, w);
        }
        BufferedImage crop = img.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);

        double ratio = Math.min((double) (W - 2 * MARGIN) / crop.getWidth(), (double) (H - 2 * MARGIN) / crop.getHeight());
        ratio = Math.min(ratio, 2.0);
        int cw = Math.max(1, (int) Math.round(crop.getWidth() * ratio));
        int ch = Math.max(1, (int) Math.round(crop.getHeight() * ratio));
        BufferedImage canvas = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, W, H);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(crop, (W - cw) / 2, (H - ch) / 2, cw, ch, null);
        g.dispose();
        return canvas;
    }

    /**
     * Pixels du fond : relies aux bords et proches de sa couleur (pas de trou au milieu du produit).
     */
    private static boolean[] floodFromBorders(int[] px, int w, int h, int bg) {
        boolean[] seen = new boolean[w * h];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int x = 0; x < w; x++) {
            seed(queue, seen, px, x, bg);
            seed(queue, seen, px, (h - 1) * w + x, bg);
        }
        for (int y = 0; y < h; y++) {
            seed(queue, seen, px, y * w, bg);
            seed(queue, seen, px, y * w + w - 1, bg);
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % w;
            int y = i / w;
            if (x > 0) grow(queue, seen, px, i, i - 1, bg);
            if (x < w - 1) grow(queue, seen, px, i, i + 1, bg);
            if (y > 0) grow(queue, seen, px, i, i - w, bg);
            if (y < h - 1) grow(queue, seen, px, i, i + w, bg);
        }
        return seen;
    }

    private static void seed(ArrayDeque<Integer> queue, boolean[] seen, int[] px, int i, int bg) {
        if (!seen[i] && distance(px[i], bg) < TOLERANCE) {
            seen[i] = true;
            queue.add(i);
        }
    }

    private static void grow(ArrayDeque<Integer> queue, boolean[] seen, int[] px, int from, int i, int bg) {
        if (!seen[i] && distance(px[i], bg) < TOLERANCE) {
            seen[i] = true;
            queue.add(i);
        }
    }

    /**
     * Decoupe dechiquetee : longueur de la frontiere produit/fond rapportee a la racine de la
     * surface du produit. Une boite nette donne peu ; un fond texture (bois) beaucoup.
     */
    static double raggedness(boolean[] background, int w, int h) {
        long edge = 0;
        long area = 0;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x;
                if (!background[i]) {
                    area++;
                    if (background[i - 1] || background[i + 1] || background[i - w] || background[i + w]) {
                        edge++;
                    }
                }
            }
        }
        return area == 0 ? Double.MAX_VALUE : edge / Math.sqrt(area);
    }

    /** Part des pixels du bord reconnus comme fond (1 = tout le tour). */
    private static double borderCoverage(boolean[] background, int w, int h) {
        int hit = 0;
        for (int x = 0; x < w; x++) {
            hit += (background[x] ? 1 : 0) + (background[(h - 1) * w + x] ? 1 : 0);
        }
        for (int y = 0; y < h; y++) {
            hit += (background[y * w] ? 1 : 0) + (background[y * w + w - 1] ? 1 : 0);
        }
        return hit / (2.0 * (w + h));
    }

    private static int distance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static int average(int[] colors) {
        int r = 0;
        int g = 0;
        int b = 0;
        for (int c : colors) {
            r += (c >> 16) & 0xFF;
            g += (c >> 8) & 0xFF;
            b += c & 0xFF;
        }
        int n = colors.length;
        return ((r / n) << 16) | ((g / n) << 8) | (b / n);
    }

    private static BufferedImage shrink(BufferedImage src, int max) {
        double ratio = Math.min(1, (double) max / Math.max(src.getWidth(), src.getHeight()));
        if (ratio >= 1) {
            return src;
        }
        int w = Math.max(1, (int) Math.round(src.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(src.getHeight() * ratio));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, java.awt.Color.WHITE, null);
        g.dispose();
        return out;
    }

    /** Copie en RGB (les PNG transparents deviennent blancs). */
    private static BufferedImage toRgb(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, java.awt.Color.WHITE, null);
        g.dispose();
        return out;
    }
}
