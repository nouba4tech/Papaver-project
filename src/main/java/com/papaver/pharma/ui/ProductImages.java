package com.papaver.pharma.ui;

import com.papaver.pharma.dao.MedicationAndBatchDao;
import com.papaver.pharma.model.Medication;
import com.papaver.pharma.service.CurrencyService;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Image d'un produit : la photo enregistree en base, sinon une boite dessinee
 * aux couleurs de sa zone avec son nom, sa DCI et son dosage.
 */
final class ProductImages {
    private static final double W = 320;
    private static final double H = 240;
    private static final int PHOTO_MAX = 480;

    private static final MedicationAndBatchDao DAO = new MedicationAndBatchDao();
    private static final Map<Long, Entry> CACHE = new HashMap<>();

    private record Entry(String key, Image image) {
    }

    private ProductImages() {
    }

    // ------------------------------------------------------------------ images

    static Image of(Medication m) {
        String key = m.getPhotoVersion() + "|" + m.getCommercialName() + "|" + m.getDci() + "|" + m.getDosage()
                + "|" + m.getForm() + "|" + m.getZoneColor() + "|" + m.getLocationCode();
        Entry cached = CACHE.get(m.getId());
        if (cached != null && cached.key.equals(key)) {
            return cached.image;
        }
        Image image = null;
        if (m.getPhotoVersion() > 0) {
            try {
                image = DAO.findPhoto(m.getId()).map(b -> new Image(new ByteArrayInputStream(b))).orElse(null);
            } catch (Exception e) {
                return drawn(m); // hors-ligne : on reessaiera la photo plus tard
            }
        }
        if (image == null || image.isError()) {
            image = drawn(m);
        }
        CACHE.put(m.getId(), new Entry(key, image));
        return image;
    }

    static void forget(long medicationId) {
        CACHE.remove(medicationId);
    }

