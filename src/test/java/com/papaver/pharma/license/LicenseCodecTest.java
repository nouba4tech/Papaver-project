package com.papaver.pharma.license;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LicenseCodecTest {

    private static KeyPair keys() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    @Test
    void codeIsValidOnlyForItsMachine() throws Exception {
        KeyPair kp = keys();
        LocalDate expiry = LocalDate.of(2027, 12, 13);
        String code = LicenseCodec.createCode(kp.getPrivate(), "7K2M-Q9XA-4TBC", expiry);

        assertEquals(expiry, LicenseCodec.verify(code, "7K2M-Q9XA-4TBC", kp.getPublic()).orElseThrow());
        assertEquals(expiry, LicenseCodec.verify(code.toLowerCase().replace("-", " "), "7k2mq9xa4tbc", kp.getPublic()).orElseThrow());
        assertTrue(LicenseCodec.verify(code, "7K2M-Q9XA-4TBD", kp.getPublic()).isEmpty());
    }

    @Test
    void codeIsFoundInsideAWhatsappMessage() throws Exception {
        KeyPair kp = keys();
        LocalDate expiry = LocalDate.of(2027, 12, 20);
        String code = LicenseCodec.createCode(kp.getPrivate(), "AAAA-BBBB-CCCC", expiry);
        String message = "Bonjour Pharmacie du Centre,\nVoici votre code d'activation Papaver-Pharma, valable jusqu'au 20/12/2027 :\n\n"
                + code + "\n\nCopiez ce message et cliquez sur Activer.";

        assertEquals(code, LicenseCodec.extractCode(message));
        assertEquals(expiry, LicenseCodec.verify(LicenseCodec.extractCode(message), "AAAA-BBBB-CCCC", kp.getPublic()).orElseThrow());
        assertEquals(expiry, LicenseCodec.expiryOf(code).orElseThrow());
        assertEquals("abc", LicenseCodec.extractCode("abc"));
    }

    @Test
    void tamperedOrForeignCodeIsRejected() throws Exception {
        KeyPair kp = keys();
        String code = LicenseCodec.createCode(kp.getPrivate(), "AAAA-BBBB-CCCC", LocalDate.of(2027, 6, 1));
        char last = code.charAt(code.length() - 3);
        String tampered = code.substring(0, code.length() - 3) + (last == '0' ? '1' : '0') + code.substring(code.length() - 2);

        assertTrue(LicenseCodec.verify(tampered, "AAAA-BBBB-CCCC", kp.getPublic()).isEmpty());
        assertTrue(LicenseCodec.verify(code, "AAAA-BBBB-CCCC", keys().getPublic()).isEmpty());
        assertTrue(LicenseCodec.verify("n'importe quoi", "AAAA-BBBB-CCCC", kp.getPublic()).isEmpty());
    }

    @Test
    void base32RoundTrip() {
        byte[] data = {0, 1, 2, (byte) 250, 127, (byte) 128, 42};
        assertEquals(java.util.Arrays.toString(data),
                java.util.Arrays.toString(java.util.Arrays.copyOf(LicenseCodec.decode(LicenseCodec.encode(data)), data.length)));
    }

    @Test
    void machineIdIsStableAndShort() {
        String a = MachineId.shorten("1234-abcd");
        assertEquals(a, MachineId.shorten("1234-ABCD"));
        assertTrue(a.matches("[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}"), a);
    }
}
