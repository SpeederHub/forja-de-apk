package br.com.forjaapk.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.List;

/**
 * Assinatura APK Signature Scheme v2 (a exigida pelo Android moderno),
 * implementada em Java puro para rodar no próprio aparelho.
 *
 * Referência: https://source.android.com/docs/security/features/apksigning/v2
 */
public final class ApkSignerV2 {

    private static final int V2_BLOCK_ID = 0x7109871a;
    private static final int PADDING_BLOCK_ID = 0x42726577;
    private static final int SIG_RSA_PKCS1_SHA256 = 0x0103;
    private static final byte[] MAGIC = "APK Sig Block 42".getBytes(StandardCharsets.US_ASCII);
    private static final int CHUNK = 1024 * 1024;

    private ApkSignerV2() {}

    /**
     * Digest de conteúdo v2 sobre as três seções: bytes antes do bloco de
     * assinatura (arquivo até {@code section1Length}), diretório central e
     * EOCD (com o offset do diretório apontando para o bloco de assinatura).
     */
    public static byte[] contentDigest(File apkSoFar, long section1Length,
                                       byte[] centralDirectory, byte[] eocd) throws Exception {
        List<byte[]> chunkDigests = new ArrayList<>();
        try (InputStream in = new FileInputStream(apkSoFar)) {
            long remaining = section1Length;
            byte[] buf = new byte[CHUNK];
            while (remaining > 0) {
                int want = (int) Math.min(CHUNK, remaining);
                int got = 0;
                while (got < want) {
                    int r = in.read(buf, got, want - got);
                    if (r < 0) throw new IOException("Arquivo truncado ao assinar");
                    got += r;
                }
                chunkDigests.add(chunkDigest(buf, 0, want));
                remaining -= want;
            }
        }
        addSectionDigests(chunkDigests, centralDirectory);
        addSectionDigests(chunkDigests, eocd);

        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update((byte) 0x5a);
        md.update(le32(chunkDigests.size()));
        for (byte[] d : chunkDigests) md.update(d);
        return md.digest();
    }

    private static void addSectionDigests(List<byte[]> out, byte[] section) throws Exception {
        if (section.length == 0) return;
        for (int off = 0; off < section.length; off += CHUNK) {
            out.add(chunkDigest(section, off, Math.min(CHUNK, section.length - off)));
        }
    }

    private static byte[] chunkDigest(byte[] data, int off, int len) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update((byte) 0xa5);
        md.update(le32(len));
        md.update(data, off, len);
        return md.digest();
    }

    /** Monta o bloco de assinatura completo, já com padding de alinhamento. */
    public static byte[] buildSigningBlock(byte[] contentDigest, byte[] certDer,
                                           byte[] publicKeyDer, PrivateKey key) throws Exception {
        // signed data: digests | certificados | atributos adicionais
        ByteArrayOutputStream digests = new ByteArrayOutputStream();
        ByteArrayOutputStream digestItem = new ByteArrayOutputStream();
        digestItem.write(le32(SIG_RSA_PKCS1_SHA256));
        digestItem.write(lengthPrefixed(contentDigest));
        digests.write(lengthPrefixed(digestItem.toByteArray()));

        ByteArrayOutputStream certs = new ByteArrayOutputStream();
        certs.write(lengthPrefixed(certDer));

        ByteArrayOutputStream signedData = new ByteArrayOutputStream();
        signedData.write(lengthPrefixed(digests.toByteArray()));
        signedData.write(lengthPrefixed(certs.toByteArray()));
        signedData.write(lengthPrefixed(new byte[0])); // atributos adicionais
        byte[] signedDataBytes = signedData.toByteArray();

        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(key);
        signer.update(signedDataBytes);
        byte[] signature = signer.sign();

        ByteArrayOutputStream signatures = new ByteArrayOutputStream();
        ByteArrayOutputStream sigItem = new ByteArrayOutputStream();
        sigItem.write(le32(SIG_RSA_PKCS1_SHA256));
        sigItem.write(lengthPrefixed(signature));
        signatures.write(lengthPrefixed(sigItem.toByteArray()));

        ByteArrayOutputStream signerBlock = new ByteArrayOutputStream();
        signerBlock.write(lengthPrefixed(signedDataBytes));
        signerBlock.write(lengthPrefixed(signatures.toByteArray()));
        signerBlock.write(lengthPrefixed(publicKeyDer));

        // O bloco v2 é uma sequência de signers com comprimento prefixado, e
        // cada signer também é um bloco com comprimento prefixado (dupla camada,
        // conferido contra a saída do apksigner oficial).
        ByteArrayOutputStream v2Value = new ByteArrayOutputStream();
        v2Value.write(lengthPrefixed(lengthPrefixed(signerBlock.toByteArray())));

        ByteArrayOutputStream pairs = new ByteArrayOutputStream();
        writePair(pairs, V2_BLOCK_ID, v2Value.toByteArray());

        // Padding para o bloco inteiro fechar em múltiplo de 4096.
        int overhead = 8 + 8 + 16; // tamanho inicial + tamanho final + magic
        int total = overhead + pairs.size();
        int padTotal = (4096 - (total % 4096)) % 4096;
        if (padTotal > 0 && padTotal < 12) padTotal += 4096;
        if (padTotal >= 12) {
            writePair(pairs, PADDING_BLOCK_ID, new byte[padTotal - 12]);
            total += padTotal;
        }

        ByteArrayOutputStream block = new ByteArrayOutputStream(total);
        block.write(le64(total - 8));
        block.write(pairs.toByteArray());
        block.write(le64(total - 8));
        block.write(MAGIC);
        return block.toByteArray();
    }

    private static void writePair(ByteArrayOutputStream out, int id, byte[] value) throws IOException {
        out.write(le64(4L + value.length));
        out.write(le32(id));
        out.write(value);
    }

    private static byte[] lengthPrefixed(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + 4);
        out.write(le32(data.length));
        out.write(data);
        return out.toByteArray();
    }

    static byte[] le32(long v) {
        return new byte[]{(byte) v, (byte) (v >> 8), (byte) (v >> 16), (byte) (v >> 24)};
    }

    static byte[] le64(long v) {
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) b[i] = (byte) (v >> (8 * i));
        return b;
    }
}
