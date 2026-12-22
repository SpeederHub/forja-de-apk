package br.com.forjaapk;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Certificado autoassinado X.509 em DER, gerado à mão (sem BouncyCastle).
 * É o que permite à chave de assinatura ser exportável/importável (.p12),
 * em vez de ficar presa no AndroidKeyStore.
 */
final class SelfSignedCert {

    private SelfSignedCert() {}

    static byte[] generate(KeyPair keyPair, String commonName) throws Exception {
        Calendar start = Calendar.getInstance();
        start.add(Calendar.DAY_OF_YEAR, -1);
        Calendar end = Calendar.getInstance();
        end.add(Calendar.YEAR, 30);

        byte[] algorithmId = sequence(concat(
                oid(new int[]{1, 2, 840, 113549, 1, 1, 11}), // sha256WithRSAEncryption
                new byte[]{0x05, 0x00}));
        byte[] name = distinguishedName(commonName);
        byte[] validity = sequence(concat(
                generalizedTime(start), generalizedTime(end)));
        byte[] extensions = explicit(3, sequence(concat(
                extension(new int[]{2, 5, 29, 19}, true, sequence(new byte[0])),
                extension(new int[]{2, 5, 29, 15}, true,
                        bitString(new byte[]{(byte) 0x80})) // digitalSignature
        )));

        ByteArrayOutputStream tbs = new ByteArrayOutputStream();
        tbs.write(explicit(0, integer(BigInteger.valueOf(2)))); // v3
        tbs.write(integer(BigInteger.valueOf(System.currentTimeMillis())));
        tbs.write(algorithmId);
        tbs.write(name);      // emissor
        tbs.write(validity);
        tbs.write(name);      // titular
        tbs.write(keyPair.getPublic().getEncoded()); // SubjectPublicKeyInfo
        tbs.write(extensions);
        byte[] tbsBytes = sequence(tbs.toByteArray());

        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(keyPair.getPrivate());
        signer.update(tbsBytes);
        byte[] signature = signer.sign();

        return sequence(concat(tbsBytes, algorithmId, bitString(signature)));
    }

    private static byte[] distinguishedName(String commonName) throws Exception {
        ByteArrayOutputStream rdns = new ByteArrayOutputStream();
        rdns.write(rdn(new int[]{2, 5, 4, 3}, utf8String(commonName)));   // CN
        rdns.write(rdn(new int[]{2, 5, 4, 10}, utf8String("Forja de APK")));      // O
        rdns.write(rdn(new int[]{2, 5, 4, 6}, printableString("BR")));    // C
        return sequence(rdns.toByteArray());
    }

    private static byte[] rdn(int[] oidParts, byte[] value) throws Exception {
        return set(sequence(concat(oid(oidParts), value)));
    }

    private static byte[] extension(int[] oidParts, boolean critical, byte[] value)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(oid(oidParts));
        if (critical) out.write(new byte[]{0x01, 0x01, (byte) 0xFF});
        out.write(octetString(value));
        return sequence(out.toByteArray());
    }

    // ---------- DER mínimo ----------

    private static byte[] tlv(int tag, byte[] content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        writeLength(out, content.length);
        out.write(content);
        return out.toByteArray();
    }

    private static void writeLength(ByteArrayOutputStream out, int length) {
        if (length < 0x80) {
            out.write(length);
        } else if (length <= 0xFF) {
            out.write(0x81);
            out.write(length);
        } else if (length <= 0xFFFF) {
            out.write(0x82);
            out.write(length >> 8);
            out.write(length);
        } else {
            out.write(0x83);
            out.write(length >> 16);
            out.write(length >> 8);
            out.write(length);
        }
    }

    private static byte[] sequence(byte[] content) throws Exception {
        return tlv(0x30, content);
    }

    private static byte[] set(byte[] content) throws Exception {
        return tlv(0x31, content);
    }

    private static byte[] explicit(int number, byte[] content) throws Exception {
        return tlv(0xA0 + number, content);
    }

    private static byte[] integer(BigInteger value) throws Exception {
        return tlv(0x02, value.toByteArray());
    }

    private static byte[] bitString(byte[] data) throws Exception {
        byte[] content = new byte[data.length + 1];
        content[0] = 0; // bits não usados
        System.arraycopy(data, 0, content, 1, data.length);
        return tlv(0x03, content);
    }

    private static byte[] octetString(byte[] data) throws Exception {
        return tlv(0x04, data);
    }

    private static byte[] utf8String(String value) throws Exception {
        return tlv(0x0C, value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] printableString(String value) throws Exception {
        return tlv(0x13, value.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] generalizedTime(Calendar calendar) throws Exception {
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return tlv(0x18, format.format(calendar.getTime())
                .getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] oid(int[] parts) throws Exception {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        content.write(parts[0] * 40 + parts[1]);
        for (int i = 2; i < parts.length; i++) {
            int value = parts[i];
            if (value == 0) {
                content.write(0);
                continue;
            }
            int[] stack = new int[5];
            int count = 0;
            while (value > 0) {
                stack[count++] = value & 0x7F;
                value >>= 7;
            }
            for (int j = count - 1; j >= 0; j--) {
                content.write(stack[j] | (j > 0 ? 0x80 : 0));
            }
        }
        return tlv(0x06, content.toByteArray());
    }

    private static byte[] concat(byte[]... parts) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part);
        return out.toByteArray();
    }
}
