import br.com.forjaapk.core.ApkGenerator;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.HashMap;
import java.util.Map;

/**
 * Prova de mesa do núcleo: gera um APK de verdade a partir do template,
 * com a mesma código que roda no aparelho (chave vinda de um PKCS12 de teste).
 * Uso: java DesktopTest <template.apk> <wwwDir> <saida.apk> <keystore.p12>
 */
public class DesktopTest {
    public static void main(String[] args) throws Exception {
        File template = new File(args[0]);
        File www = new File(args[1]);
        File out = new File(args[2]);
        char[] pass = "forja-teste".toCharArray();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (FileInputStream in = new FileInputStream(args[3])) {
            ks.load(in, pass);
        }
        PrivateKey key = (PrivateKey) ks.getKey("teste", pass);
        Certificate cert = ks.getCertificate("teste");

        Map<String, byte[]> icons = new HashMap<>();
        Path iconDir = Path.of(args[4]);
        for (String d : new String[]{"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"}) {
            icons.put(d, Files.readAllBytes(iconDir.resolve("mipmap-" + d + "/ic_launcher.png")));
        }

        ApkGenerator.Request req = new ApkGenerator.Request();
        req.templateApk = template;
        req.wwwDir = www;
        req.appName = "Lista de Teste";
        req.packageName = "br.com.forja.listadeteste";
        req.versionName = "2.3.4";
        req.versionCode = 42;
        req.orientation = 0; // landscape
        req.configJson = "{\"appName\":\"Lista de Teste\",\"entry\":\"index.html\","
                + "\"splash\":true,\"splashColor\":\"#00B8A9\",\"splashText\":\"Lista de Teste\"}";
        req.iconPngs = icons;
        // só internet + vibração devem sobrar no manifesto (etapa 7)
        req.permissions = new java.util.LinkedHashSet<>(java.util.Arrays.asList(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.VIBRATE"));
        java.util.Map<String, Boolean> boolAttrs = new HashMap<>();
        boolAttrs.put("application.usesCleartextTraffic", true);
        boolAttrs.put("application.allowBackup", false);
        boolAttrs.put("application.hardwareAccelerated", true);
        req.boolAttrs = boolAttrs;
        req.splashBgArgb = 0xFFFFFFFF; // abertura desligada: fundo branco
        req.signingKey = key;
        req.certificateDer = cert.getEncoded();
        req.publicKeyDer = cert.getPublicKey().getEncoded();
        req.outputApk = out;
        req.log = System.out::println;

        long start = System.currentTimeMillis();
        ApkGenerator.generate(req);
        System.out.println("Gerado em " + (System.currentTimeMillis() - start) + " ms, "
                + out.length() + " bytes");
    }
}
