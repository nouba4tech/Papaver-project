package com.papaver.pharma.update;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateServiceTest {
    @Test
    void comparesVersionsNumerically() {
        assertTrue(UpdateService.compareVersions("1.10.0", "1.9.3") > 0);
        assertTrue(UpdateService.compareVersions("1.1", "1.1.1") < 0);
        assertEquals(0, UpdateService.compareVersions("2.0.0", "2.0"));
        assertTrue(UpdateService.compareVersions("1.2.0", "dev") > 0);
    }

    /** La connexion coupe au milieu : le second essai reprend avec Range au lieu de tout recommencer. */
    @Test
    void resumesInterruptedDownload() throws Exception {
        byte[] data = new byte[700_000];
        new Random(42).nextBytes(data);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        AtomicInteger fullRequests = new AtomicInteger();
        AtomicInteger rangeRequests = new AtomicInteger();

        ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread serving = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
                    String path = in.readLine().split(" ")[1];
                    String range = null;
                    for (String line; (line = in.readLine()) != null && !line.isEmpty(); ) {
                        if (line.toLowerCase().startsWith("range:")) {
                            range = line.substring(6).trim();
                        }
                    }
                    OutputStream out = s.getOutputStream();
                    if (path.endsWith(".sha256")) {
                        byte[] body = (hash + "  app.msi\n").getBytes(StandardCharsets.UTF_8);
                        out.write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length
                                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                        out.write(body);
                    } else if (range == null) {
                        fullRequests.incrementAndGet();
                        // annonce tout le fichier mais n'en envoie que le tiers, puis coupe
                        out.write(("HTTP/1.1 200 OK\r\nContent-Length: " + data.length
                                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                        out.write(data, 0, data.length / 3);
                    } else {
                        rangeRequests.incrementAndGet();
                        int from = Integer.parseInt(range.replaceAll("\\D*(\\d+)-.*", "$1"));
                        out.write(("HTTP/1.1 206 Partial Content\r\nContent-Length: " + (data.length - from)
                                + "\r\nContent-Range: bytes " + from + "-" + (data.length - 1) + "/" + data.length
                                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                        out.write(data, from, data.length - from);
                    }
                    out.flush();
                } catch (IOException ignored) {
                    // serveur ferme
                }
            }
        });
        serving.setDaemon(true);
        serving.start();
        String base = "http://127.0.0.1:" + server.getLocalPort();
        String name = "test-reprise-" + System.nanoTime() + ".msi";
        try {
            UpdateService.Release release = new UpdateService.Release("9.9.9", name,
                    base + "/app.msi", base + "/app.msi.sha256", data.length);
            Path msi = new UpdateService().download(release, p -> { });
            assertArrayEquals(data, Files.readAllBytes(msi));
            assertEquals(1, fullRequests.get());
            assertEquals(1, rangeRequests.get());
            Files.deleteIfExists(msi);
        } finally {
            server.close();
        }
    }
}
