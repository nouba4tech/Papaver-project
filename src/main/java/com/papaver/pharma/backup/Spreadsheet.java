package com.papaver.pharma.backup;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Lit la liste de produits d'un fichier Excel (.xlsx, premiere feuille) ou CSV, quels que soient l'ordre des colonnes. */
final class Spreadsheet {
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final int MAX_COLUMNS = 200;

    /** Modele propose : ces titres sont tous reconnus. */
    static final String TEMPLATE_HEADER = "Nom;DCI;Dosage;Forme;Catégorie;Code-barres;Prix achat;Prix vente;Quantité;Péremption;Lot";

    record Content(List<Map<String, String>> products, Map<String, List<Map<String, String>>> lots,
                   int withoutExpiry, int withoutPrice) {
    }

    private static final Map<String, List<String>> ALIASES = Map.ofEntries(
            Map.entry("commercial_name", List.of("nom", "nomcommercial", "produit", "nomduproduit", "designation", "medicament", "libelle", "article")),
            Map.entry("dci", List.of("dci", "molecule", "principeactif")),
            Map.entry("dosage", List.of("dosage")),
            Map.entry("form", List.of("forme", "formegalenique")),
            Map.entry("category", List.of("categorie", "famille", "rayon")),
            Map.entry("barcode", List.of("codebarres", "codebarre", "codeabarres", "ean", "cip")),
            Map.entry("purchase_price_base", List.of("prixachat", "prixdachat", "pa")),
            Map.entry("selling_price_base", List.of("prixvente", "prixdevente", "pv", "prix", "prixunitaire", "prixpublic")),
            Map.entry("quantity", List.of("quantite", "qte", "stock", "qtestock", "quantiteenstock")),
            Map.entry("expiry_date", List.of("peremption", "dateperemption", "datedeperemption", "expiration", "dateexpiration", "dateexp")),
            Map.entry("batch_number", List.of("lot", "numerolot", "nlot", "numerodelot")));

    private Spreadsheet() {
    }

    static Content products(Path file) throws IOException {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (Files.size(file) > MAX_BYTES) {
            throw new IOException("Fichier trop volumineux.");
        }
        if (name.endsWith(".xlsx")) {
            return content(xlsx(file));
        }
        if (name.endsWith(".csv") || name.endsWith(".txt")) {
            return content(csv(Files.readAllBytes(file)));
        }
        throw new IOException("Format non reconnu : enregistrez le fichier en .xlsx ou .csv depuis Excel.");
    }

