package br.com.forjaapk;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Importa o conteúdo do app: ZIP, arquivos HTML ou pasta inteira. */
final class Importer {

    /**
     * Sem limite fixo de tamanho/arquivos: o teto é o espaço livre do
     * celular. Só guardamos uma reserva pequena para o sistema não engasgar
     * com o armazenamento 100% cheio.
     */
    static final long RESERVE_BYTES = 100L * 1024 * 1024;

    /** Espaço livre real no armazenamento onde a pasta mora. */
    static long freeBytes(File dir) {
        File probe = dir;
        while (probe != null && !probe.exists()) probe = probe.getParentFile();
        return probe == null ? 0 : probe.getUsableSpace();
    }

    /** Quanto ainda dá para importar/gerar neste celular agora. */
    static long capacityBytes(File dir) {
        return Math.max(0, freeBytes(dir) - RESERVE_BYTES);
    }

    private static void checkSpace(File dir, long writtenSinceCheck) throws Exception {
        if (writtenSinceCheck < 16L * 1024 * 1024) return;
        if (freeBytes(dir) < RESERVE_BYTES) {
            throw new Exception("Sem espaço no celular para importar tudo. "
                    + "Libere espaço e tente de novo (a Forja guarda só "
                    + "100 MB de reserva para o sistema).");
        }
    }

    static final class Stats {
        int files;
        long bytes;
        final List<String> htmlFiles = new ArrayList<>();
        String entry;
    }

    private Importer() {}

