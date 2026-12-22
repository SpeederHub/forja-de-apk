package br.com.forjaapk;

import org.json.JSONObject;

import java.text.Normalizer;
import java.util.Locale;

/** Um projeto de app dentro da Forja de APK. */
final class Project {

    static final String SOURCE_URL = "url";
    static final String SOURCE_ZIP = "zip";
    static final String SOURCE_HTML = "html";
    static final String SOURCE_FOLDER = "folder";
    static final String SOURCE_CODE = "code";
    static final String SOURCE_TEMPLATE = "template";

    String id;
    String name = "Meu App";
    String packageName = "br.com.forja.meuapp";
    boolean packageEdited;
    String versionName = "1.0.0";
    int versionCode = 1;
    String author = "";
    String sourceType = SOURCE_CODE;
    String url = "";
    String entry = "index.html";
    String sourceLabel = "";       // nome do ZIP/pasta/modelo importado
    int orientation = 1;           // 1 retrato, 0 paisagem, -1 automática
    boolean fullscreen;
    boolean splash = true;
    String splashText = "";
    String splashColor = "#5B3DF5";
    boolean zoom = true;
    boolean desktop;
    boolean keepAwake;
    boolean externalLinks = true;
    String iconColor = "#5B3DF5";
    String iconShape = "rounded";  // rounded, circle, square
    boolean hasIconImage;

    // tela (etapa 3)
    String themeColor = "#5B3DF5";
    String statusBarColor = "";
    String navBarColor = "";
    String backgroundColor = "#FFFFFF";
    boolean darkBackground;
    String darkBgColor = "#17122B";
    String darkMode = "off";       // off, on, auto
    boolean progressBar = true;
    int statusOpacity = 100;
    String statusIcons = "auto";   // auto, light, dark
    int navOpacity = 100;
    String navIcons = "auto";
    boolean cutout = true;
    boolean hideStatusBar;
    // abertura (etapa 4)
    int splashMs = 1200;
    boolean splashShowName = true;
    boolean hasSplashImage;
    // menus (etapa 5)
    String menuType = "none";      // none, bottom, drawer
    String menuItems = "Início | #home\nRecarregar | #reload\nVoltar | #back";
    // webview (etapa 6)
    boolean pullRefresh = true;
    boolean hideScrollbar;
    String externalMode = "browser"; // browser, inside
    boolean backTwice = true;
    boolean edgeSwipe;
    boolean offlinePage = true;
    String cacheMode = "normal";   // normal, no, cacheElse
    int textZoom = 100;
    // permissões (etapa 7)
    String permissions = "internet,vibration";
    boolean askFirstOpen;
    // anúncios próprios (etapa 8)
    boolean adEnabled;
    String adText = "Anúncio";
    String adUrl = "";
    String adPosition = "bottom";
    // compras externas (etapa 9)
    boolean purchaseEnabled;
    String purchaseLabel = "Comprar";
    String purchaseUrl = "";
    // notificações (etapa 10)
    boolean notifyEnabled;
    boolean reminderEnabled;
    String reminderTime = "09:00";
    String reminderTitle = "";
    String reminderBody = "";
    // avançado (etapa 11)
    String userAgent = "";
    String customCss = "";
    String customJs = "";
    String blockedDomains = "";
    boolean cleartext = true;
    boolean allowBackup = true;
    boolean hardwareAccel = true;
    boolean injectBridge = true;
    // saída (etapa 12)
    boolean autoVersionCode = true;
    String keyMode = "exportable"; // exportable, device
    boolean keyModeSet;
    long createdAt;
    long lastBuiltAt;
    String lastApkName = "";
    int builtCount;

    JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("id", id);
            json.put("name", name);
            json.put("packageName", packageName);
            json.put("packageEdited", packageEdited);
            json.put("versionName", versionName);
            json.put("versionCode", versionCode);
            json.put("author", author);
            json.put("sourceType", sourceType);
            json.put("url", url);
            json.put("entry", entry);
            json.put("sourceLabel", sourceLabel);
            json.put("orientation", orientation);
            json.put("fullscreen", fullscreen);
            json.put("splash", splash);
            json.put("splashText", splashText);
            json.put("splashColor", splashColor);
            json.put("zoom", zoom);
            json.put("desktop", desktop);
            json.put("keepAwake", keepAwake);
            json.put("externalLinks", externalLinks);
            json.put("iconColor", iconColor);
            json.put("iconShape", iconShape);
            json.put("hasIconImage", hasIconImage);
            json.put("themeColor", themeColor);
            json.put("statusBarColor", statusBarColor);
            json.put("navBarColor", navBarColor);
            json.put("backgroundColor", backgroundColor);
            json.put("darkBackground", darkBackground);
            json.put("darkBgColor", darkBgColor);
            json.put("darkMode", darkMode);
            json.put("progressBar", progressBar);
            json.put("statusOpacity", statusOpacity);
            json.put("statusIcons", statusIcons);
            json.put("navOpacity", navOpacity);
            json.put("navIcons", navIcons);
            json.put("cutout", cutout);
            json.put("hideStatusBar", hideStatusBar);
            json.put("splashMs", splashMs);
            json.put("splashShowName", splashShowName);
            json.put("hasSplashImage", hasSplashImage);
            json.put("menuType", menuType);
            json.put("menuItems", menuItems);
            json.put("pullRefresh", pullRefresh);
            json.put("hideScrollbar", hideScrollbar);
            json.put("externalMode", externalMode);
            json.put("backTwice", backTwice);
            json.put("edgeSwipe", edgeSwipe);
            json.put("offlinePage", offlinePage);
            json.put("cacheMode", cacheMode);
            json.put("textZoom", textZoom);
            json.put("permissions", permissions);
            json.put("askFirstOpen", askFirstOpen);
            json.put("adEnabled", adEnabled);
            json.put("adText", adText);
            json.put("adUrl", adUrl);
            json.put("adPosition", adPosition);
            json.put("purchaseEnabled", purchaseEnabled);
            json.put("purchaseLabel", purchaseLabel);
            json.put("purchaseUrl", purchaseUrl);
            json.put("notifyEnabled", notifyEnabled);
            json.put("reminderEnabled", reminderEnabled);
            json.put("reminderTime", reminderTime);
            json.put("reminderTitle", reminderTitle);
            json.put("reminderBody", reminderBody);
            json.put("userAgent", userAgent);
            json.put("customCss", customCss);
            json.put("customJs", customJs);
            json.put("blockedDomains", blockedDomains);
            json.put("cleartext", cleartext);
            json.put("allowBackup", allowBackup);
            json.put("hardwareAccel", hardwareAccel);
            json.put("injectBridge", injectBridge);
            json.put("autoVersionCode", autoVersionCode);
            json.put("keyMode", keyMode);
            json.put("keyModeSet", keyModeSet);
            json.put("createdAt", createdAt);
            json.put("lastBuiltAt", lastBuiltAt);
            json.put("lastApkName", lastApkName);
            json.put("builtCount", builtCount);
        } catch (Exception ignored) {
        }
        return json;
    }

    static Project fromJson(JSONObject json) {
        Project p = new Project();
        p.id = json.optString("id", String.valueOf(System.currentTimeMillis()));
        p.name = json.optString("name", "Meu App");
        p.packageName = json.optString("packageName", "br.com.forja.meuapp");
        p.packageEdited = json.optBoolean("packageEdited", false);
        p.versionName = json.optString("versionName", "1.0.0");
        p.versionCode = json.optInt("versionCode", 1);
        p.author = json.optString("author", "");
        p.sourceType = json.optString("sourceType", SOURCE_CODE);
        p.url = json.optString("url", "");
        p.entry = json.optString("entry", "index.html");
        p.sourceLabel = json.optString("sourceLabel", "");
        p.orientation = json.optInt("orientation", 1);
        p.fullscreen = json.optBoolean("fullscreen", false);
        p.splash = json.optBoolean("splash", true);
        p.splashText = json.optString("splashText", "");
        p.splashColor = json.optString("splashColor", "#5B3DF5");
        p.zoom = json.optBoolean("zoom", true);
        p.desktop = json.optBoolean("desktop", false);
        p.keepAwake = json.optBoolean("keepAwake", false);
        p.externalLinks = json.optBoolean("externalLinks", true);
        p.iconColor = json.optString("iconColor", "#5B3DF5");
        p.iconShape = json.optString("iconShape", "rounded");
        p.hasIconImage = json.optBoolean("hasIconImage", false);
        p.themeColor = json.optString("themeColor", "#5B3DF5");
        p.statusBarColor = json.optString("statusBarColor", "");
        p.navBarColor = json.optString("navBarColor", "");
        p.backgroundColor = json.optString("backgroundColor", "#FFFFFF");
        p.darkBgColor = json.optString("darkBgColor", "#17122B");
        p.darkMode = json.optString("darkMode", "off");
        p.statusIcons = json.optString("statusIcons", "auto");
        p.navIcons = json.optString("navIcons", "auto");
        p.menuType = json.optString("menuType", "none");
        p.menuItems = json.optString("menuItems", "Início | #home\nRecarregar | #reload\nVoltar | #back");
        p.externalMode = json.optString("externalMode", "browser");
        p.cacheMode = json.optString("cacheMode", "normal");
        p.permissions = json.optString("permissions", "internet,vibration");
        p.adText = json.optString("adText", "Anúncio");
        p.adUrl = json.optString("adUrl", "");
        p.adPosition = json.optString("adPosition", "bottom");
        p.purchaseLabel = json.optString("purchaseLabel", "Comprar");
        p.purchaseUrl = json.optString("purchaseUrl", "");
        p.reminderTime = json.optString("reminderTime", "09:00");
        p.reminderTitle = json.optString("reminderTitle", "");
        p.reminderBody = json.optString("reminderBody", "");
        p.userAgent = json.optString("userAgent", "");
        p.customCss = json.optString("customCss", "");
        p.customJs = json.optString("customJs", "");
        p.blockedDomains = json.optString("blockedDomains", "");
        p.keyMode = json.optString("keyMode", "exportable");
        p.keyModeSet = json.optBoolean("keyModeSet", false);
        p.darkBackground = json.optBoolean("darkBackground", false);
        p.progressBar = json.optBoolean("progressBar", true);
        p.cutout = json.optBoolean("cutout", true);
        p.hideStatusBar = json.optBoolean("hideStatusBar", false);
        p.splashShowName = json.optBoolean("splashShowName", true);
        p.hasSplashImage = json.optBoolean("hasSplashImage", false);
        p.pullRefresh = json.optBoolean("pullRefresh", true);
        p.hideScrollbar = json.optBoolean("hideScrollbar", false);
        p.backTwice = json.optBoolean("backTwice", true);
        p.edgeSwipe = json.optBoolean("edgeSwipe", false);
        p.offlinePage = json.optBoolean("offlinePage", true);
        p.askFirstOpen = json.optBoolean("askFirstOpen", false);
        p.adEnabled = json.optBoolean("adEnabled", false);
        p.purchaseEnabled = json.optBoolean("purchaseEnabled", false);
        p.notifyEnabled = json.optBoolean("notifyEnabled", false);
        p.reminderEnabled = json.optBoolean("reminderEnabled", false);
        p.cleartext = json.optBoolean("cleartext", true);
        p.allowBackup = json.optBoolean("allowBackup", true);
        p.hardwareAccel = json.optBoolean("hardwareAccel", true);
        p.injectBridge = json.optBoolean("injectBridge", true);
        p.autoVersionCode = json.optBoolean("autoVersionCode", true);
        p.statusOpacity = json.optInt("statusOpacity", 100);
        p.navOpacity = json.optInt("navOpacity", 100);
        p.splashMs = json.optInt("splashMs", 1200);
        p.textZoom = json.optInt("textZoom", 100);
        p.createdAt = json.optLong("createdAt", 0);
        p.lastBuiltAt = json.optLong("lastBuiltAt", 0);
        p.lastApkName = json.optString("lastApkName", "");
        p.builtCount = json.optInt("builtCount", 0);
        return p;
    }

    String initials() {
        StringBuilder out = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (!part.isEmpty() && out.length() < 2) {
                out.append(Character.toUpperCase(part.charAt(0)));
            }
        }
        return out.length() == 0 ? "A" : out.toString();
    }

    String sourceDescription() {
        switch (sourceType) {
            case SOURCE_URL: return "Site: " + url;
            case SOURCE_ZIP: return "ZIP: " + sourceLabel;
            case SOURCE_HTML: return "Arquivos HTML: " + sourceLabel;
            case SOURCE_FOLDER: return "Pasta: " + sourceLabel;
            case SOURCE_TEMPLATE: return "Modelo: " + sourceLabel;
            default: return "Código HTML editado no app";
        }
    }

    static String slug(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return normalized.isEmpty() ? "meu-app" : normalized;
    }

    static String packageFor(String name) {
        String slug = slug(name).replace("-", "");
        if (slug.isEmpty() || Character.isDigit(slug.charAt(0))) slug = "app" + slug;
        return "br.com.forja." + slug;
    }

    static boolean isValidPackage(String pkg) {
        if (pkg == null || !pkg.contains(".")) return false;
        String[] parts = pkg.split("\\.");
        if (parts.length < 2) return false;
        java.util.Set<String> reserved = new java.util.HashSet<>(java.util.Arrays.asList(
                "class", "package", "public", "private", "static", "void", "int", "new",
                "return", "final", "abstract", "interface", "enum", "extends", "super",
                "this", "import", "native", "synchronized", "transient", "volatile"));
        for (String part : parts) {
            if (!part.matches("[a-z][a-z0-9_]*")) return false;
            if (reserved.contains(part)) return false;
        }
        return true;
    }
}
