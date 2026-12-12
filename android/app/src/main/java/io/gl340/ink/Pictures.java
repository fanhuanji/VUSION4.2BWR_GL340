package io.gl340.ink;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import androidx.exifinterface.media.ExifInterface;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;

import static io.gl340.ink.InkFrame.HEIGHT;
import static io.gl340.ink.InkFrame.WIDTH;

final class Pictures {
    static final class Source {
        final Bitmap bitmap;
        final int orientation;

        Source(Bitmap bitmap, int orientation) {
            this.bitmap = bitmap;
            this.orientation = orientation;
        }
    }

    static final class Preview {
        final Bitmap bitmap;
        final InkFrame frame;

        Preview(Source source, int turns, boolean fill, boolean dither, boolean red) {
            bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            Bitmap input = source.bitmap;
            int exif = source.orientation;
            int angle = 90 * turns;
            if (exif == 3 || exif == 4) angle += 180;
            if (exif == 5 || exif == 6) angle += 90;
            if (exif == 7 || exif == 8) angle -= 90;
            boolean swap = angle % 180 != 0;
            float sx = (float) WIDTH / (swap ? input.getHeight() : input.getWidth());
            float sy = (float) HEIGHT / (swap ? input.getWidth() : input.getHeight());
            float scale = fill ? Math.max(sx, sy) : Math.min(sx, sy);
            canvas.translate(WIDTH / 2f, HEIGHT / 2f);
            canvas.scale(scale, scale);
            canvas.rotate(turns * 90);
            if (exif == 2 || exif == 4 || exif == 5 || exif == 7) canvas.scale(-1, 1);
            canvas.rotate(angle - 90 * turns);
            canvas.drawBitmap(input, -input.getWidth() / 2f, -input.getHeight() / 2f,
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] pixels = new int[WIDTH * HEIGHT];
            bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
            frame = new InkFrame(pixels, dither, red);
            bitmap.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        }
    }

    static Source load(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        int side = Math.max(options.outWidth, options.outHeight);
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("图片格式无法识别");
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (side / options.inSampleSize > 1600) options.inSampleSize *= 2;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        int exif = 1;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in != null) {
                exif = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            }
        } catch (IOException | RuntimeException ignored) {
            // An image can still be decodable with absent or malformed EXIF.
        }
        try (InputStream in = resolver.openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
            if (bitmap == null) throw new IOException("图片解码失败");
            return new Source(bitmap, exif);
        }
    }

    static Source testCard() {
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        c.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(21);
        c.drawText("VUSION    /    GL340", 24, 43, p);
        p.setColor(Color.RED);
        c.drawCircle(337, 97, 39, p);
        p.setColor(Color.BLACK);
        p.setTextSize(90);
        c.drawText("4.2″", 20, 145, p);
        p.setTextSize(20);
        c.drawText("400 × 300 px     •     NFC", 24, 185, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        c.drawRect(24, 218, 376, 273, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(24, 218, 141, 273, p);
        p.setColor(Color.RED);
        c.drawRect(259, 217, 377, 274, p);
        return new Source(bitmap, 1);
    }
}
