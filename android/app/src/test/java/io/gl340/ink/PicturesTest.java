package io.gl340.ink;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PicturesTest {
    @Test public void transparentPixelsUseWhitePaper() {
        Bitmap clear = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888);
        Pictures.Preview result = new Pictures.Preview(new Pictures.Source(clear, 1), 0, false, true, true);
        for (byte b : result.frame.data) assertEquals((byte) 0xff, b);
    }

    @Test public void largePhotoIsSampledAndFitted() throws IOException {
        Bitmap original = Bitmap.createBitmap(3600, 1800, Bitmap.Config.ARGB_8888);
        original.eraseColor(Color.RED);
        File file = File.createTempFile("photo", ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            assertTrue(original.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        original.recycle();
        Pictures.Source source = Pictures.load(RuntimeEnvironment.getApplication().getContentResolver(),
                Uri.fromFile(file));
        assertTrue(file.delete());
        assertEquals(900, source.bitmap.getWidth());
        Pictures.Preview fit = new Pictures.Preview(source, 0, false, true, true);
        assertEquals(30000, fit.frame.data.length);
        assertEquals(Color.WHITE, fit.bitmap.getPixel(200, 10));
        assertEquals(Color.RED, fit.bitmap.getPixel(200, 150));
        Pictures.Preview crop = new Pictures.Preview(source, 0, true, false, true);
        assertEquals(Color.RED, crop.bitmap.getPixel(200, 10));
        Pictures.Preview rotate = new Pictures.Preview(source, 1, false, false, true);
        assertEquals(Color.WHITE, rotate.bitmap.getPixel(10, 150));
        assertEquals(Color.RED, rotate.bitmap.getPixel(200, 10));
    }
}
