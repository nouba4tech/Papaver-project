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
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Image d'un produit : la photo enregistree en base, sinon la photo livree avec
 * l'application, sinon un carre blanc qui invite a l'ajouter.
 */
final class ProductImages {
    private static final double W = 320;
    private static final double H = 240;

    private static final MedicationAndBatchDao DAO = new MedicationAndBatchDao();
    private static final Map<Long, Entry> CACHE = new HashMap<>();

    private record Entry(String key, Image image) {
    }

    private ProductImages() {
    }

    // ------------------------------------------------------------------ images

    static Image of(Medication m) {
        String key = m.getPhotoVersion() + "|" + m.getCommercialName();
        Entry cached = CACHE.get(m.getId());
        if (cached != null && cached.key.equals(key)) {
            return cached.image;
        }
        Image image = null;
        if (m.getPhotoVersion() > 0) {
            try {
                byte[] stored = DAO.findPhoto(m.getId()).orElse(null);
                if (stored != null) {
                    // photo vide : supprimee expres, on ne reprend pas la photo livree
                    image = stored.length == 0 ? noPhoto() : new Image(new ByteArrayInputStream(stored));
                }
            } catch (Exception e) {
                return noPhoto(); // hors-ligne : on reessaiera la photo plus tard
            }
        }
        if (image == null || image.isError()) {
            image = bundled(m);
        }
        if (image == null || image.isError()) {
            image = noPhoto();
        }
        CACHE.put(m.getId(), new Entry(key, image));
        return image;
    }

    /**
     * Photo reelle livree avec l'application (images sous licence libre, voir
     * /catalogue/images/CREDITS.txt), retrouvee par le nom commercial du produit.
     */
    static Image bundled(Medication m) {
        String name = m.getCommercialName();
        if (name == null || name.isBlank()) {
            return null;
        }
        var url = ProductImages.class.getResource("/catalogue/images/" + slug(name) + ".jpg");
        return url == null ? null : new Image(url.toExternalForm());
    }

    /** "Doliprane 1000 mg" -> "doliprane-1000-mg" (accents retires). */
    static String slug(String name) {
        String s = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase();
        return s.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    static void forget(long medicationId) {
        CACHE.remove(medicationId);
    }

    // ------------------------------------------------------------------ produit sans photo

    private static Image placeholder;

    /** Carre blanc et sobre : on ne dessine pas de fausse boite, on invite a ajouter la vraie photo. */
    static Image noPhoto() {
        if (placeholder == null) {
            Canvas canvas = new Canvas(W, H);
            GraphicsContext g = canvas.getGraphicsContext2D();
            g.setFill(Color.WHITE);
            g.fillRect(0, 0, W, H);
            g.setStroke(Color.web("#E2EAE7"));
            g.setLineWidth(3);
            g.strokeRect(1.5, 1.5, W - 3, H - 3);
            // appareil photo
            g.setStroke(Color.web("#AFC0BA"));
            g.setLineWidth(8);
            g.strokeRoundRect(100, 75, 120, 82, 18, 18);
            g.strokeOval(137, 93, 46, 46);
            g.strokeLine(132, 62, 188, 62);
            g.setFill(Color.web("#5C6F80"));
            g.setTextAlign(TextAlignment.CENTER);
            g.setTextBaseline(VPos.CENTER);
            g.setFont(Font.font("Poppins", FontWeight.BOLD, 24));
            g.fillText("Photo à ajouter", W / 2, 195);
            placeholder = canvas.snapshot(null, null);
        }
        return placeholder;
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