    static String header(String title) {
        return Normalizer.normalize(title, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    static Content content(List<List<String>> rows) throws IOException {
        Map<String, Integer> columns = new HashMap<>();
        int first = -1;
        for (int r = 0; r < Math.min(rows.size(), 10) && first < 0; r++) {
            columns.clear();
            for (int c = 0; c < rows.get(r).size(); c++) {
                String h = header(rows.get(r).get(c));
                for (var alias : ALIASES.entrySet()) {
                    if (alias.getValue().contains(h)) {
                        columns.putIfAbsent(alias.getKey(), c);
                    }
                }
            }
            if (columns.containsKey("commercial_name")) {
                first = r + 1;
            }
        }
        if (first < 0) {
            throw new IOException("Aucune colonne « Nom » (ou « Produit », « Désignation ») dans les premières lignes.");
        }
        List<Map<String, String>> products = new ArrayList<>();
        Map<String, List<Map<String, String>>> lots = new HashMap<>();
        int withoutExpiry = 0;
        int withoutPrice = 0;
        for (int r = first; r < rows.size(); r++) {
            Map<String, String> cell = new HashMap<>();
            for (var column : columns.entrySet()) {
                List<String> row = rows.get(r);
                cell.put(column.getKey(), column.getValue() < row.size() ? row.get(column.getValue()).trim() : "");
            }
            if (cell.get("commercial_name").isEmpty()) {
                continue;
            }
            String ref = String.valueOf(r + 1);
            Map<String, String> product = new HashMap<>();
            product.put("ref", ref);
            for (String key : new String[]{"commercial_name", "dci", "dosage", "form", "category", "barcode"}) {
                String v = cell.getOrDefault(key, "");
                int max = key.equals("commercial_name") || key.equals("dci") ? 160 : key.equals("barcode") ? 64 : 80;
                product.put(key, v.length() > max ? v.substring(0, max) : v);
            }
            String cost = amount(cell.getOrDefault("purchase_price_base", ""), ref);
            String price = amount(cell.getOrDefault("selling_price_base", ""), ref);
            product.put("purchase_price_base", cost.isEmpty() ? "0" : cost);
            product.put("selling_price_base", price.isEmpty() ? "0" : price);
            product.put("requires_prescription", "0");
            product.put("min_stock_threshold", "10");
            product.put("units_per_box", "1");
            products.add(product);
            if (price.isEmpty()) {
                withoutPrice++;
            }

            String quantity = amount(cell.getOrDefault("quantity", ""), ref);
            if (quantity.isEmpty() || new BigDecimal(quantity).signum() <= 0) {
                continue;
            }
            LocalDate expiry = date(cell.getOrDefault("expiry_date", ""));
            if (expiry == null) {
                withoutExpiry++;
                continue;
            }
            String batch = cell.getOrDefault("batch_number", "");
            lots.put(ref, List.of(Map.of(
                    "batch_number", batch.isEmpty() ? "IMPORT-" + ref : batch,
                    "expiry_date", expiry.toString(),
                    "quantity", String.valueOf(new BigDecimal(quantity).intValue()),
                    "unit_cost_base", product.get("purchase_price_base"))));
        }
        return new Content(products, lots, withoutExpiry, withoutPrice);
    }

    /** "1 500", "1500,50 FCFA" ; vide si la case est vide. */
    static String amount(String text, String line) throws IOException {
        String v = text.replaceAll("(?i)f\\s*cfa|xaf|xof|fcfa", "").replaceAll("[\\s\\u00A0\\u202F]", "").replace(',', '.');
        if (v.isEmpty()) {
            return "";
        }
        try {
            BigDecimal n = new BigDecimal(v);
            if (n.signum() < 0 || n.compareTo(new BigDecimal("100000000")) > 0) {
                throw new NumberFormatException();
            }
            return n.setScale(2, RoundingMode.HALF_UP).toPlainString();
        } catch (NumberFormatException e) {
            throw new IOException("Ligne " + line + " : « " + text + " » n'est pas un nombre valable.");
        }
    }

    /** 31/12/2027, 2027-12-31, 12/2027 (fin du mois) ou numero de jour Excel ; null si illisible. */
    static LocalDate date(String text) {
        String v = text.trim();
        if (v.matches("\\d{5}(\\.\\d+)?")) {
            return LocalDate.of(1899, 12, 30).plusDays((long) Double.parseDouble(v));
        }
        for (String pattern : new String[]{"d/M/uuuu", "d-M-uuuu", "uuuu-M-d"}) {
            try {
                return LocalDate.parse(v, DateTimeFormatter.ofPattern(pattern));
            } catch (DateTimeParseException ignored) {
            }
        }
        try {
            return YearMonth.parse(v, DateTimeFormatter.ofPattern("M/uuuu")).atEndOfMonth();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    static List<List<String>> csv(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, Charset.forName("windows-1252"));
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        // le separateur se juge sur les premieres lignes : la premiere peut n'etre qu'un titre
        String head = text.lines().limit(10).collect(java.util.stream.Collectors.joining());
        char separator = head.contains(";") ? ';' : head.contains("\t") ? '\t' : ',';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c != '"') {
                    field.append(c);
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else {
                    quoted = false;
                }
            } else if (c == '"' && field.length() == 0) {
                quoted = true;
            } else if (c == separator) {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else if (c != '\r') {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    private static List<List<String>> xlsx(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            List<String> strings = new ArrayList<>();
            ZipEntry shared = zip.getEntry("xl/sharedStrings.xml");
            if (shared != null) {
                NodeList items = xml(zip, shared).getElementsByTagName("si");
                for (int i = 0; i < items.getLength(); i++) {
                    strings.add(text((Element) items.item(i)));
                }
            }
            ZipEntry sheet = zip.getEntry("xl/worksheets/sheet1.xml");
            if (sheet == null) {
                sheet = zip.stream().filter(e -> e.getName().startsWith("xl/worksheets/") && e.getName().endsWith(".xml"))
                        .findFirst().orElseThrow(() -> new IOException("Classeur sans feuille."));
            }
            NodeList xmlRows = xml(zip, sheet).getElementsByTagName("row");
            List<List<String>> rows = new ArrayList<>();
            for (int r = 0; r < xmlRows.getLength(); r++) {
                NodeList cells = ((Element) xmlRows.item(r)).getElementsByTagName("c");
                Map<Integer, String> values = new TreeMap<>();
                int next = 0;
                for (int i = 0; i < cells.getLength(); i++) {
                    Element cell = (Element) cells.item(i);
                    int column = cell.getAttribute("r").isEmpty() ? next : column(cell.getAttribute("r"));
                    next = column + 1;
                    String type = cell.getAttribute("t");
                    String value = type.equals("inlineStr") ? text(cell) : first(cell, "v");
                    if (type.equals("s") && !value.isEmpty()) {
                        value = strings.get(Integer.parseInt(value));
                    }
                    if (column < MAX_COLUMNS) {
                        values.put(column, value);
                    }
                }
                String[] row = new String[values.keySet().stream().mapToInt(c -> c + 1).max().orElse(0)];
                Arrays.fill(row, "");
                values.forEach((c, v) -> row[c] = v);
                rows.add(Arrays.asList(row));
            }
            return rows;
        } catch (RuntimeException e) {
            throw new IOException("Classeur Excel illisible.", e);
        }
    }

    /** "C7" -> 2 */
    private static int column(String reference) {
        int column = 0;
        for (int i = 0; i < reference.length() && Character.isLetter(reference.charAt(i)) && i < 4; i++) {
            column = column * 26 + Character.toUpperCase(reference.charAt(i)) - 'A' + 1;
        }
        return column - 1;
    }

    private static org.w3c.dom.Document xml(ZipFile zip, ZipEntry entry) throws IOException {
        byte[] bytes;
        try (InputStream in = zip.getInputStream(entry)) {
            bytes = in.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) {
            throw new IOException("Fichier trop volumineux.");
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Classeur Excel illisible.", e);
        }
    }

    /** Texte d'une cellule, meme decoupe en plusieurs styles. */
    private static String text(Element element) {
        NodeList parts = element.getElementsByTagName("t");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < parts.getLength(); i++) {
            s.append(parts.item(i).getTextContent());
        }
        return s.toString();
    }

    private static String first(Element cell, String tag) {
        NodeList found = cell.getElementsByTagName(tag);
        return found.getLength() == 0 ? "" : found.item(0).getTextContent();
    }
}
