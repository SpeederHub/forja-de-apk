package br.com.forjaapk;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Descobre a cor de fundo real do conteúdo importado, para o APK gerado não
 * abrir com a tela branca padrão enquanto o HTML ainda está carregando.
 *
 * Ordem de preferência:
 *   1. style inline do &lt;body&gt; (background / background-color)
 *   2. regra html/body nos CSS (inline e arquivos ligados, na ordem do HTML;
 *      a última regra válida vence, como na cascata)
 *   3. &lt;meta name="theme-color"&gt;
 *   4. atributo bgcolor do &lt;body&gt;
 *
 * Retorna "#RRGGBB" ou null quando nada confiável é encontrado. Java puro,
 * sem Android, para poder ser testado fora do aparelho.
 */
final class BackgroundColor {

    private BackgroundColor() {}

    private static final int MAX_HTML_BYTES = 1024 * 1024;
    private static final int MAX_CSS_BYTES = 512 * 1024;
    private static final int MAX_CSS_FILES = 8;

    private static final Pattern LINK_OR_STYLE = Pattern.compile(
            "<link\\b[^>]*>|<style\\b[^>]*>(.*?)</style\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern HREF = Pattern.compile(
            "href\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REL_STYLESHEET = Pattern.compile(
            "rel\\s*=\\s*(?:\"[^\"]*stylesheet[^\"]*\"|'[^']*stylesheet[^']*')",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BODY_TAG = Pattern.compile(
            "<body\\b([^>]*)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_THEME = Pattern.compile(
            "<meta\\b[^>]*name\\s*=\\s*(?:\"theme-color\"|'theme-color')[^>]*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTENT = Pattern.compile(
            "content\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CSS_RULE = Pattern.compile(
            "([^{}]+)\\{([^{}]*)\\}");
    private static final Pattern CSS_VAR_DEF = Pattern.compile(
            "(--[a-zA-Z0-9_-]+)\\s*:\\s*([^;}]+)");
    private static final Pattern HEX = Pattern.compile(
            "#([0-9a-fA-F]{3}|[0-9a-fA-F]{4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})\\b");
    private static final Pattern RGB = Pattern.compile(
            "rgba?\\(\\s*(\\d{1,3})\\s*[, ]\\s*(\\d{1,3})\\s*[, ]\\s*(\\d{1,3})"
                    + "(?:\\s*[,/]\\s*([0-9.]+%?))?\\s*\\)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VAR_USE = Pattern.compile(
            "var\\(\\s*(--[a-zA-Z0-9_-]+)\\s*(?:,([^)]*))?\\)",
            Pattern.CASE_INSENSITIVE);

    private static final Map<String, String> NAMED = new HashMap<>();
    static {
        NAMED.put("black", "#000000");
        NAMED.put("white", "#FFFFFF");
        NAMED.put("red", "#FF0000");
        NAMED.put("green", "#008000");
        NAMED.put("lime", "#00FF00");
        NAMED.put("blue", "#0000FF");
        NAMED.put("navy", "#000080");
        NAMED.put("teal", "#008080");
        NAMED.put("aqua", "#00FFFF");
        NAMED.put("cyan", "#00FFFF");
        NAMED.put("magenta", "#FF00FF");
        NAMED.put("fuchsia", "#FF00FF");
        NAMED.put("yellow", "#FFFF00");
        NAMED.put("orange", "#FFA500");
        NAMED.put("purple", "#800080");
        NAMED.put("pink", "#FFC0CB");
        NAMED.put("brown", "#A52A2A");
        NAMED.put("gray", "#808080");
        NAMED.put("grey", "#808080");
        NAMED.put("silver", "#C0C0C0");
        NAMED.put("maroon", "#800000");
        NAMED.put("olive", "#808000");
    }

    /** Cor detectada do conteúdo, ou null. Nunca lança exceção. */
    static String detect(File wwwDir, String entry) {
        try {
            if (wwwDir == null || !wwwDir.isDirectory()) return null;
            File htmlFile = entryFile(wwwDir, entry);
            if (htmlFile == null) return null;
            String html = readCapped(htmlFile, MAX_HTML_BYTES);
            if (html.isEmpty()) return null;
            File baseDir = htmlFile.getParentFile();

            // 1) style inline do body
            String bodyAttrs = "";
            Matcher body = BODY_TAG.matcher(html);
            if (body.find()) {
                bodyAttrs = body.group(1);
                String inline = attr(bodyAttrs, "style");
                String color = colorFromDeclarations(inline, null);
                if (color != null) return color;
            }

            // 2) CSS inline + ligados, na ordem em que aparecem no HTML
            List<String> cssTexts = new ArrayList<>();
            Matcher token = LINK_OR_STYLE.matcher(html);
            int cssFiles = 0;
            while (token.find()) {
                String tag = token.group();
                if (tag.toLowerCase(Locale.ROOT).startsWith("<style")) {
                    String css = token.group(1);
                    if (css != null && !css.trim().isEmpty()) cssTexts.add(css);
                } else if (cssFiles < MAX_CSS_FILES
                        && REL_STYLESHEET.matcher(tag).find()) {
                    String href = firstGroup(HREF.matcher(tag));
                    File cssFile = localFile(baseDir, href);
                    if (cssFile != null) {
                        cssTexts.add(readCapped(cssFile, MAX_CSS_BYTES));
                        cssFiles++;
                    }
                }
            }
            Map<String, String> vars = new HashMap<>();
            for (String css : cssTexts) collectVars(css, vars);
            String fromCss = null;
            for (String css : cssTexts) {
                String found = colorFromCss(css, vars);
                if (found != null) fromCss = found; // última regra vence
            }
            if (fromCss != null) return fromCss;

            // 3) meta theme-color
            Matcher meta = META_THEME.matcher(html);
            if (meta.find()) {
                String content = firstGroup(CONTENT.matcher(meta.group()));
                String color = parseColor(content, vars);
                if (color != null) return color;
            }

            // 4) bgcolor do body
            return parseColor(attr(bodyAttrs, "bgcolor"), vars);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** True quando a cor do projeto ainda é o branco padrão (não escolhido). */
    static boolean isDefaultWhite(String hex) {
        if (hex == null) return true;
        String value = hex.trim().toLowerCase(Locale.ROOT);
        return value.isEmpty() || value.equals("#ffffff") || value.equals("#fff")
                || value.equals("white") || value.equals("#ffffffff");
    }

    // ---------- internos ----------

    private static File entryFile(File wwwDir, String entry) {
        String name = entry == null || entry.trim().isEmpty()
                ? "index.html" : entry.trim();
        File file = new File(wwwDir, name);
        if (file.isFile()) return file;
        File fallback = new File(wwwDir, "index.html");
        return fallback.isFile() ? fallback : null;
    }

    private static File localFile(File baseDir, String href) {
        if (baseDir == null || href == null) return null;
        String path = href.trim();
        int cut = path.indexOf('?');
        if (cut >= 0) path = path.substring(0, cut);
        cut = path.indexOf('#');
        if (cut >= 0) path = path.substring(0, cut);
        if (path.isEmpty() || path.contains("://") || path.startsWith("//")
                || path.startsWith("data:")) {
            return null;
        }
        try {
            path = java.net.URLDecoder.decode(path, "UTF-8");
        } catch (Exception ignored) {
        }
        File file = path.startsWith("/")
                ? new File(baseDir, path.substring(1))
                : new File(baseDir, path);
        try {
            // não sai da pasta do conteúdo
            String base = baseDir.getCanonicalPath();
            String target = file.getCanonicalPath();
            if (!target.startsWith(base + File.separator) && !target.equals(base)) {
                return null;
            }
        } catch (Exception ignored) {
            return null;
        }
        return file.isFile() ? file : null;
    }

    private static String readCapped(File file, int maxBytes) {
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                int take = Math.min(read, maxBytes - total);
                if (take <= 0) break;
                out.write(buffer, 0, take);
                total += take;
                if (total >= maxBytes) break;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static void collectVars(String css, Map<String, String> vars) {
        Matcher rule = CSS_RULE.matcher(stripComments(css));
        while (rule.find()) {
            String selector = rule.group(1).trim().toLowerCase(Locale.ROOT);
            if (!selector.contains(":root") && !selector.equals("html")) continue;
            Matcher def = CSS_VAR_DEF.matcher(rule.group(2));
            while (def.find()) vars.put(def.group(1), def.group(2).trim());
        }
    }

    private static String colorFromCss(String css, Map<String, String> vars) {
        String found = null;
        Matcher rule = CSS_RULE.matcher(stripComments(css));
        while (rule.find()) {
            String selector = rule.group(1).trim().toLowerCase(Locale.ROOT);
            if (selector.startsWith("@")) continue;
            boolean pageRule = false;
            for (String part : selector.split(",")) {
                String item = part.trim();
                // html, body, html body, body.classe, html[data-...] etc.
                if (item.equals("html") || item.equals("body")
                        || item.startsWith("body.") || item.startsWith("body#")
                        || item.startsWith("body[") || item.startsWith("html.")
                        || item.startsWith("html#") || item.startsWith("html[")
                        || item.equals("html body") || item.equals("html>body")) {
                    pageRule = true;
                    break;
                }
            }
            if (!pageRule) continue;
            String color = colorFromDeclarations(rule.group(2), vars);
            if (color != null) found = color;
        }
        return found;
    }

    /** background-color vence; senão o primeiro token de cor do background. */
    private static String colorFromDeclarations(String declarations,
                                                Map<String, String> vars) {
        if (declarations == null) return null;
        String shorthand = null;
        for (String decl : declarations.split(";")) {
            int colon = decl.indexOf(':');
            if (colon < 0) continue;
            String property = decl.substring(0, colon).trim()
                    .toLowerCase(Locale.ROOT);
            String value = decl.substring(colon + 1).trim()
                    .replaceAll("(?i)!important\\s*$", "").trim();
            if (property.equals("background-color")) {
                String color = parseColor(value, vars);
                if (color != null) return color;
            } else if (property.equals("background")) {
                String color = parseColor(value, vars);
                if (color != null) shorthand = color;
            }
        }
        return shorthand;
    }

    /** Extrai a primeira cor utilizável de um valor CSS. */
    private static String parseColor(String value, Map<String, String> vars) {
        if (value == null) return null;
        String text = value.trim();
        if (text.isEmpty()) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.equals("transparent") || lower.equals("none")
                || lower.equals("inherit") || lower.equals("initial")
                || lower.equals("unset") || lower.equals("currentcolor")) {
            return null;
        }
        Matcher var = VAR_USE.matcher(text);
        if (var.find()) {
            String resolved = vars == null ? null : vars.get(var.group(1));
            if (resolved == null) resolved = var.group(2);
            return parseColor(resolved, vars);
        }
        Matcher hex = HEX.matcher(text);
        if (hex.find()) return normalizeHex(hex.group(1));
        Matcher rgb = RGB.matcher(text);
        if (rgb.find()) {
            if (rgb.group(4) != null) {
                String alpha = rgb.group(4);
                double a = alpha.endsWith("%")
                        ? Double.parseDouble(alpha.replace("%", "")) / 100.0
                        : Double.parseDouble(alpha);
                if (a < 0.5) return null; // quase transparente: não é o fundo
            }
            return String.format(Locale.ROOT, "#%02X%02X%02X",
                    clamp(rgb.group(1)), clamp(rgb.group(2)), clamp(rgb.group(3)));
        }
        for (String word : lower.split("[^a-z]+")) {
            String named = NAMED.get(word);
            if (named != null) return named;
        }
        return null;
    }

    private static String normalizeHex(String digits) {
        String d = digits.toUpperCase(Locale.ROOT);
        switch (d.length()) {
            case 3:
                return "#" + d.charAt(0) + d.charAt(0) + d.charAt(1) + d.charAt(1)
                        + d.charAt(2) + d.charAt(2);
            case 4: // #RGBA — alfa baixo demais não serve de fundo
                if (Character.digit(d.charAt(3), 16) < 8) return null;
                return "#" + d.charAt(0) + d.charAt(0) + d.charAt(1) + d.charAt(1)
                        + d.charAt(2) + d.charAt(2);
            case 6:
                return "#" + d;
            case 8: // #RRGGBBAA
                if (Integer.parseInt(d.substring(6, 8), 16) < 128) return null;
                return "#" + d.substring(0, 6);
            default:
                return null;
        }
    }

    private static int clamp(String number) {
        return Math.max(0, Math.min(255, Integer.parseInt(number)));
    }

    private static String stripComments(String css) {
        return css == null ? "" : css.replaceAll("(?s)/\\*.*?\\*/", " ");
    }

    private static String attr(String attrs, String name) {
        if (attrs == null) return null;
        Matcher matcher = Pattern.compile(
                name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
                Pattern.CASE_INSENSITIVE).matcher(attrs);
        return matcher.find() ? firstNonNull(matcher) : null;
    }

    private static String firstGroup(Matcher matcher) {
        return matcher.find() ? firstNonNull(matcher) : null;
    }

    private static String firstNonNull(Matcher matcher) {
        for (int i = 1; i <= matcher.groupCount(); i++) {
            if (matcher.group(i) != null) return matcher.group(i);
        }
        return null;
    }
}
