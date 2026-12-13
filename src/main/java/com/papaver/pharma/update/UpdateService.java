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
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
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
        c.setRequestProperty("User-Agent", "Papaver-Pharma-Updater");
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

    /** Telecharge le MSI dans le dossier temporaire et verifie son empreinte SHA-256. */
    public Path download(Release release, DoubleConsumer progress) throws Exception {
        Path dir = Path.of(System.getProperty("java.io.tmpdir"), "papaver-update");
        Files.createDirectories(dir);
        Path target = dir.resolve(release.msiName());

        String expected = readText(release.sha256Url()).trim().split("\\s+")[0].toLowerCase();
        HttpURLConnection c = open(release.msiUrl(), 60_000);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("Telechargement refuse (code " + c.getResponseCode() + ")");
            }
            long total = c.getContentLengthLong() > 0 ? c.getContentLengthLong() : release.size();
            try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(target)) {
                byte[] buf = new byte[64 * 1024];
                long read = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    read += n;
                    if (total > 0) {
                        progress.accept((double) read / total);
                    }
                }
            }
        } finally {
            c.disconnect();
        }
        String actual = HexFormat.of().formatHex(sha.digest());
        if (!actual.equalsIgnoreCase(expected)) {
            Files.deleteIfExists(target);
            throw new IOException("Fichier de mise a jour corrompu (empreinte differente). Reessayez plus tard.");
        }
        return target;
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
        Path log = msi.resolveSibling("installation.log");
        Path script = msi.resolveSibling("mise-a-jour.cmd");
        String cmd = "@echo off\r\n"
                + "rem Mise a jour Papaver-Pharma : attend la fermeture, installe, relance.\r\n"
                + "timeout /t 3 /nobreak >nul\r\n"
                + "msiexec /i \"" + msi + "\" /passive /norestart INSTALLDIR=\"" + installDir + "\" /l*v \"" + log + "\"\r\n"
                + "start \"\" \"" + exe + "\"\r\n";
        Files.writeString(script, cmd, StandardCharsets.ISO_8859_1);
        // "start" detache le script : il continue apres la fermeture de l'application.
        // Le premier argument entre guillemets est le titre de la fenetre (ici vide).
        new ProcessBuilder("cmd.exe", "/c", "start", "", "/min", script.toString())
                .directory(msi.getParent().toFile())
                .start();
        LOG.info("Installation de la mise a jour lancee : {}", msi);
    }

    /** Chemin de Papaver-Pharma.exe (application installee), sinon null. */
    static Path currentExecutable() {
        return ProcessHandle.current().info().command()
                .map(Path::of)
                .filter(p -> p.getFileName().toString().equalsIgnoreCase("Papaver-Pharma.exe"))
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
