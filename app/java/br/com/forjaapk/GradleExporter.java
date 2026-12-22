package br.com.forjaapk;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exporta um projeto Gradle completo (código Kotlin/Java do runtime, seus
 * arquivos web e configurações) para gerar AAB no Android Studio e publicar
 * na Google Play. O AAB em si precisa do Gradle — por isso o projeto, e não
 * um AAB fingido.
 */
final class GradleExporter {

    private GradleExporter() {}

    static void export(Context context, Project project, File wwwDir,
                       String configJson, Map<String, byte[]> iconPngs,
                       OutputStream target) throws Exception {
        String root = Project.slug(project.name) + "-gradle";
        try (ZipOutputStream zip = new ZipOutputStream(target)) {
            put(zip, root + "/settings.gradle",
                    "pluginManagement {\n"
                            + "    repositories { google(); mavenCentral(); gradlePluginPortal() }\n"
                            + "}\n"
                            + "dependencyResolutionManagement {\n"
                            + "    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)\n"
                            + "    repositories { google(); mavenCentral() }\n"
                            + "}\n"
                            + "rootProject.name = \"" + escape(project.name) + "\"\n"
                            + "include ':app'\n");
            put(zip, root + "/build.gradle",
                    "plugins {\n"
                            + "    id 'com.android.application' version '8.7.3' apply false\n"
                            + "}\n");
            put(zip, root + "/gradle.properties",
                    "org.gradle.jvmargs=-Xmx2g\nandroid.useAndroidX=false\n");
            put(zip, root + "/app/build.gradle",
                    "plugins { id 'com.android.application' }\n\n"
                            + "android {\n"
                            + "    namespace '" + project.packageName + "'\n"
                            + "    compileSdk 35\n"
                            + "    defaultConfig {\n"
                            + "        applicationId '" + project.packageName + "'\n"
                            + "        minSdk 26\n"
                            + "        targetSdk 35\n"
                            + "        versionCode " + project.versionCode + "\n"
                            + "        versionName '" + project.versionName + "'\n"
                            + "    }\n"
                            + "    buildTypes {\n"
                            + "        release { minifyEnabled false }\n"
                            + "    }\n"
                            + "    compileOptions {\n"
                            + "        sourceCompatibility JavaVersion.VERSION_17\n"
                            + "        targetCompatibility JavaVersion.VERSION_17\n"
                            + "    }\n"
                            + "}\n");
            put(zip, root + "/app/src/main/AndroidManifest.xml", manifest(project));
            put(zip, root + "/app/src/main/java/br/com/forja/runtime/MainActivity.java",
                    readAsset(context, "runtime-main.txt"));
            put(zip, root + "/app/src/main/java/br/com/forja/runtime/ReminderReceiver.java",
                    readAsset(context, "runtime-receiver.txt"));
            put(zip, root + "/app/src/main/assets/forja/config.json", configJson);
            if (wwwDir != null) {
                addDirectory(zip, wwwDir, root + "/app/src/main/assets/www");
            }
            String splashBg = project.splash ? project.splashColor : project.backgroundColor;
            put(zip, root + "/app/src/main/res/values/colors.xml",
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
                            + "    <color name=\"forja_splash_bg\">" + splashBg + "</color>\n"
                            + "</resources>\n");
            put(zip, root + "/app/src/main/res/values/styles.xml",
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
                            + "    <style name=\"Theme.Forja\" parent=\"@android:style/Theme.Material.NoActionBar\">\n"
                            + "        <item name=\"android:windowBackground\">@color/forja_splash_bg</item>\n"
                            + "    </style>\n</resources>\n");
            put(zip, root + "/app/src/main/res/values-v31/styles.xml",
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n"
                            + "    <style name=\"Theme.Forja\" parent=\"@android:style/Theme.Material.NoActionBar\">\n"
                            + "        <item name=\"android:windowBackground\">@color/forja_splash_bg</item>\n"
                            + "        <item name=\"android:windowSplashScreenBackground\">@color/forja_splash_bg</item>\n"
                            + "        <item name=\"android:windowSplashScreenAnimatedIcon\">@drawable/forja_splash_icon</item>\n"
                            + "        <item name=\"android:windowSplashScreenIconBackgroundColor\">@android:color/transparent</item>\n"
                            + "    </style>\n</resources>\n");
            put(zip, root + "/app/src/main/res/drawable/forja_splash_icon.xml",
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                            + "<shape xmlns:android=\"http://schemas.android.com/apk/res/android\" android:shape=\"rectangle\">\n"
                            + "    <size android:width=\"108dp\" android:height=\"108dp\" />\n"
                            + "    <solid android:color=\"@android:color/transparent\" />\n</shape>\n");
            for (Map.Entry<String, byte[]> icon : iconPngs.entrySet()) {
                putBytes(zip, root + "/app/src/main/res/mipmap-" + icon.getKey()
                        + "/ic_launcher.png", icon.getValue());
            }
            put(zip, root + "/LEIA-ME.txt",
                    "Projeto Gradle gerado pela Forja de APK\n"
                            + "======================================\n\n"
                            + "1. Abra esta pasta no Android Studio.\n"
                            + "2. Para APK: Build > Build App Bundle(s) / APK(s) > Build APK(s).\n"
                            + "3. Para Google Play (AAB): Build > Generate Signed App Bundle,\n"
                            + "   usando a sua chave de assinatura (.p12 exportada da Forja\n"
                            + "   pode ser convertida, ou crie uma keystore nova no Studio).\n"
                            + "4. Seus arquivos web ficam em app/src/main/assets/www e as\n"
                            + "   configurações em app/src/main/assets/forja/config.json.\n");
        }
    }

