package com.papaver.pharma.update;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.papaver.pharma.config.AppInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.DoubleConsumer;

/**
 * Mises a jour automatiques a partir des versions publiees sur GitHub (Releases).
 *
 * <p>Chaque version publie un installateur MSI et son empreinte SHA-256. L'application
 * telecharge le MSI, verifie l'empreinte, puis lance l'installation silencieuse dans
 * le dossier actuel et redemarre.</p>
 */
public final class UpdateService {
    private static final Logger LOG = LoggerFactory.getLogger(UpdateService.class);

    /** Version publiee disponible au telechargement. */
    public record Release(String version, String msiName, String msiUrl, String sha256Url, long size) {
    }

    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Connexion HTTP classique (HttpURLConnection) : contrairement a java.net.http.HttpClient,
     * elle n'a pas besoin d'une connexion locale interne, parfois bloquee par les antivirus / pare-feu.
     */
    private static HttpURLConnection open(String url, int readTimeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(10_000);
        c.setReadTimeout(readTimeoutMs);
        c.setRequestProperty("User-Agent", "IddoPharm-Updater");
        c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream, */*");
        return c;
    }

    private static String readText(String url) throws IOException {
        HttpURLConnection c = open(url, 20_000);
        try {
            int code = c.getResponseCode();
            if (code != 200) {
                throw new IOException("Reponse " + code + " pour " + url);
            }
            try (InputStream in = c.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    /** Cherche une version plus recente que celle installee (rien en developpement). */
    public Optional<Release> findNewer() {
        if (!AppInfo.isInstalledBuild()) {
            return Optional.empty();
        }
        try {
            String body;
            try {
                body = readText("https://api.github.com/repos/" + AppInfo.updateRepository() + "/releases/latest");
            } catch (IOException e) {
                LOG.info("Verification des mises a jour : {}", e.getMessage());
                return Optional.empty();
            }
            JsonNode root = mapper.readTree(body);
            String latest = root.path("tag_name").asText("").replaceFirst("^[vV]", "");
            if (latest.isEmpty() || compareVersions(latest, AppInfo.version()) <= 0) {
                return Optional.empty();
            }
            String msiName = null;
            String msiUrl = null;
            String shaUrl = null;
            long size = 0;
            for (JsonNode asset : root.path("assets")) {
                String name = asset.path("name").asText("");
                String url = asset.path("browser_download_url").asText("");
                if (name.endsWith(".msi")) {
                    msiName = name;
                    msiUrl = url;
                    size = asset.path("size").asLong(0);
                } else if (name.endsWith(".msi.sha256")) {
                    shaUrl = url;
                }
            }
            if (msiUrl == null || shaUrl == null) {
                LOG.warn("Version {} publiee sans MSI ou sans empreinte : ignoree", latest);
                return Optional.empty();
            }
            return Optional.of(new Release(latest, msiName, msiUrl, shaUrl, size));
        } catch (Exception e) {
            LOG.info("Verification des mises a jour impossible : {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** Nombre d'essais par telechargement ; chaque essai reprend la ou le precedent s'est arrete. */
    private static final int ATTEMPTS = 8;

    /** Evite deux telechargements en meme temps (demarrage + verification periodique). */
    private final AtomicBoolean downloading = new AtomicBoolean(false);

    private static Path updateDir() throws IOException {
        Path dir = Path.of(System.getProperty("java.io.tmpdir"), "papaver-update");
        Files.createDirectories(dir);
        return dir;
    }

    /**
     * Telecharge le MSI dans le dossier temporaire et verifie son empreinte SHA-256.
     *
     * <p>Le fichier est ecrit dans un ".part" : si la connexion coupe ou devient trop lente,
     * le telechargement reprend la ou il s'etait arrete (en-tete Range), a l'essai suivant
     * ou au prochain demarrage. Un MSI deja telecharge et verifie n'est pas retelecharge.</p>
     */
    public Path download(Release release, DoubleConsumer progress) throws Exception {
        if (!downloading.compareAndSet(false, true)) {
            throw new IOException("Un telechargement de la mise a jour est deja en cours.");
        }
        try {
            return doDownload(release, progress);
        } finally {
            downloading.set(false);
        }
    }

    private Path doDownload(Release release, DoubleConsumer progress) throws Exception {
        Path dir = updateDir();
        Path target = dir.resolve(release.msiName());
        Path part = dir.resolve(release.msiName() + ".part");

        String expected = null;
        IOException last = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                if (expected == null) {
                    expected = readText(release.sha256Url()).trim().split("\\s+")[0].toLowerCase();
                }
                if (Files.exists(target)) {
                    if (sha256(target).equalsIgnoreCase(expected)) {
                        progress.accept(1.0);
                        return target;
                    }
                    Files.delete(target);
                }
                fetchInto(release, part, progress);
                if (!sha256(part).equalsIgnoreCase(expected)) {
                    Files.deleteIfExists(part);
                    throw new IOException("Fichier de mise a jour corrompu (empreinte differente).");
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                return target;
            } catch (IOException e) {
                last = e;
                LOG.info("Telechargement de la mise a jour, essai {}/{} : {}", attempt, ATTEMPTS, e.getMessage());
                if (attempt < ATTEMPTS) {
                    Thread.sleep(Math.min(60_000L, 3_000L * attempt));
                }
            }
        }
        throw new IOException("Telechargement interrompu (" + last.getMessage()
                + "). Il reprendra la ou il s'est arrete au prochain demarrage.", last);
    }

    /** Ajoute au fichier partiel ce qui manque, a partir de sa taille actuelle. */
    private static void fetchInto(Release release, Path part, DoubleConsumer progress) throws IOException {
        long have = Files.exists(part) ? Files.size(part) : 0;
        if (release.size() > 0 && have > release.size()) {
            Files.delete(part);
            have = 0;
        }
        if (release.size() > 0 && have == release.size()) {
            return;
        }
        HttpURLConnection c = open(release.msiUrl(), 30_000);
        if (have > 0) {
            c.setRequestProperty("Range", "bytes=" + have + "-");
        }
        try {
            int code = c.getResponseCode();
            boolean append;
            if (code == 206) {
                append = true;
            } else if (code == 200) {
                append = false; // le serveur ignore la reprise : on repart de zero
                have = 0;
            } else if (code == 416) {
                Files.deleteIfExists(part); // fichier partiel incoherent
                throw new IOException("Reprise refusee, nouveau depart");
            } else {
                throw new IOException("Telechargement refuse (code " + code + ")");
            }
            long remaining = c.getContentLengthLong();
            long total = remaining > 0 ? have + remaining : release.size();
            OpenOption[] mode = append
                    ? new OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.APPEND}
                    : new OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE};
            try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(part, mode)) {
                byte[] buf = new byte[64 * 1024];
                long read = have;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    read += n;
                    if (total > 0) {
                        progress.accept(Math.min(1.0, (double) read / total));
                    }
                }
            }
        } finally {
            c.disconnect();
        }
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                sha.update(buf, 0, n);
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Lance l'installation silencieuse dans le dossier actuel puis redemarre l'application.
     * L'appelant doit quitter l'application juste apres.
     */
    public void launchInstallerAndRestart(Path msi) throws IOException {
        Path exe = currentExecutable();
        if (exe == null) {
            throw new IOException("Emplacement de l'application introuvable : mise a jour manuelle necessaire.");
        }
        Path installDir = exe.getParent();
        Path relaunch = installDir.resolve("IddoPharm.exe");
        Path log = msi.resolveSibling("installation.log");
        Path script = msi.resolveSibling("mise-a-jour.cmd");
        String cmd = "@echo off\r\n"
                + "rem Mise a jour IddoPharm : attend la fermeture, installe, relance.\r\n"
                + "timeout /t 3 /nobreak >nul\r\n"
                + "msiexec /i \"" + msi + "\" /passive /norestart INSTALLDIR=\"" + installDir + "\" /l*v \"" + log + "\"\r\n"
                + "start \"\" \"" + relaunch + "\"\r\n";
        Files.writeString(script, cmd, StandardCharsets.ISO_8859_1);
        // "start" detache le script : il continue apres la fermeture de l'application.
        // Le premier argument entre guillemets est le titre de la fenetre (ici vide).
        new ProcessBuilder("cmd.exe", "/c", "start", "", "/min", script.toString())
                .directory(msi.getParent().toFile())
                .start();
        LOG.info("Installation de la mise a jour lancee : {}", msi);
    }

    /** Chemin du programme de l'application installee, sous son nom actuel ou son ancien nom ; sinon null. */
    static Path currentExecutable() {
        return ProcessHandle.current().info().command()
                .map(Path::of)
                .filter(p -> p.getFileName().toString().equalsIgnoreCase("IddoPharm.exe")
                        || p.getFileName().toString().equalsIgnoreCase("Papaver-Pharma.exe"))
                .orElse(null);
    }

    /** Compare deux versions "1.2.10" ; positif si a &gt; b. Les versions non numeriques valent 0. */
    public static int compareVersions(String a, String b) {
        String[] pa = a.split("[.-]");
        String[] pb = b.split("[.-]");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int x = i < pa.length ? parse(pa[i]) : 0;
            int y = i < pb.length ? parse(pb[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.replaceAll("\\D.*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
