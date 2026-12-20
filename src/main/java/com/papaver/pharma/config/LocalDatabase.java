package com.papaver.pharma.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Base MySQL livree avec l'application : sur un poste neuf, rien d'autre n'est a installer.
 *
 * <p>Le serveur n'ecoute que sur ce PC, avec un mot de passe tire au hasard. Les donnees sont dans
 * {@code %USERPROFILE%\.papaver-pharma\mysql} : une mise a jour ou une desinstallation n'y touche pas.
 * Les postes relies a un autre serveur MySQL (db.properties) gardent leur configuration.</p>
 */
public final class LocalDatabase {
    private static final Logger LOG = LoggerFactory.getLogger(LocalDatabase.class);
    private static final String HOST = "127.0.0.1";
    private static final int PREFERRED_PORT = 33306;
    private static final int START_TIMEOUT_S = 90;

    private static final Path ROOT = DatabaseConfig.getAppDir().resolve("mysql");
    private static final Path RUN = ROOT.resolve("run");
    private static final Path DATA = ROOT.resolve("data");
    private static final Path ACCESS = ROOT.resolve("acces.properties");
    private static final Path LOG_FILE = ROOT.resolve("mysql.log");

    private LocalDatabase() {
    }

    /** Vrai si cette installation contient le serveur MySQL. */
    public static boolean isBundled() {
        return server() != null;
    }

    /**
     * A appeler au demarrage, avant toute connexion : demarre la base livree si ce poste l'utilise,
     * et la cree sur un poste neuf.
     */
    public static synchronized void prepare() throws IOException, SQLException {
        if (!isBundled()) {
            return;
        }
        if (DatabaseConfig.loadSettings().isLocal()) {
            start();
        } else if (isNewComputer()) {
            use();
        }
    }

    /** Passe ce poste sur la base livree (creee au besoin) et la demarre. */
    public static synchronized void use() throws IOException, SQLException {
        if (!isBundled()) {
            throw new IOException("Cette version ne contient pas MySQL.");
        }
        if (!Files.isDirectory(DATA)) {
            create();
        }
        start();
    }

    /**
     * Poste neuf : jamais configure, jamais connecte a une base et aucun MySQL sur le port habituel.
     * Dans le doute on ne cree rien, pour ne pas presenter une base vide a une officine deja en service.
     */
    private static boolean isNewComputer() {
        return !DatabaseConfig.isConfigured()
                && !Files.exists(DatabaseConfig.getAppDir().resolve("medications_cache.json"))
                && !isListening(DatabaseConfig.loadSettings().getPort());
    }

