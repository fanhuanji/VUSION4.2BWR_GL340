package io.gl340.ink;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowNfcAdapter;

import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MainActivityTest {
    private ActivityController<MainActivity> controller;
    private MainActivity activity;
    private ImageView preview;

    @Before public void setup() {
        shadowOf(org.robolectric.RuntimeEnvironment.getApplication().getPackageManager())
                .setSystemFeature(PackageManager.FEATURE_NFC, true);
        ShadowNfcAdapter.setNfcHardwareExists(true);
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        activity = controller.get();
        preview = activity.findViewById(R.id.preview);
    }

    @After public void finish() { controller.pause().stop().destroy(); }

    private int choose() {
        assertTrue(preview.performClick());
        ShadowActivity.IntentForResult request = shadowOf(activity).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, request.intent.getAction());
        assertEquals("image/*", request.intent.getType());
        assertNull(request.intent.getExtras());
        return request.requestCode;
    }

    private void await(String text) throws InterruptedException {
        TextView status = activity.findViewById(R.id.status);
        for (int i = 0; i < 300 && !preview.isEnabled(); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(preview.isEnabled());
        assertTrue(status.getText().toString(), status.getText().toString().contains(text));
    }

    @Test public void missingAndUnreadableReturnsRecover() throws Exception {
        activity.onActivityResult(choose(), Activity.RESULT_CANCELED, null);
        activity.onActivityResult(choose(), Activity.RESULT_OK, null);
        await("未收到图片地址");
        activity.onActivityResult(choose(), Activity.RESULT_OK, new Intent());
        await("未收到图片地址");
        activity.onActivityResult(choose(), Activity.RESULT_OK,
                new Intent().setData(Uri.fromFile(File.createTempFile("empty", ".png"))));
        await("图片处理失败");
        activity.findViewById(R.id.sample).performClick();
        await("预览已就绪");
    }

    @Test public void clickThenPickUriWithoutBitmapExtras() throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        Pictures.testCard().bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        Uri uri = Uri.parse("content://photos/picked/123");
        shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                () -> new java.io.ByteArrayInputStream(out.toByteArray()));
        activity.onActivityResult(choose(), Activity.RESULT_OK, new Intent().setData(uri));
        await("预览已就绪");
        Bitmap shown = ((BitmapDrawable) preview.getDrawable()).getBitmap();
        assertEquals(400, shown.getWidth());
        assertEquals(300, shown.getHeight());
        assertEquals(InkFrame.RED, shown.getPixel(337, 97));
        activity.findViewById(R.id.red).performClick();
        await("预览已就绪");
        assertNotEquals(InkFrame.RED, ((BitmapDrawable) preview.getDrawable()).getBitmap().getPixel(337, 97));
        Intent clipped = new Intent();
        clipped.setClipData(ClipData.newRawUri("image", uri));
        activity.onActivityResult(choose(), Activity.RESULT_OK, clipped);
        await("预览已就绪");
    }

    private ShadowNfcAdapter enableNfc() {
        ShadowNfcAdapter nfc = shadowOf(NfcAdapter.getDefaultAdapter(activity));
        nfc.setEnabled(true);
        controller.pause().resume();
        return nfc;
    }

    @Test public void nfcRequiresExplicitStartAndStopsWhenPaused() throws Exception {
        ShadowNfcAdapter nfc = enableNfc();
        android.view.View send = activity.findViewById(R.id.send);
        assertFalse(send.isEnabled());
        activity.findViewById(R.id.sample).performClick();
        await("预览已就绪");
        assertFalse(nfc.isInReaderMode());
        assertTrue(send.isEnabled());
        send.performClick();
        assertTrue(nfc.isInReaderMode());
        assertFalse(preview.isEnabled());
        send.performClick();
        assertFalse(nfc.isInReaderMode());
        send.performClick();
        controller.pause().resume();
        assertFalse(nfc.isInReaderMode());
        assertTrue(preview.isEnabled());
    }

    @Test public void sampleFitsPhoneWidth() throws Exception {
        enableNfc();
        activity.findViewById(R.id.sample).performClick();
        await("预览已就绪");
        android.view.View page = activity.findViewById(R.id.page);
        int exact = android.view.View.MeasureSpec.EXACTLY;
        page.measure(exact | 390, exact | 812);
        page.layout(0, 0, 390, 812);
        assertEquals(330, preview.getWidth());
        assertTrue(Math.abs(preview.getWidth() * 0.75 - preview.getHeight()) <= 1);
        Bitmap screen = Bitmap.createBitmap(390, 812, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(screen);
        canvas.drawColor(0xfff5f5f1);
        page.draw(canvas);
        try (FileOutputStream out = new FileOutputStream("build/sample-screen.png")) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
