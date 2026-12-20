package com.papaver.pharma.license;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Codes d'activation signes (Ed25519).
 *
 * <p>Un code contient la date de fin de licence et une signature qui couvre
 * l'identifiant du poste : il ne fonctionne que sur ce poste et ne peut pas
 * etre modifie. Seul l'outil admin, qui detient la cle privee, sait en produire.
 * L'application ne contient que la cle publique.</p>
 */
public final class LicenseCodec {

    /** Cle publique de verification (la cle privee correspondante reste chez l'editeur). */
    static final String PUBLIC_KEY_B64 = "MCowBQYDK2VwAyEAJPjtuBA8EPW9lRXPr4XUC+QvS3SshihfqR9blMncI2M=";

    private static final byte FORMAT_VERSION = 1;
    private static final LocalDate EPOCH = LocalDate.of(2026, 1, 1);
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford base32
    private static final int SIGNATURE_LENGTH = 64;
    /** 67 octets en base32 = 108 caracteres, soit 18 groupes de 6. */
    private static final Pattern CODE_IN_TEXT = Pattern.compile("[0-9A-Za-z]{6}(?:\\s*-\\s*[0-9A-Za-z]{6}){17}");

    private LicenseCodec() {
    }

    /** Produit un code d'activation (outil admin uniquement). */
    public static String createCode(PrivateKey privateKey, String machineId, LocalDate expiry) throws Exception {
        int offset = (int) (expiry.toEpochDay() - EPOCH.toEpochDay());
        if (offset < 0 || offset > 0xFFFF) {
            throw new IllegalArgumentException("Date de fin hors limites : " + expiry);
        }
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(privateKey);
        signer.update(message(machineId, offset));
        byte[] sig = signer.sign();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(FORMAT_VERSION);
        out.write((offset >> 8) & 0xFF);
        out.write(offset & 0xFF);
        out.write(sig);
        return group(encode(out.toByteArray()));
    }

    /** Verifie un code pour ce poste ; renvoie la date de fin si le code est authentique. */
    public static Optional<LocalDate> verify(String code, String machineId) {
        try {
            return verify(code, machineId, publicKey());
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    static Optional<LocalDate> verify(String code, String machineId, PublicKey key) {
        try {
            byte[] raw = decode(normalize(code));
            if (raw.length != 3 + SIGNATURE_LENGTH || raw[0] != FORMAT_VERSION) {
                return Optional.empty();
            }
            int offset = ((raw[1] & 0xFF) << 8) | (raw[2] & 0xFF);
            byte[] sig = new byte[SIGNATURE_LENGTH];
            System.arraycopy(raw, 3, sig, 0, SIGNATURE_LENGTH);

            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(message(machineId, offset));
            if (!verifier.verify(sig)) {
                return Optional.empty();
            }
            return Optional.of(EPOCH.plusDays(offset));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** Retrouve le code dans un message colle en entier (WhatsApp, SMS) ; sinon rend le texte tel quel. */
    public static String extractCode(String text) {
        if (text == null) {
            return "";
        }
        Matcher m = CODE_IN_TEXT.matcher(text);
        return m.find() ? m.group() : text;
    }

    /** Date de fin inscrite dans un code, sans verifier sa signature (affichage cote admin). */
    public static Optional<LocalDate> expiryOf(String code) {
        try {
            byte[] raw = decode(normalize(code));
            return Optional.of(EPOCH.plusDays(((raw[1] & 0xFF) << 8) | (raw[2] & 0xFF)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public static PublicKey publicKey() throws Exception {
        return KeyFactory.getInstance("Ed25519")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY_B64)));
    }

    public static PrivateKey privateKeyFromBase64(String b64) throws Exception {
        return KeyFactory.getInstance("Ed25519")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64.trim())));
    }

    /** Majuscules, sans espaces ni tirets ; O->0, I/L->1 (fautes de saisie courantes). */
    public static String normalize(String code) {
        if (code == null) {
            return "";
        }
        return code.toUpperCase()
                .replaceAll("[\\s-]", "")
                .replace('O', '0')
                .replace('I', '1')
                .replace('L', '1');
    }

    private static byte[] message(String machineId, int offset) {
        return ("PAPAVER-LICENCE|" + FORMAT_VERSION + "|" + normalize(machineId) + "|" + offset)
                .getBytes(StandardCharsets.UTF_8);
    }

    static String encode(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                sb.append(ALPHABET.charAt((buffer >> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) {
            sb.append(ALPHABET.charAt((buffer << (5 - bits)) & 31));
        }
        return sb.toString();
    }

    static byte[] decode(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (char c : text.toCharArray()) {
            int v = ALPHABET.indexOf(c);
            if (v < 0) {
                throw new IllegalArgumentException("Caractere invalide : " + c);
            }
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) {
                out.write((buffer >> (bits - 8)) & 0xFF);
                bits -= 8;
            }
        }
        return out.toByteArray();
    }

    private static String group(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i += 6) {
            if (i > 0) {
                sb.append('-');
            }
            sb.append(s, i, Math.min(s.length(), i + 6));
        }
        return sb.toString();
    }
}
