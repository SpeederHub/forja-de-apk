package br.com.forjaapk.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Gera um APK instalável a partir do template WebView embutido:
 * troca pacote/nome/versão/orientação no manifesto binário, troca o ícone,
 * injeta o conteúdo em assets/www, grava a configuração e assina (v2).
 */
public final class ApkGenerator {

    public static final String TEMPLATE_PACKAGE = "br.com.forja.template";
    public static final String LABEL_PLACEHOLDER = "FORJA_LABEL_PLACEHOLDER";
    public static final String VERSION_PLACEHOLDER = "0.0.0-forja";

    public interface Log {
        void line(String message);
    }

    public static final class Request {
        public File templateApk;
        public File wwwDir;                 // pode ser null (app só de URL)
        public String appName;
        public String packageName;
        public String versionName;
        public int versionCode;
        public int orientation;             // valor de android:screenOrientation
        public String configJson;
        public Map<String, byte[]> iconPngs; // "mdpi".."xxxhdpi" -> PNG
        public PrivateKey signingKey;
        public byte[] certificateDer;
        public byte[] publicKeyDer;
        public File outputApk;
        public Log log;
        public java.util.Set<String> permissions; // null = todas do template
        public Map<String, Boolean> boolAttrs;
        public byte[] splashPng;
        /** ARGB do fundo da abertura do sistema (0 = manter o placeholder). */
        public int splashBgArgb;
    }

    /** Valor placeholder da cor forja_splash_bg no template (0xFF0F1E2D). */
    private static final int SPLASH_BG_PLACEHOLDER = 0xFF0F1E2D;

    /**
     * Troca a cor de fundo da abertura do sistema no resources.arsc:
     * o valor placeholder é único no template, então basta substituir os
     * 4 bytes (little-endian) dele pela cor escolhida no projeto.
     */
    private static byte[] patchSplashBg(byte[] arsc, int argb) {
        byte[] from = {(byte) SPLASH_BG_PLACEHOLDER, (byte) (SPLASH_BG_PLACEHOLDER >> 8),
                (byte) (SPLASH_BG_PLACEHOLDER >> 16), (byte) (SPLASH_BG_PLACEHOLDER >> 24)};
        byte[] to = {(byte) argb, (byte) (argb >> 8), (byte) (argb >> 16), (byte) (argb >> 24)};
        byte[] out = arsc.clone();
        for (int i = 0; i + 4 <= out.length; i++) {
            if (out[i] == from[0] && out[i + 1] == from[1]
                    && out[i + 2] == from[2] && out[i + 3] == from[3]) {
                System.arraycopy(to, 0, out, i, 4);
                i += 3;
            }
        }
        return out;
    }

    private ApkGenerator() {}

    public static void generate(Request req) throws Exception {
        List<ZipApkWriter.Entry> entries = new ArrayList<>();
        int wwwFiles = 0;

        try (ZipFile template = new ZipFile(req.templateApk)) {
            Enumeration<? extends ZipEntry> en = template.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                String name = ze.getName();
                if (ze.isDirectory()) continue;
                if (name.startsWith("META-INF/")) continue;
                if (name.startsWith("assets/www/")) continue;
                if (name.equals("assets/forja/config.json")) continue;
                if (name.equals("assets/forja/splash.png")) continue;

                byte[] data = readAll(template.getInputStream(ze));
                if (name.equals("AndroidManifest.xml")) {
                    Map<String, String> replacements = new HashMap<>();
                    replacements.put(TEMPLATE_PACKAGE, req.packageName);
                    replacements.put(LABEL_PLACEHOLDER, req.appName);
                    replacements.put(VERSION_PLACEHOLDER, req.versionName);
                    Map<String, Integer> intAttrs = new HashMap<>();
                    intAttrs.put("manifest.versionCode", req.versionCode);
                    intAttrs.put("activity.screenOrientation", req.orientation);
                    data = AxmlPatcher.patch(data, replacements, intAttrs,
                            req.boolAttrs, req.permissions);
                    entries.add(new ZipApkWriter.BytesEntry(name, data, ZipApkWriter.DEFLATED));
                } else if (isIconEntry(name)) {
                    byte[] icon = iconFor(req.iconPngs, name);
                    entries.add(new ZipApkWriter.BytesEntry(
                            name, icon != null ? icon : data, ZipApkWriter.DEFLATED));
                } else if (name.equals("resources.arsc")) {
                    if (req.splashBgArgb != 0) data = patchSplashBg(data, req.splashBgArgb);
                    entries.add(new ZipApkWriter.BytesEntry(name, data, ZipApkWriter.STORED));
                } else {
                    entries.add(new ZipApkWriter.BytesEntry(name, data, ZipApkWriter.DEFLATED));
                }
            }
        }
        log(req, "Template lido e manifesto ajustado");