    private static void create() throws IOException {
        LOG.info("Creation de la base livree dans {}", ROOT);
        Files.createDirectories(ROOT);
        byte[] secret = new byte[24];
        new SecureRandom().nextBytes(secret);
        String password = HexFormat.of().formatHex(secret);

        // Prepare a cote puis renomme : une creation interrompue est simplement recommencee
        Path draft = ROOT.resolve("data-en-cours");
        deleteTree(draft);
        Path init = ROOT.resolve("init.sql");
        Files.writeString(init, "ALTER USER 'root'@'localhost' IDENTIFIED BY '" + password + "';\n");
        try {
            List<String> command = command(draft);
            command.add("--initialize-insecure");
            command.add("--init-file=" + relative(init));
            Process p = launch(command);
            if (!p.waitFor(5, TimeUnit.MINUTES)) {
                p.destroyForcibly();
                throw new IOException("La préparation de la base a pris trop de temps.");
            }
            if (p.exitValue() != 0) {
                throw new IOException("La préparation de la base a échoué. Détails : " + LOG_FILE);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Préparation de la base interrompue", e);
        } finally {
            Files.deleteIfExists(init);
        }
        saveAccess(PREFERRED_PORT, password);
        Files.move(draft, DATA);
    }

    private static void start() throws IOException, SQLException {
        Properties access = loadAccess();
        int port = Integer.parseInt(access.getProperty("port"));
        String password = access.getProperty("password");

        if (!canConnect(port, password)) {
            if (!isFree(port)) {
                port = freePort(); // pris par un autre programme, ou reserve par Windows
                saveAccess(port, password);
            }
            List<String> command = command(DATA);
            command.add("--port=" + port);
            command.add("--bind-address=" + HOST);
            command.add("--pid-file=../mysql.pid");
            command.add("--mysqlx=OFF");
            command.add("--skip-log-bin");
            command.add("--performance-schema=OFF");
            command.add("--secure-file-priv=NULL");
            Process p = launch(command);
            long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(START_TIMEOUT_S);
            while (!canConnect(port, password)) {
                if (!p.isAlive() || System.nanoTime() > limit) {
                    p.destroy();
                    throw new SQLException("La base de données n'a pas démarré. Détails : " + LOG_FILE);
                }
                pause(300);
            }
            LOG.info("Base livree demarree sur le port {}", port);
        }

        DatabaseConfig.DbSettings current = DatabaseConfig.loadSettings();
        if (!current.isLocal() || current.getPort() != port || !password.equals(current.getPassword())) {
            DatabaseConfig.DbSettings settings = new DatabaseConfig.DbSettings();
            settings.setHost(HOST);
            settings.setPort(port);
            settings.setUser("root");
            settings.setPassword(password);
            settings.setLocal(true);
            DatabaseConfig.saveSettings(settings);
        }
    }

    /**
     * Arrete proprement la base livree et attend la fin du serveur (ses fichiers doivent etre
     * liberes avant une mise a jour). Sans effet si une autre fenetre de l'application s'en sert.
     */
    public static synchronized void stop() {
        if (!isBundled() || !DatabaseConfig.loadSettings().isLocal()) {
            return;
        }
        DatabaseConfig.close();
        ProcessHandle server = null;
        try {
            Properties access = loadAccess();
            try (Connection conn = connect(Integer.parseInt(access.getProperty("port")), access.getProperty("password"));
                 Statement st = conn.createStatement()) {
                for (int i = 0; othersConnected(st); i++) {
                    if (i == 10) {
                        LOG.info("Base livree laissee en marche : une autre fenetre l'utilise");
                        return;
                    }
                    pause(200);
                }
                long pid = Long.parseLong(Files.readString(ROOT.resolve("mysql.pid")).trim());
                server = ProcessHandle.of(pid).orElse(null);
                st.execute("SHUTDOWN");
            }
        } catch (Exception e) {
            LOG.info("Arret de la base livree : {}", e.getMessage()); // deja arretee, ou connexion coupee par l'arret
        }
        for (int i = 0; server != null && server.isAlive() && i < 150; i++) {
            pause(200);
        }
    }

    private static boolean othersConnected(Statement st) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM information_schema.processlist "
                + "WHERE user = 'root' AND id <> CONNECTION_ID()")) {
            rs.next();
            return rs.getInt(1) > 0;
        }
    }

    // ------------------------------------------------------------------ outils

    private static Path server() {
        String home = System.getProperty("papaver.mysql.home", "");
        Path exe = home.isBlank() ? null : Path.of(home, "bin", "mysqld.exe");
        return exe != null && Files.isRegularFile(exe) ? exe : null;
    }

    private static List<String> command(Path data) {
        Path exe = server();
        return new ArrayList<>(List.of(exe.toString(), "--no-defaults",
                "--basedir=" + relative(exe.getParent().getParent()),
                "--datadir=" + relative(data),
                "--log-error=" + relative(LOG_FILE),
                "--tmpdir=../tmp",
                "--character-set-server=utf8mb4"));
    }

    /**
     * MySQL ne sait pas ouvrir un chemin complet qui contient un accent (nom d'utilisateur Windows
     * accentue) : on lui donne des chemins relatifs. Il est lance depuis RUN puis se place dans le
     * dossier des donnees ; les deux sont voisins, donc "../x" designe toujours la meme chose.
     */
    private static String relative(Path path) {
        try {
            return RUN.relativize(path.toAbsolutePath()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return path.toString(); // autre lecteur
        }
    }

    private static Process launch(List<String> command) throws IOException {
        Files.createDirectories(RUN);
        Files.createDirectories(ROOT.resolve("tmp"));
        File out = ROOT.resolve("mysql-sortie.log").toFile();
        return new ProcessBuilder(command).directory(RUN.toFile())
                .redirectErrorStream(true).redirectOutput(out).start();
    }

    private static Connection connect(int port, String password) throws SQLException {
        return DriverManager.getConnection("jdbc:mysql://" + HOST + ":" + port
                + "/?allowPublicKeyRetrieval=true&useSSL=false&connectTimeout=2000&socketTimeout=20000", "root", password);
    }

    private static boolean canConnect(int port, String password) {
        if (!isListening(port)) {
            return false;
        }
        try (Connection conn = connect(port, password)) {
            return conn.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    private static boolean isListening(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(HOST, port), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isFree(int port) throws IOException {
        try (ServerSocket s = new ServerSocket(port, 1, InetAddress.getByName(HOST))) {
            return true;
        } catch (BindException e) {
            return false;
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            return s.getLocalPort();
        }
    }

    private static Properties loadAccess() throws IOException {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(ACCESS)) {
            p.load(in);
        }
        return p;
    }

    private static void saveAccess(int port, String password) throws IOException {
        Properties p = new Properties();
        p.setProperty("port", String.valueOf(port));
        p.setProperty("password", password);
        try (OutputStream out = Files.newOutputStream(ACCESS)) {
            p.store(out, "Base Papaver-Pharma de ce PC - ne pas supprimer");
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path f : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(f);
            }
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
