package br.com.forjaapk;

import android.content.Context;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Persistência dos projetos e dos APKs gerados, tudo no armazenamento do app. */
final class Store {

    private final Context context;
    final List<Project> projects = new ArrayList<>();

    Store(Context context) {
        this.context = context.getApplicationContext();
        load();
    }

    File projectsFile() {
        return new File(context.getFilesDir(), "projects.json");
    }

    File projectDir(Project project) {
        return new File(new File(context.getFilesDir(), "projects"), project.id);
    }

    File wwwDir(Project project) {
        return new File(projectDir(project), "www");
    }

    File iconImageFile(Project project) {
        return new File(projectDir(project), "icon.png");
    }

    File splashImageFile(Project project) {
        return new File(projectDir(project), "splash.png");
    }

    File outputDir() {
        File dir = new File(context.getFilesDir(), "output");
        dir.mkdirs();
        return dir;
    }

    File templateFile() {
        return new File(context.getFilesDir(), "template.apk");
    }

    void load() {
        projects.clear();
        File file = projectsFile();
        if (!file.exists()) return;
        try {
            String text = new String(readAll(file), StandardCharsets.UTF_8);
            JSONArray array = new JSONArray(text);
            for (int i = 0; i < array.length(); i++) {
                projects.add(Project.fromJson(array.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
    }

    void save() {
        try {
            JSONArray array = new JSONArray();
            for (Project project : projects) array.put(project.toJson());
            try (FileOutputStream out = new FileOutputStream(projectsFile())) {
                out.write(array.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    Project create(String sourceType) {
        Project project = new Project();
        project.id = String.valueOf(System.currentTimeMillis());
        project.sourceType = sourceType;
        project.createdAt = System.currentTimeMillis();
        projects.add(0, project);
        wwwDir(project).mkdirs();
        save();
        return project;
    }

    void delete(Project project) {
        projects.remove(project);
        deleteRecursive(projectDir(project));
        save();
    }

    static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursive(child);
        }
        file.delete();
    }

    static byte[] readAll(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            return out.toByteArray();
        }
    }

    static void writeText(File file, String text) throws Exception {
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    static String readText(File file) throws Exception {
        return new String(readAll(file), StandardCharsets.UTF_8);
    }

    static long dirSize(File dir) {
        if (dir == null || !dir.exists()) return 0;
        if (dir.isFile()) return dir.length();
        long total = 0;
        File[] children = dir.listFiles();
        if (children != null) for (File child : children) total += dirSize(child);
        return total;
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0);
        }
        return String.format(java.util.Locale.US, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0);
    }
}