    /** Photo choisie par l'utilisateur, reduite et convertie en JPEG pour rester legere en base. */
    static byte[] toJpeg(File file) throws IOException {
        BufferedImage src = ImageIO.read(file);
        if (src == null) {
            throw new IOException("Ce fichier n'est pas une image JPG, PNG, BMP ou GIF.");
        }
        double ratio = Math.min(1, (double) PHOTO_MAX / Math.max(src.getWidth(), src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(src.getHeight() * ratio));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, java.awt.Color.WHITE, null);
        g.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "jpg", bytes);
        return bytes.toByteArray();
    }

    // ------------------------------------------------------------------ boite dessinee

    static Image drawn(Medication m) {
        Color color = Color.web(m.getZoneColor() != null ? m.getZoneColor() : "#607D8B");
        Canvas canvas = new Canvas(W, H);
        GraphicsContext g = canvas.getGraphicsContext2D();

        // volume : dessus et cote droit
        g.setFill(color.interpolate(Color.WHITE, 0.35));
        g.fillPolygon(new double[]{14, 36, 310, 288}, new double[]{46, 22, 22, 46}, 4);
        g.setFill(color.darker());
        g.fillPolygon(new double[]{288, 310, 310, 288}, new double[]{46, 22, 196, 222}, 4);
        // face avant
        g.setFill(Color.WHITE);
        g.fillRect(14, 46, 274, 176);
        g.setFill(color);
        g.fillRect(14, 46, 274, 12);
        g.fillRect(14, 172, 274, 50);
        g.setStroke(Color.web("#C9D6DB"));
        g.strokeRect(14, 46, 274, 176);

        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.CENTER);
        g.setFill(Color.web("#12303B"));
        g.setFont(fit(m.getCommercialName(), FontWeight.BOLD, 30, 250));
        g.fillText(nz(m.getCommercialName()), 26, 88);
        g.setFill(Color.web("#4A626B"));
        g.setFont(fit(m.getDci(), FontWeight.NORMAL, 17, 180));
        g.fillText(nz(m.getDci()), 26, 120);
        g.setFill(color.darker());
        g.setFont(fit(m.getDosage(), FontWeight.BOLD, 17, 175));
        g.fillText(nz(m.getDosage()), 26, 146);
        g.setFill(Color.WHITE);
        g.setFont(fit(m.getForm(), FontWeight.NORMAL, 16, 170));
        g.fillText(nz(m.getForm()), 26, 197);
        g.setTextAlign(TextAlignment.RIGHT);
        g.setFont(font(FontWeight.BOLD, 22));
        g.fillText(m.getLocationCode(), 276, 197);

        drawForm(g, nz(m.getForm()).toLowerCase(), color);

        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return canvas.snapshot(params, null);
    }

    /** Petit pictogramme de la forme, dans un carre de 60 x 50 a droite de la face avant. */
    private static void drawForm(GraphicsContext g, String form, Color color) {
        double x = 215;
        double y = 110;
        Color light = color.interpolate(Color.WHITE, 0.55);
        if (form.contains("gelule")) {
            g.setLineCap(StrokeLineCap.ROUND);
            g.setLineWidth(22);
            g.setStroke(light);
            g.strokeLine(x + 16, y + 34, x + 46, y + 16);
            g.setStroke(color);
            g.strokeLine(x + 16, y + 34, x + 28, y + 27);
            g.setLineWidth(1);
        } else if (form.contains("injectable")) {
            g.setFill(light);
            g.fillRoundRect(x + 18, y + 14, 26, 38, 6, 6);
            g.setFill(color);
            g.fillRect(x + 22, y + 2, 18, 12);
            g.fillRect(x + 18, y + 28, 26, 14);
        } else if (form.contains("sirop") || form.contains("solution") || form.contains("suspension")) {
            g.setFill(light);
            g.fillRoundRect(x + 14, y + 16, 34, 38, 10, 10);
            g.setFill(color);
            g.fillRect(x + 23, y + 2, 16, 14);
            g.fillRect(x + 14, y + 28, 34, 14);
        } else if (form.contains("creme") || form.contains("gel") || form.contains("pommade") || form.contains("emulsion")) {
            g.setFill(light);
            g.fillPolygon(new double[]{x + 10, x + 50, x + 40, x + 20}, new double[]{y + 2, y + 2, y + 42, y + 42}, 4);
            g.setFill(color);
            g.fillRect(x + 8, y, 44, 6);
            g.fillRect(x + 22, y + 42, 16, 10);
        } else if (form.contains("inhalateur") || form.contains("spray")) {
            g.setFill(light);
            g.fillRoundRect(x + 24, y, 20, 28, 5, 5);
            g.setFill(color);
            g.fillRoundRect(x + 20, y + 20, 28, 34, 6, 6);
            g.fillRoundRect(x, y + 38, 34, 16, 5, 5);
        } else if (form.contains("sachet")) {
            g.setFill(light);
            g.fillRect(x + 12, y + 2, 38, 50);
            g.setFill(color);
            g.fillRect(x + 12, y + 2, 38, 7);
            g.fillRect(x + 12, y + 45, 38, 7);
        } else {
            g.setFill(light);
            g.fillOval(x + 6, y + 6, 34, 34);
            g.setFill(color);
            g.fillOval(x + 28, y + 20, 32, 32);
            g.setStroke(Color.WHITE);
            g.setLineWidth(2.5);
            g.strokeLine(x + 34, y + 36, x + 54, y + 36);
            g.setLineWidth(1);
        }
    }

    private static Font font(FontWeight weight, double size) {
        return Font.font("Poppins", weight, size);
    }

    /** Reduit la police jusqu'a ce que le texte tienne dans la largeur. */
    private static Font fit(String text, FontWeight weight, double size, double width) {
        Text probe = new Text(nz(text));
        Font f = font(weight, size);
        probe.setFont(f);
        while (size > 8 && probe.getLayoutBounds().getWidth() > width) {
            size -= 1;
            f = font(weight, size);
            probe.setFont(f);
        }
        return f;
    }

    private static String nz(String s) {
        return s != null ? s : "";
    }

    // ------------------------------------------------------------------ composants

    /** Colonne "image + nom + emplacement" des catalogues. */
    static TableColumn<Medication, Medication> productColumn(String title) {
        TableColumn<Medication, Medication> col = new TableColumn<>(title);
        col.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        col.setComparator((a, b) -> a.getCommercialName().compareToIgnoreCase(b.getCommercialName()));
        col.setCellFactory(tc -> new TableCell<>() {
            private final ImageView view = new ImageView();
            private final Label name = new Label();
            private final Label place = new Label();
            private final HBox box = new HBox(8, view, new VBox(1, name, place));
            {
                view.setFitWidth(56);
                view.setFitHeight(42);
                view.setPreserveRatio(true);
                name.getStyleClass().add("product-name");
                place.getStyleClass().add("product-place");
                box.setAlignment(Pos.CENTER_LEFT);
            }

            @Override
            protected void updateItem(Medication m, boolean empty) {
                super.updateItem(m, empty);
                if (empty || m == null) {
                    setGraphic(null);
                    return;
                }
                view.setImage(of(m));
                name.setText(m.getCommercialName() + (m.isRequiresPrescription() ? " [Ord.]" : ""));
                place.setText(m.getLocationCode().isEmpty() ? "Sans emplacement"
                        : m.getLocationCode() + "  " + nz(m.getZoneName()));
                setGraphic(box);
            }
        });
        return col;
    }

    /** Fiche du produit selectionne : grande image, emplacement, stock et prix. */
    static Node card(Medication m, CurrencyService currency) {
        ImageView view = new ImageView(of(m));
        view.setFitWidth(176);
        view.setFitHeight(132);
        view.setPreserveRatio(true);

        Label title = new Label(m.getCommercialName());
        title.getStyleClass().add("product-card-title");
        Label dci = new Label(m.getDci() + (nz(m.getDosage()).isBlank() ? "" : ", " + m.getDosage())
                + (nz(m.getForm()).isBlank() ? "" : ", " + m.getForm().toLowerCase()));
        dci.setWrapText(true);

        Label badge = new Label(m.getLocationCode().isEmpty() ? "?" : m.getLocationCode());
        badge.getStyleClass().add("zone-badge");
        badge.setStyle("-fx-background-color: " + (m.getZoneColor() != null ? m.getZoneColor() : "#607D8B") + ";");
        badge.setMinWidth(HBox.USE_PREF_SIZE);
        HBox place = new HBox(8, badge, new Label(m.getZoneName() != null ? m.getZoneName() : "Emplacement non défini"));
        place.setAlignment(Pos.CENTER_LEFT);

        Label stock = new Label((m.getAvailableStock() > 0 ? "En stock : " + m.getStockLabel() : "Pas de stock")
                + "    Prix : " + currency.formatBase(m.getSellingPriceBase())
                + (m.isRequiresPrescription() ? "    Sur ordonnance" : ""));
        stock.setWrapText(true);

        VBox text = new VBox(6, title, dci, place, stock);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox box = new HBox(14, view, text);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }
}
