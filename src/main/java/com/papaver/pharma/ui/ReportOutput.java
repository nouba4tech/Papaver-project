package com.papaver.pharma.ui;

import javafx.print.PageLayout;
import javafx.print.PrinterJob;
import javafx.scene.Node;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sorties de rapports :
 * - export CSV compatible Excel (UTF-8 avec BOM, separateur point-virgule, decimales a virgule),
 * - impression texte paginee (l'imprimante "Microsoft Print to PDF" permet d'obtenir un PDF).
 */
public final class ReportOutput {

    private ReportOutput() {
    }

    /** Montant en base pour CSV Excel francais : 1234,50 */
    public static String num(BigDecimal value) {
        if (value == null) {
            return "";
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    /**
     * Demande un fichier a l'utilisateur puis ecrit le CSV. Retourne le fichier ecrit, ou null si annule.
     */
    public static File exportCsv(Window owner, String defaultFileName, List<String> headers, List<List<String>> rows) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Exporter (Excel / CSV)");
        chooser.setInitialFileName(defaultFileName.endsWith(".csv") ? defaultFileName : defaultFileName + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Fichier CSV (Excel)", "*.csv"));
        File file = chooser.showSaveDialog(owner);
        if (file == null) {
            return null;
        }
        try {
            writeCsv(file, headers, rows);
            UiUtils.showInfo("Export termine", "Fichier enregistre :\n" + file.getAbsolutePath()
                    + "\n\nIl s'ouvre directement dans Excel.");
            return file;
        } catch (IOException e) {
            UiUtils.showError("Echec export", e.getMessage());
            return null;
        }
    }

    public static void writeCsv(File file, List<String> headers, List<List<String>> rows) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            w.write('﻿');
            w.write(line(headers));
            w.write("\r\n");
            for (List<String> row : rows) {
                w.write(line(row));
                w.write("\r\n");
            }
        }
    }

    private static String line(List<String> cells) {
        List<String> out = new ArrayList<>(cells.size());
        for (String c : cells) {
            String v = c == null ? "" : c;
            if (v.contains(";") || v.contains("\"") || v.contains("\n")) {
                v = "\"" + v.replace("\"", "\"\"") + "\"";
            }
            out.add(v);
        }
        return String.join(";", out);
    }

    /**
     * Imprime un texte mono-espace sur autant de pages que necessaire.
     * Choisir "Microsoft Print to PDF" dans la boite d'impression pour produire un PDF.
     */
    public static void printText(Node ownerNode, String jobName, String text) {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            UiUtils.showError("Impression", "Aucune imprimante disponible sur ce poste.");
            return;
        }
        job.getJobSettings().setJobName(jobName);
        Window owner = ownerNode != null && ownerNode.getScene() != null ? ownerNode.getScene().getWindow() : null;
        if (!job.showPrintDialog(owner)) {
            job.cancelJob();
            return;
        }
        PageLayout layout = job.getJobSettings().getPageLayout();
        double printableHeight = layout.getPrintableHeight();
        double printableWidth = layout.getPrintableWidth();

        Font font = Font.font("Monospaced", 9);
        Text probe = new Text("X");
        probe.setFont(font);
        double lineHeight = probe.getLayoutBounds().getHeight();
        double charWidth = probe.getLayoutBounds().getWidth();
        int linesPerPage = Math.max(10, (int) Math.floor(printableHeight / lineHeight) - 1);
        int maxChars = Math.max(40, (int) Math.floor(printableWidth / charWidth));

        List<String> lines = new ArrayList<>();
        for (String raw : Arrays.asList(text.split("\r?\n", -1))) {
            String l = raw;
            while (l.length() > maxChars) {
                lines.add(l.substring(0, maxChars));
                l = l.substring(maxChars);
            }
            lines.add(l);
        }

        boolean ok = true;
        for (int start = 0; start < lines.size() && ok; start += linesPerPage) {
            List<String> pageLines = lines.subList(start, Math.min(lines.size(), start + linesPerPage));
            Text page = new Text(String.join("\n", pageLines));
            page.setFont(font);
            ok = job.printPage(page);
        }
        if (ok) {
            job.endJob();
        } else {
            UiUtils.showError("Impression", "L'impression a echoue.");
        }
    }

    /** Aligne un texte a gauche sur une largeur fixe (tronque si besoin). */
    public static String padRight(String s, int width) {
        String v = s == null ? "" : s;
        if (v.length() > width) {
            return v.substring(0, width);
        }
        return v + " ".repeat(width - v.length());
    }

    public static String padLeft(String s, int width) {
        String v = s == null ? "" : s;
        if (v.length() > width) {
            return v.substring(0, width);
        }
        return " ".repeat(width - v.length()) + v;
    }
}