    private static String manifest(Project project) {
        StringBuilder out = new StringBuilder();
        out.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        out.append("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n\n");
        for (String permission : Permissions.manifestNames(project)) {
            out.append("    <uses-permission android:name=\"")
                    .append(permission).append("\" />\n");
        }
        out.append("\n    <uses-feature android:name=\"android.hardware.camera\""
                + " android:required=\"false\" />\n");
        out.append("    <uses-feature android:name=\"android.hardware.nfc\""
                + " android:required=\"false\" />\n\n");
        out.append("    <application\n")
                .append("        android:label=\"").append(escape(project.name)).append("\"\n")
                .append("        android:icon=\"@mipmap/ic_launcher\"\n")
                .append("        android:theme=\"@style/Theme.Forja\"\n")
                .append("        android:hardwareAccelerated=\"")
                .append(project.hardwareAccel).append("\"\n")
                .append("        android:usesCleartextTraffic=\"")
                .append(project.cleartext).append("\"\n")
                .append("        android:allowBackup=\"")
                .append(project.allowBackup).append("\">\n");
        out.append("        <activity\n")
                .append("            android:name=\"br.com.forja.runtime.MainActivity\"\n")
                .append("            android:exported=\"true\"\n")
                .append("            android:screenOrientation=\"")
                .append(orientationName(project.orientation)).append("\"\n")
                .append("            android:configChanges=\"orientation|screenSize|"
                        + "keyboardHidden|smallestScreenSize|screenLayout|uiMode\"\n")
                .append("            android:windowSoftInputMode=\"adjustResize\">\n")
                .append("            <intent-filter>\n")
                .append("                <action android:name=\"android.intent.action.MAIN\" />\n")
                .append("                <category android:name=\"android.intent.category.LAUNCHER\" />\n")
                .append("            </intent-filter>\n")
                .append("        </activity>\n");
        out.append("        <receiver\n")
                .append("            android:name=\"br.com.forja.runtime.ReminderReceiver\"\n")
                .append("            android:exported=\"true\">\n")
                .append("            <intent-filter>\n")
                .append("                <action android:name=\"android.intent.action.BOOT_COMPLETED\" />\n")
                .append("                <action android:name=\"br.com.forja.REMINDER\" />\n")
                .append("            </intent-filter>\n")
                .append("        </receiver>\n");
        out.append("    </application>\n</manifest>\n");
        return out.toString();
    }

    private static String orientationName(int orientation) {
        switch (orientation) {
            case 0: return "landscape";
            case 1: return "portrait";
            case 2: return "user";
            default: return "unspecified";
        }
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("&", "&amp;")
                .replace("<", "&lt;").replace("\"", "&quot;");
    }

    private static String readAsset(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            return out.toString("UTF-8");
        }
    }

    private static void addDirectory(ZipOutputStream zip, File dir, String prefix)
            throws IOException {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            String path = prefix + "/" + child.getName();
            if (child.isDirectory()) {
                addDirectory(zip, child, path);
            } else {
                zip.putNextEntry(new ZipEntry(path));
                try (FileInputStream in = new FileInputStream(child)) {
                    byte[] buf = new byte[64 * 1024];
                    int r;
                    while ((r = in.read(buf)) > 0) zip.write(buf, 0, r);
                }
                zip.closeEntry();
            }
        }
    }

    private static void put(ZipOutputStream zip, String path, String content)
            throws IOException {
        putBytes(zip, path, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void putBytes(ZipOutputStream zip, String path, byte[] content)
            throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content);
        zip.closeEntry();
    }
}
