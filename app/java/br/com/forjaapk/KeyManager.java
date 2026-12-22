package br.com.forjaapk;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.UUID;

import javax.security.auth.x500.X500Principal;

/**
 * Chaves de assinatura dos APKs gerados, em dois modos:
 *
 * - "exportable" (recomendado): chave RSA em arquivo PKCS12 privado da Forja.
 *   Dá para salvar backup (.p12 com senha), importar em outro celular e
 *   continuar atualizando os apps por cima.
 * - "device": chave no AndroidKeyStore (modo da v1). Não sai do aparelho;
 *   desinstalar a Forja apaga a chave.
 */
final class KeyManager {

    static final String MODE_EXPORTABLE = "exportable";
    static final String MODE_DEVICE = "device";

    private static final String DEVICE_ALIAS = "forja-apk-signing";
    private static final String EXPORTABLE_ALIAS = "forja";

    private KeyManager() {}

    // ---------- modo aparelho (AndroidKeyStore, v1) ----------

    static boolean deviceKeyExists() {
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            return store.containsAlias(DEVICE_ALIAS);
        } catch (Exception e) {
            return false;
        }
    }

    private static void ensureDeviceKey() throws Exception {
        if (deviceKeyExists()) return;
        Calendar start = Calendar.getInstance();
        Calendar end = Calendar.getInstance();
        end.add(Calendar.YEAR, 30);
        KeyPairGenerator generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
        generator.initialize(new KeyGenParameterSpec.Builder(
                DEVICE_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(new X500Principal("CN=Forja de APK, O=Forja de APK, C=BR"))
                .setCertificateSerialNumber(BigInteger.ONE)
                .setCertificateNotBefore(start.getTime())
                .setCertificateNotAfter(end.getTime())
                .build());
        generator.generateKeyPair();
    }

    private static KeyStore deviceStore() throws Exception {
        ensureDeviceKey();
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    // ---------- modo exportável (PKCS12) ----------

    private static File exportableFile(Context context) {
        File dir = new File(context.getFilesDir(), "signing");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "forja-exportavel.p12");
    }

    private static char[] internalPassword(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("forja", Context.MODE_PRIVATE);
        String password = prefs.getString("keyPassword", null);
        if (password == null) {
            password = UUID.randomUUID().toString();
            prefs.edit().putString("keyPassword", password).apply();
        }
        return password.toCharArray();
    }

    private static KeyStore exportableStore(Context context) throws Exception {
        File file = exportableFile(context);
        KeyStore store = KeyStore.getInstance("PKCS12");
        if (file.exists()) {
            try (FileInputStream in = new FileInputStream(file)) {
                store.load(in, internalPassword(context));
            }
            return store;
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        byte[] certDer = SelfSignedCert.generate(keyPair, "Forja de APK");
        Certificate cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(certDer));
        store.load(null, null);
        store.setKeyEntry(EXPORTABLE_ALIAS, keyPair.getPrivate(),
                internalPassword(context), new Certificate[]{cert});
        saveExportable(context, store);
        return store;
    }

    private static void saveExportable(Context context, KeyStore store) throws Exception {
        try (FileOutputStream out = new FileOutputStream(exportableFile(context))) {
            store.store(out, internalPassword(context));
        }
    }

    private static String exportableAlias(KeyStore store) throws Exception {
        if (store.containsAlias(EXPORTABLE_ALIAS)) return EXPORTABLE_ALIAS;
        Enumeration<String> aliases = store.aliases();
        while (aliases.hasMoreElements()) {
            String alias = aliases.nextElement();
            if (store.isKeyEntry(alias)) return alias;
        }
        throw new IllegalStateException("Arquivo de chave sem chave privada");
    }

    // ---------- acesso unificado ----------

    static PrivateKey privateKey(Context context, String mode) throws Exception {
        if (MODE_DEVICE.equals(mode)) {
            return (PrivateKey) deviceStore().getKey(DEVICE_ALIAS, null);
        }
        KeyStore store = exportableStore(context);
        return (PrivateKey) store.getKey(exportableAlias(store), internalPassword(context));
    }

    static Certificate certificate(Context context, String mode) throws Exception {
        if (MODE_DEVICE.equals(mode)) {
            return deviceStore().getCertificate(DEVICE_ALIAS);
        }
        KeyStore store = exportableStore(context);
        return store.getCertificate(exportableAlias(store));
    }

    static PublicKey publicKey(Context context, String mode) throws Exception {
        return certificate(context, mode).getPublicKey();
    }

    static String fingerprint(Context context, String mode) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(certificate(context, mode).getEncoded());
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < digest.length; i++) {
                if (i > 0) out.append(':');
                out.append(String.format("%02X", digest[i]));
            }
            return out.toString();
        } catch (Exception e) {
            return "indisponível";
        }
    }

    // ---------- backup / importação ----------

    /** Cópia .p12 da chave exportável, protegida pela senha escolhida. */
    static byte[] exportP12(Context context, String userPassword) throws Exception {
        KeyStore current = exportableStore(context);
        String alias = exportableAlias(current);
        PrivateKey key = (PrivateKey) current.getKey(alias, internalPassword(context));
        Certificate[] chain = current.getCertificateChain(alias);
        KeyStore copy = KeyStore.getInstance("PKCS12");
        copy.load(null, null);
        copy.setKeyEntry(EXPORTABLE_ALIAS, key, userPassword.toCharArray(), chain);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy.store(out, userPassword.toCharArray());
        return out.toByteArray();
    }

    /** Substitui a chave exportável pela do arquivo .p12 importado. */
    static void importP12(Context context, byte[] data, String userPassword) throws Exception {
        KeyStore imported = KeyStore.getInstance("PKCS12");
        imported.load(new ByteArrayInputStream(data), userPassword.toCharArray());
        String alias = exportableAlias(imported);
        PrivateKey key = (PrivateKey) imported.getKey(alias, userPassword.toCharArray());
        Certificate[] chain = imported.getCertificateChain(alias);
        if (key == null || chain == null || chain.length == 0) {
            throw new IllegalStateException("Arquivo sem chave/certificado válido");
        }
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry(EXPORTABLE_ALIAS, key, internalPassword(context), chain);
        saveExportable(context, store);
    }

    static String certificatePem(Context context, String mode) throws Exception {
        String base64 = Base64.encodeToString(
                certificate(context, mode).getEncoded(), Base64.DEFAULT);
        return "-----BEGIN CERTIFICATE-----\n" + base64 + "-----END CERTIFICATE-----\n";
    }
}
