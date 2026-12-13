package com.papaver.pharma.license;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

/**
 * Identifiant stable de ce poste, a communiquer au support pour obtenir un code.
 * Derive de l'identifiant d'installation de Windows (MachineGuid), sous forme courte : XXXX-XXXX-XXXX.
 */
public final class MachineId {

    private static String cached;

    private MachineId() {
    }

    public static synchronized String get() {
        if (cached == null) {
            String source = readWindowsMachineGuid();
            if (source == null || source.isBlank()) {
                source = System.getenv().getOrDefault("COMPUTERNAME", "poste") + "|" + System.getProperty("user.name");
            }
            cached = shorten(source);
        }
        return cached;
    }

    static String shorten(String source) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(("papaver-poste|" + source.trim().toLowerCase()).getBytes(StandardCharsets.UTF_8));
            byte[] first = new byte[8];
            System.arraycopy(hash, 0, first, 0, first.length);
            String s = LicenseCodec.encode(first).substring(0, 12);
            return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String readWindowsMachineGuid() {
        try {
            Process p = new ProcessBuilder("reg", "query",
                    "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid")
                    .redirectErrorStream(true).start();
            String guid = null;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.contains("MachineGuid")) {
                        String[] parts = line.trim().split("\\s+");
                        guid = parts[parts.length - 1];
                    }
                }
            }
            p.waitFor(5, TimeUnit.SECONDS);
            return guid;
        } catch (Exception e) {
            return null;
        }
    }
}
