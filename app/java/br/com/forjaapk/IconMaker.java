package br.com.forjaapk;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** Gera o ícone do app (iniciais sobre degradê, ou imagem escolhida) em todos os tamanhos. */
final class IconMaker {

    private IconMaker() {}

    static Bitmap make(Project project, File iconImage, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Path clip = shapePath(project.iconShape, size);
        canvas.clipPath(clip);

        Bitmap image = null;
        if (project.hasIconImage && iconImage != null && iconImage.exists()) {
            image = BitmapFactory.decodeFile(iconImage.getAbsolutePath());
        }
        if (image != null) {
            int side = Math.min(image.getWidth(), image.getHeight());
            int left = (image.getWidth() - side) / 2;
            int top = (image.getHeight() - side) / 2;
            canvas.drawBitmap(image, new Rect(left, top, left + side, top + side),
                    new Rect(0, 0, size, size), new Paint(Paint.FILTER_BITMAP_FLAG));
            return bitmap;
        }

        int base = Ui.parseColor(project.iconColor, Ui.PRIMARY);
        int lighter = lighten(base, 0.35f);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, size, size, lighter, base, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, size, size, bg);

        // brilho suave no canto
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setColor(0x33FFFFFF);
        canvas.drawCircle(size * 0.82f, size * 0.14f, size * 0.34f, glow);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
        String initials = project.initials();
        text.setTextSize(size * (initials.length() > 1 ? 0.42f : 0.52f));
        Paint.FontMetrics metrics = text.getFontMetrics();
        float y = size / 2f - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText(initials, size / 2f, y, text);
        return bitmap;
    }

    private static Path shapePath(String shape, int size) {
        Path path = new Path();
        RectF rect = new RectF(0, 0, size, size);
        if ("circle".equals(shape)) {
            path.addOval(rect, Path.Direction.CW);
        } else if ("square".equals(shape)) {
            path.addRoundRect(rect, size * 0.08f, size * 0.08f, Path.Direction.CW);
        } else {
            path.addRoundRect(rect, size * 0.24f, size * 0.24f, Path.Direction.CW);
        }
        return path;
    }

    private static int lighten(int color, float amount) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        r = Math.round(r + (255 - r) * amount);
        g = Math.round(g + (255 - g) * amount);
        b = Math.round(b + (255 - b) * amount);
        return Color.rgb(r, g, b);
    }

    static Map<String, byte[]> pngsByDensity(Project project, File iconImage) {
        Map<String, Integer> sizes = new LinkedHashMap<>();
        sizes.put("mdpi", 48);
        sizes.put("hdpi", 72);
        sizes.put("xhdpi", 96);
        sizes.put("xxhdpi", 144);
        sizes.put("xxxhdpi", 192);
        Map<String, byte[]> result = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : sizes.entrySet()) {
            Bitmap bitmap = make(project, iconImage, entry.getValue());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            result.put(entry.getKey(), out.toByteArray());
        }
        return result;
    }
}
