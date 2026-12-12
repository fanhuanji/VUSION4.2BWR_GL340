package io.gl340.ink;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.TagLostException;
import android.nfc.tech.NfcA;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class MainActivity extends Activity {
    private static final int PICK = 41;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ImageView preview;
    private TextView status, nfc, hint;
    private Switch fill, dither, red;
    private Button pick, sample, rotate, send;
    private ProgressBar progress;
    private NfcAdapter adapter;
    private Pictures.Source source;
    private Pictures.Preview picture;
    private int turns;
    private boolean rendering;
    private Object session;
    private Future<?> transmission;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        View page = findViewById(R.id.page);
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        preview = findViewById(R.id.preview);
        hint = findViewById(R.id.hint);
        status = findViewById(R.id.status);
        nfc = findViewById(R.id.nfc);
        pick = findViewById(R.id.pick);
        rotate = findViewById(R.id.rotate);
        sample = findViewById(R.id.sample);
        fill = findViewById(R.id.fill);
        dither = findViewById(R.id.dither);
        red = findViewById(R.id.red);
        send = findViewById(R.id.send);
        progress = findViewById(R.id.progress);
        preview.setImageBitmap(android.graphics.Bitmap.createBitmap(400, 300,
                android.graphics.Bitmap.Config.ARGB_8888));
        preview.setOnClickListener(v -> choose());
        pick.setOnClickListener(v -> choose());
        rotate.setOnClickListener(v -> render(null, false, (turns + 1) % 4));
        sample.setOnClickListener(v -> render(null, true, 0));
        for (Switch option : new Switch[]{fill, red, dither}) {
            option.setOnClickListener(v -> render(null, false, turns));
        }
        nfc.setOnClickListener(v -> {
            if (adapter != null && session == null) {
                try {
                    startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));
                } catch (RuntimeException e) {
                    status.setText(R.string.nfc_settings);
                }
            }
        });
        send.setOnClickListener(v -> {
            if (session != null) stop("已取消，请移开手机再重新写入");
            else arm();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        refreshNfc();
        controls();
    }

    private boolean refreshNfc() {
        boolean enabled = false;
        try {
            adapter = NfcAdapter.getDefaultAdapter(this);
            enabled = adapter != null && adapter.isEnabled();
        } catch (RuntimeException unavailable) {
            adapter = null;
        }
        nfc.setText(adapter == null ? R.string.no_nfc : enabled ? R.string.nfc_on : R.string.nfc_off);
        nfc.setTextColor(enabled ? 0xff24694e : 0xffa32620);
        return enabled;
    }

    private void controls() {
        boolean idle = !rendering && session == null;
        preview.setEnabled(idle);
        pick.setEnabled(idle);
        sample.setEnabled(idle);
        for (View button : new View[]{rotate, fill, dither, red}) {
            button.setEnabled(idle && source != null);
        }
        rotate.setAlpha(rotate.isEnabled() ? 1f : 0.4f);
        send.setText(session == null ? R.string.write : R.string.cancel);
        send.setEnabled(!rendering && adapter != null && picture != null);
        send.setAlpha(send.isEnabled() ? 1f : 0.45f);
        send.setKeepScreenOn(session != null);
    }

    private void choose() {
        for (String action : new String[]{Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT}) {
            try {
                startActivityForResult(new Intent(action).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), PICK);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // Some vendor ROMs only provide GET_CONTENT.
            }
        }
        status.setText(R.string.no_picker);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK || result != RESULT_OK) return;
        Uri uri = data == null ? null : data.getData();
        if (uri == null && data != null && data.getClipData() != null
                && data.getClipData().getItemCount() > 0) {
            uri = data.getClipData().getItemAt(0).getUri();
        }
        if (uri == null) {
            status.setText(R.string.no_uri);
            return;
        }
        render(uri, false, 0);
    }

    private void render(Uri uri, boolean demo, int rotation) {
        if (rendering || session != null) return;
        boolean crop = fill.isChecked(), diffuse = dither.isChecked(), color = red.isChecked();
        Pictures.Source current = source;
        rendering = true;
        progress.setVisibility(View.GONE);
        status.setText(R.string.rendering);
        controls();
        worker.execute(() -> {
            try {
                Pictures.Source next = demo ? Pictures.testCard()
                        : uri == null ? current : Pictures.load(getContentResolver(), uri);
                Pictures.Preview result = new Pictures.Preview(next, rotation, crop, diffuse, color);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    source = next;
                    turns = rotation;
                    picture = result;
                    preview.setImageBitmap(result.bitmap);
                    hint.setVisibility(View.GONE);
                    rendering = false;
                    status.setText(R.string.ready);
                    controls();
                });
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                Log.w("Ink", "Image decode failed", error);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    rendering = false;
                    // A failed selection must never leave the previous frame armed.
                    picture = null;
                    source = null;
                    preview.setImageDrawable(null);
                    hint.setVisibility(View.VISIBLE);
                    status.setText(R.string.failed);
                    controls();
                });
            }
        });
    }

    private void arm() {
        if (picture == null || rendering) return;
        if (!refreshNfc()) {
            status.setText(R.string.enable_nfc);
            controls();
            return;
        }
        Object token = new Object();
        session = token;
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        status.setText(R.string.waiting);
        controls();
        Bundle extras = new Bundle();
        extras.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 500);
        try {
            adapter.enableReaderMode(this, tag -> runOnUiThread(() -> start(token, tag)),
                    NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, extras);
            send.postDelayed(() -> {
                if (session == token && transmission == null) stop("未检测到价签，请重新开始");
            }, 45000);
        } catch (RuntimeException e) {
            stop("无法启用 NFC 读卡模式，请检查系统设置");
        }
    }

    private void start(Object token, Tag tag) {
        if (session != token || transmission != null) return;
        byte[] data = picture.frame.data;
        status.setText(R.string.handshake);
        transmission = worker.submit(() -> {
            long started = SystemClock.elapsedRealtime();
            String message;
            try (NfcA link = NfcA.get(tag)) {
                if (link == null) throw new IOException("不支持该标签");
                link.connect();
                link.setTimeout(600);
                if (link.getMaxTransceiveLength() < 67) throw new IOException("手机不支持 67 字节指令");
                new EpdTransfer(link::transceive).send(data, (count, retries) -> runOnUiThread(() -> {
                    if (session != token) return;
                    progress.setProgress(count);
                    status.setText(getString(R.string.progress,
                            getString(count <= 250 ? R.string.black : R.string.red), count, retries));
                }));
                message = getString(R.string.complete,
                        (SystemClock.elapsedRealtime() - started) / 1000.0);
            } catch (TagLostException lost) {
                message = "连接已断开，请移开手机再重新写入";
            } catch (IOException | RuntimeException e) {
                Log.w("Ink", "Transfer failed", e);
                message = "写入失败，请移开后重试。\n" + (e.getMessage() == null ? "NFC 通信异常" : e.getMessage());
            }
            String result = message;
            runOnUiThread(() -> {
                if (session == token) stop(result);
            });
        });
    }

    private void stop(String message) {
        session = null;
        if (transmission != null) transmission.cancel(true);
        transmission = null;
        try {
            adapter.disableReaderMode(this);
        } catch (RuntimeException e) {
            Log.w("Ink", "Reader unavailable", e);
        }
        status.setText(message);
        controls();
    }

    @Override protected void onPause() {
        if (session != null) stop("已暂停写入，请移开手机再重新开始");
        super.onPause();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