        entries.add(new ZipApkWriter.BytesEntry("assets/forja/config.json",
                req.configJson.getBytes(StandardCharsets.UTF_8), ZipApkWriter.DEFLATED));
        if (req.splashPng != null) {
            entries.add(new ZipApkWriter.BytesEntry(
                    "assets/forja/splash.png", req.splashPng, ZipApkWriter.DEFLATED));
        }

        if (req.wwwDir != null && req.wwwDir.isDirectory()) {
            List<File> files = new ArrayList<>();
            collect(req.wwwDir, files);
            for (File f : files) {
                String rel = req.wwwDir.toURI().relativize(f.toURI()).getPath();
                int method = isMedia(rel) ? ZipApkWriter.STORED : ZipApkWriter.DEFLATED;
                entries.add(new ZipApkWriter.FileEntry("assets/www/" + rel, f, method));
                wwwFiles++;
            }
        }
        log(req, wwwFiles > 0
                ? "Conteúdo inserido: " + wwwFiles + " arquivo(s)"
                : "App de URL (sem arquivos locais)");
        if (req.iconPngs != null && !req.iconPngs.isEmpty()) log(req, "Ícone gerado");

        File parent = req.outputApk.getParentFile();
        if (parent != null) parent.mkdirs();
        ZipApkWriter.Result result;
        try (OutputStream out = new FileOutputStream(req.outputApk)) {
            result = new ZipApkWriter(out).writeAll(entries);
        }

        log(req, "Assinando APK (assinatura v2)");
        byte[] digest = ApkSignerV2.contentDigest(
                req.outputApk, result.entriesLength, result.centralDirectory, result.eocd);
        byte[] signingBlock = ApkSignerV2.buildSigningBlock(
                digest, req.certificateDer, req.publicKeyDer, req.signingKey);

        // EOCD final: offset do diretório central depois do bloco de assinatura.
        byte[] eocd = result.eocd.clone();
        AxmlPatcher.put32(eocd, 16, result.entriesLength + signingBlock.length);

        try (OutputStream out = new FileOutputStream(req.outputApk, true)) {
            out.write(signingBlock);
            out.write(result.centralDirectory);
            out.write(eocd);
        }
        log(req, "APK pronto: " + req.outputApk.getName());
    }

    private static boolean isIconEntry(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.contains("ic_launcher") && lower.endsWith(".png");
    }

    private static byte[] iconFor(Map<String, byte[]> icons, String entryName) {
        if (icons == null) return null;
        String lower = entryName.toLowerCase(Locale.US);
        String[] densities = {"xxxhdpi", "xxhdpi", "xhdpi", "hdpi", "mdpi"};
        for (String d : densities) {
            if (lower.contains(d) && icons.containsKey(d)) return icons.get(d);
        }
        return icons.get("xxxhdpi");
    }

    private static boolean isMedia(String path) {
        String lower = path.toLowerCase(Locale.US);
        return lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mp3")
                || lower.endsWith(".wav") || lower.endsWith(".ogg") || lower.endsWith(".m4a")
                || lower.endsWith(".mov");
    }

    private static void collect(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) return;
        java.util.Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (child.isDirectory()) collect(child, out);
            else if (child.isFile()) out.add(child);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream input = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int r;
            while ((r = input.read(buf)) > 0) out.write(buf, 0, r);
            return out.toByteArray();
        }
    }

    private static void log(Request req, String message) {
        if (req.log != null) req.log.line(message);
    }
}