    static String displayName(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) {
        }
        String segment = uri.getLastPathSegment();
        return segment == null ? "arquivo" : segment;
    }

    /** Extrai um ZIP para a pasta www do projeto, com proteção contra zip-slip. */
    static Stats extractZip(ContentResolver resolver, Uri uri, File wwwDir) throws Exception {
        clearDir(wwwDir);
        wwwDir.mkdirs();
        int files = 0;
        long sinceCheck = 0;
        try (InputStream raw = resolver.openInputStream(uri);
             ZipInputStream zip = new ZipInputStream(raw)) {
            ZipEntry entry;
            byte[] buf = new byte[64 * 1024];
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                if (entry.isDirectory() || name.startsWith("__MACOSX/")
                        || name.endsWith("/.DS_Store") || name.equals(".DS_Store")) {
                    continue;
                }
                File target = safeTarget(wwwDir, name);
                File parent = target.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream out = new FileOutputStream(target)) {
                    int r;
                    while ((r = zip.read(buf)) > 0) {
                        out.write(buf, 0, r);
                        sinceCheck += r;
                        if (sinceCheck >= 16L * 1024 * 1024) {
                            checkSpace(wwwDir, sinceCheck);
                            sinceCheck = 0;
                        }
                    }
                }
                files++;
            }
        } catch (Exception e) {
            clearDir(wwwDir);
            throw e;
        }
        if (files == 0) throw new Exception("O ZIP está vazio ou não é um ZIP válido");
        normalizeRoot(wwwDir);
        return stats(wwwDir);
    }

    /** Copia arquivos soltos (HTML, CSS, JS, imagens) para a pasta www. */
    static Stats copyFiles(ContentResolver resolver, List<Uri> uris, File wwwDir) throws Exception {
        clearDir(wwwDir);
        wwwDir.mkdirs();
        try {
            long sinceCheck = 0;
            for (Uri uri : uris) {
                String name = displayName(resolver, uri);
                File target = safeTarget(wwwDir, new File(name).getName());
                try (InputStream in = resolver.openInputStream(uri);
                     OutputStream out = new FileOutputStream(target)) {
                    sinceCheck += copy(in, out);
                }
                if (sinceCheck >= 16L * 1024 * 1024) {
                    checkSpace(wwwDir, sinceCheck);
                    sinceCheck = 0;
                }
            }
        } catch (Exception e) {
            clearDir(wwwDir);
            throw e;
        }
        return stats(wwwDir);
    }

    /** Copia uma pasta inteira escolhida pelo usuário (Document Tree). */
    static Stats copyFolder(ContentResolver resolver, Uri treeUri, File wwwDir) throws Exception {
        clearDir(wwwDir);
        wwwDir.mkdirs();
        String rootId = DocumentsContract.getTreeDocumentId(treeUri);
        int[] counters = {0};
        long[] sinceCheck = {0};
        try {
            copyTree(resolver, treeUri, rootId, wwwDir, counters, sinceCheck, 0);
        } catch (Exception e) {
            clearDir(wwwDir);
            throw e;
        }
        if (counters[0] == 0) throw new Exception("A pasta está vazia");
        normalizeRoot(wwwDir);
        return stats(wwwDir);
    }

    private static void copyTree(ContentResolver resolver, Uri treeUri, String documentId,
                                 File destDir, int[] counters, long[] sinceCheck, int depth)
            throws Exception {
        if (depth > 32) throw new Exception("Pasta funda demais");
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId);
        try (Cursor cursor = resolver.query(childrenUri,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE},
                null, null, null)) {
            if (cursor == null) return;
            while (cursor.moveToNext()) {
                String childId = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                if (name == null || name.equals(".DS_Store")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    File sub = safeTarget(destDir, name);
                    sub.mkdirs();
                    copyTree(resolver, treeUri, childId, sub, counters, sinceCheck, depth + 1);
                } else {
                    File target = safeTarget(destDir, name);
                    Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId);
                    try (InputStream in = resolver.openInputStream(documentUri);
                         OutputStream out = new FileOutputStream(target)) {
                        sinceCheck[0] += copy(in, out);
                    }
                    if (sinceCheck[0] >= 16L * 1024 * 1024) {
                        checkSpace(destDir, sinceCheck[0]);
                        sinceCheck[0] = 0;
                    }
                    counters[0]++;
                }
            }
        }
    }

    /** Se o index.html estiver dentro de uma única subpasta, sobe o conteúdo. */
    static void normalizeRoot(File wwwDir) {
        if (new File(wwwDir, "index.html").exists()) return;
        File[] children = wwwDir.listFiles();
        if (children == null) return;
        File singleDir = null;
        for (File child : children) {
            if (child.isDirectory() && !child.getName().startsWith(".")) {
                if (singleDir != null) return;
                singleDir = child;
            } else if (child.isFile()) {
                return;
            }
        }
        if (singleDir == null || !new File(singleDir, "index.html").exists()) return;
        File[] inside = singleDir.listFiles();
        if (inside == null) return;
        for (File child : inside) {
            child.renameTo(new File(wwwDir, child.getName()));
        }
        singleDir.delete();
    }

    static Stats stats(File wwwDir) {
        Stats stats = new Stats();
        collect(wwwDir, wwwDir, stats);
        stats.htmlFiles.sort((a, b) -> {
            boolean aIndex = a.equals("index.html");
            boolean bIndex = b.equals("index.html");
            if (aIndex != bIndex) return aIndex ? -1 : 1;
            int depth = Integer.compare(a.split("/").length, b.split("/").length);
            return depth != 0 ? depth : a.compareToIgnoreCase(b);
        });
        stats.entry = stats.htmlFiles.isEmpty() ? null : stats.htmlFiles.get(0);
        return stats;
    }

    private static void collect(File root, File dir, Stats stats) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                collect(root, child, stats);
            } else if (child.isFile()) {
                stats.files++;
                stats.bytes += child.length();
                String lower = child.getName().toLowerCase(Locale.US);
                if (lower.endsWith(".html") || lower.endsWith(".htm")) {
                    stats.htmlFiles.add(root.toURI().relativize(child.toURI()).getPath());
                }
            }
        }
    }

    private static File safeTarget(File base, String name) throws Exception {
        File target = new File(base, name);
        String basePath = base.getCanonicalPath();
        String targetPath = target.getCanonicalPath();
        if (!targetPath.startsWith(basePath + File.separator)) {
            throw new Exception("Caminho inseguro no conteúdo: " + name);
        }
        return target;
    }

    static void clearDir(File dir) {
        if (!dir.exists()) return;
        File[] children = dir.listFiles();
        if (children != null) for (File child : children) Store.deleteRecursive(child);
    }

    private static long copy(InputStream in, OutputStream out) throws Exception {
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        int r;
        while ((r = in.read(buf)) > 0) {
            out.write(buf, 0, r);
            total += r;
        }
        return total;
    }
}
