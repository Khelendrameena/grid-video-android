package com.khelendra.gridvideo;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PICK = 42;
    private Uri videoUri, resultUri;
    private long durationMs = 0;
    private int srcW = 0, srcH = 0, srcRot = 0;
    private volatile boolean cancelled = false, working = false;

    private TextView info, colsLabel, trimLabel, progressText, statusText;
    private ImageView preview;
    private Spinner modeSp, shapeSp, paletteSp, resSp, fpsSp;
    private SeekBar colsBar, startBar, endBar;
    private EditText handleEt;
    private ProgressBar progress;
    private Button convertBtn, cancelBtn, playBtn, shareBtn;

    static class Settings {
        boolean reel; int cols, rows, W, H, gridH, fps;
        String shape, palette, handle;
        long startUs, endUs;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView label(LinearLayout p, String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0, dp(10), 0, dp(4)); p.addView(t); return t;
    }
    private Button button(LinearLayout p, String s, int bg) {
        Button b = new Button(this); b.setText(s); b.setTextColor(Color.WHITE);
        b.setBackgroundColor(bg); b.setAllCaps(false); b.setTextSize(16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(8); b.setLayoutParams(lp); p.addView(b); return b;
    }
    private Spinner spinner(LinearLayout p, String title, String[] items) {
        label(p, title, 14, 0xFF9FB3C8);
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items);
        s.setAdapter(a); s.setBackgroundColor(0xFFE2E8F0); p.addView(s); return s;
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(0xFF0B1018);
        LinearLayout p = new LinearLayout(this); p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(18), dp(18), dp(18), dp(30)); sv.addView(p);

        TextView title = label(p, "▦ GridVideo", 30, Color.WHITE); title.setTypeface(Typeface.DEFAULT_BOLD);
        label(p, "Koi bhi video → dot-grid reel. Sab phone par, offline.", 14, 0xFF9FB3C8);

        Button pick = button(p, "🎞  Gallery se video chuno", 0xFF2563EB);
        pick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("video/*");
            startActivityForResult(i, PICK);
        }});
        info = label(p, "Video nahi chuna abhi. 60 second se chhoti clip best rahegi.", 14, 0xFFE2E8F0);

        modeSp = spinner(p, "Style", new String[]{"🎬 Reel mode (grid + code panel)", "▦ Full grid"});
        shapeSp = spinner(p, "Dot shape", new String[]{"Square", "Circle"});
        paletteSp = spinner(p, "Colours", new String[]{"Vivid", "Original", "Retro", "Mono"});
        resSp = spinner(p, "Output size", new String[]{"720 × 1280 (fast)", "1080 × 1920 (slow, sharp)"});
        fpsSp = spinner(p, "FPS", new String[]{"24 fps (fast)", "30 fps"});

        colsLabel = label(p, "Dots across: 160", 14, 0xFF9FB3C8);
        colsBar = new SeekBar(this); colsBar.setMax(140); colsBar.setProgress(80); p.addView(colsBar);
        colsBar.setOnSeekBarChangeListener(new SimpleSeek() { public void changed() {
            colsLabel.setText("Dots across: " + (80 + colsBar.getProgress()) + "  (150–190 upload ke baad best)"); }});
        colsLabel.setText("Dots across: 160  (150–190 upload ke baad best)");

        label(p, "Tumhara handle (reel mode me dikhega)", 14, 0xFF9FB3C8);
        handleEt = new EditText(this); handleEt.setText("@khelendra"); handleEt.setTextColor(Color.WHITE);
        handleEt.setBackgroundColor(0xFF1B2432); handleEt.setPadding(dp(10), dp(10), dp(10), dp(10)); p.addView(handleEt);

        trimLabel = label(p, "Trim: poori video", 14, 0xFF9FB3C8);
        label(p, "Start", 12, 0xFF64748B); startBar = new SeekBar(this); p.addView(startBar);
        label(p, "End", 12, 0xFF64748B); endBar = new SeekBar(this); p.addView(endBar);
        SimpleSeek trimSeek = new SimpleSeek() { public void changed() { updateTrimLabel(); }};
        startBar.setOnSeekBarChangeListener(trimSeek); endBar.setOnSeekBarChangeListener(trimSeek);

        Button prev = button(p, "👁  Ek frame preview dekho", 0xFF334155);
        prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { doPreview(); }});
        preview = new ImageView(this); preview.setAdjustViewBounds(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(460)); plp.topMargin = dp(10);
        preview.setLayoutParams(plp); preview.setBackgroundColor(0xFF111827); p.addView(preview);

        convertBtn = button(p, "▶  Convert karo", 0xFF16A34A);
        convertBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startConvert(); }});
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000); progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(-1, dp(18)); prlp.topMargin = dp(12);
        progress.setLayoutParams(prlp); p.addView(progress);
        progressText = label(p, "", 15, 0xFF7DD3FC);
        cancelBtn = button(p, "✕  Cancel", 0xFFB91C1C); cancelBtn.setVisibility(View.GONE);
        cancelBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cancelled = true; }});
        statusText = label(p, "", 14, 0xFFE2E8F0);
        playBtn = button(p, "▶  Result chalao", 0xFF2563EB); playBtn.setVisibility(View.GONE);
        playBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (resultUri != null) { Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(resultUri, "video/mp4"); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i); } }});
        shareBtn = button(p, "↗  Share karo", 0xFF7C3AED); shareBtn.setVisibility(View.GONE);
        shareBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (resultUri != null) { Intent i = new Intent(Intent.ACTION_SEND); i.setType("video/mp4");
                i.putExtra(Intent.EXTRA_STREAM, resultUri); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "GridVideo share")); } }});
        label(p, "Note: video centre-crop hoti hai (landscape clip ke side katenge). "
            + "Convert CPU kaam hai — 720p, 24 fps aur chhoti clip sabse tez. "
            + "Screen band mat karna convert ke time.", 12, 0xFF64748B);
        setContentView(sv);
    }

    abstract class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        public abstract void changed();
        public void onProgressChanged(SeekBar s, int pr, boolean f) { changed(); }
        public void onStartTrackingTouch(SeekBar s) {}
        public void onStopTrackingTouch(SeekBar s) {}
    }

    private void updateTrimLabel() {
        if (durationMs <= 0) { trimLabel.setText("Trim: poori video"); return; }
        int total = (int) Math.max(1, durationMs / 1000);
        int st = Math.min(startBar.getProgress(), total - 1);
        int en = Math.max(endBar.getProgress(), st + 1); en = Math.min(en, total);
        trimLabel.setText(String.format(Locale.US, "Trim: %ds → %ds  (%d second banegi)%s",
            st, en, en - st, (en - st > 60 ? "  ⚠ 60s se lambi, time lagega" : "")));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        videoUri = data.getData();
        try { getContentResolver().takePersistableUriPermission(videoUri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) {}
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(this, videoUri);
            durationMs = parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            srcW = (int) parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            srcH = (int) parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            srcRot = (int) parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
        } catch (Exception e) { info.setText("Video padh nahi paya: " + e.getMessage()); return; }
        finally { try { r.release(); } catch (Exception ignored) {} }
        int total = (int) Math.max(1, durationMs / 1000);
        startBar.setMax(total); endBar.setMax(total); startBar.setProgress(0);
        endBar.setProgress(Math.min(total, 60)); updateTrimLabel();
        info.setText(String.format(Locale.US, "✓ Video: %d×%d, %.1f second%s", srcW, srcH,
            durationMs / 1000.0, durationMs > 60000 ? "\n⚠ Lambi hai — pehle 60s set kar diye, trim badal sakte ho." : ""));
        statusText.setText(""); doPreview();
    }
    private long parseLong(String s) { try { return Long.parseLong(s); } catch (Exception e) { return 0; } }

    private Settings settings() {
        Settings s = new Settings();
        s.reel = modeSp.getSelectedItemPosition() == 0;
        s.shape = shapeSp.getSelectedItemPosition() == 0 ? "square" : "circle";
        s.palette = new String[]{"vivid","original","retro","mono"}[paletteSp.getSelectedItemPosition()];
        boolean hd = resSp.getSelectedItemPosition() == 1;
        s.W = hd ? 1080 : 720; s.H = hd ? 1920 : 1280;
        s.fps = fpsSp.getSelectedItemPosition() == 0 ? 24 : 30;
        s.cols = 80 + colsBar.getProgress();
        s.gridH = s.reel ? (int) (s.H * 0.70f) : s.H;
        s.rows = Math.max(10, Math.round(s.cols * (float) s.gridH / s.W));
        s.handle = handleEt.getText().toString().trim();
        if (s.handle.isEmpty()) s.handle = "@khelendra";
        int total = (int) Math.max(1, durationMs / 1000);
        int st = Math.min(startBar.getProgress(), total - 1);
        int en = Math.min(Math.max(endBar.getProgress(), st + 1), total);
        s.startUs = st * 1000000L;
        s.endUs = Math.min(en * 1000000L, durationMs * 1000L);
        if (s.endUs <= s.startUs) s.endUs = s.startUs + 1000000L;
        return s;
    }

    private void doPreview() {
        if (videoUri == null) { toast("Pehle video chuno bhai"); return; }
        final Settings s = settings();
        statusText.setText("Preview bana raha hu…");
        new Thread(new Runnable() { public void run() {
            try {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                r.setDataSource(MainActivity.this, videoUri);
                long t = s.startUs + (s.endUs - s.startUs) / 3;
                Bitmap frame = r.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                r.release();
                if (frame == null) throw new Exception("frame nahi mila");
                int[] cells = cellsFromBitmap(frame, s);
                final Bitmap out = new Renderer(s).render(cells, (t - s.startUs) / 1000000.0, 0);
                runOnUiThread(new Runnable() { public void run() {
                    preview.setImageBitmap(out); statusText.setText("Preview ready — settings badlo ya Convert dabao."); }});
            } catch (final Exception e) {
                runOnUiThread(new Runnable() { public void run() { statusText.setText("Preview fail: " + e.getMessage()); }});
            }
        }}).start();
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    static int[] cellsFromBitmap(Bitmap src, Settings s) {
        float want = (float) s.W / s.gridH, have = (float) src.getWidth() / src.getHeight();
        int cw = src.getWidth(), ch = src.getHeight(), x = 0, y = 0;
        if (have > want) { cw = (int) (ch * want); x = (src.getWidth() - cw) / 2; }
        else { ch = (int) (cw / want); y = (src.getHeight() - ch) / 2; }
        Bitmap crop = Bitmap.createBitmap(src, x, y, Math.max(1,cw), Math.max(1,ch));
        Bitmap small = Bitmap.createScaledBitmap(crop, s.cols, s.rows, true);
        int[] px = new int[s.cols * s.rows];
        small.getPixels(px, 0, s.cols, 0, 0, s.cols, s.rows);
        for (int i = 0; i < px.length; i++) px[i] = grade(px[i], s.palette);
        return px;
    }

    static int clamp(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
    static int grade(int c, String palette) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        if ("mono".equals(palette)) { int y = (r*299 + g*587 + b*114) / 1000; return Color.rgb(y,y,y); }
        if ("original".equals(palette)) return Color.rgb(r,g,b);
        float sat = "retro".equals(palette) ? 1.12f : 1.38f;
        float con = "retro".equals(palette) ? 1.04f : 1.10f;
        int avg = (r + g + b) / 3;
        r = clamp((int) ((avg + (r-avg)*sat - 128) * con + 128));
        g = clamp((int) ((avg + (g-avg)*sat - 128) * con + 128));
        b = clamp((int) ((avg + (b-avg)*sat - 128) * con + 128));
        if ("retro".equals(palette)) {
            r = clamp((r/36)*36 + 18 + 10); g = clamp((g/36)*36 + 18); b = clamp((b/36)*36 + 12 - 6);
        }
        return Color.rgb(r,g,b);
    }

    // ---------------- Renderer: dots + HUD + scrolling code panel ----------------
    static class Renderer {
        final Settings s; final Bitmap out, overlay, small; final Canvas canvas;
        final Paint noFilter = new Paint(), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;
        Renderer(Settings s) {
            this.s = s; k = s.W / 720f;
            out = Bitmap.createBitmap(s.W, s.H, Bitmap.Config.ARGB_8888);
            canvas = new Canvas(out);
            small = Bitmap.createBitmap(s.cols, s.rows, Bitmap.Config.ARGB_8888);
            noFilter.setFilterBitmap(false); noFilter.setAntiAlias(false);
            text.setTypeface(Typeface.MONOSPACE);
            overlay = Bitmap.createBitmap(s.W, s.gridH, Bitmap.Config.ARGB_8888);
            Canvas oc = new Canvas(overlay); oc.drawColor(0xFF05070A);
            Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
            clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            float cw = (float) s.W / s.cols, ch = (float) s.gridH / s.rows;
            for (int y = 0; y < s.rows; y++) for (int x = 0; x < s.cols; x++) {
                float cx = x * cw, cy = y * ch;
                if ("circle".equals(s.shape))
                    oc.drawCircle(cx + cw/2, cy + ch/2, Math.min(cw,ch) * 0.43f, clear);
                else
                    oc.drawRect(cx + cw*0.11f, cy + ch*0.11f, cx + cw*0.89f, cy + ch*0.89f, clear);
            }
        }
        Bitmap render(int[] cells, double tSec, int frameIdx) {
            canvas.drawColor(0xFF05070A);
            small.setPixels(cells, 0, s.cols, 0, 0, s.cols, s.rows);
            canvas.drawBitmap(small, new Rect(0,0,s.cols,s.rows), new Rect(0,0,s.W,s.gridH), noFilter);
            canvas.drawBitmap(overlay, 0, 0, null);
            // timer top-right
            text.setTextSize(19 * k); text.setColor(Color.WHITE);
            text.setShadowLayer(4*k, 0, 0, Color.BLACK);
            String timer = String.format(Locale.US, "● t %05.2fs", tSec);
            canvas.drawText(timer, s.W - text.measureText(timer) - 16*k, 34*k, text);
            if (s.reel) {
                String hud1 = s.handle;
                String hud2 = String.format(Locale.US, "frame %d   dots %,d   %d×%d   %d fps",
                    frameIdx, s.cols * s.rows, s.cols, s.rows, s.fps);
                text.setTextSize(18 * k);
                canvas.drawText(hud1, 16*k, s.gridH - 38*k, text);
                canvas.drawText(hud2, 16*k, s.gridH - 12*k, text);
                text.setShadowLayer(0,0,0,0);
                drawPanel(tSec);
            } else text.setShadowLayer(0,0,0,0);
            return out;
        }
        void drawPanel(double tSec) {
            int top = s.gridH;
            Paint bg = new Paint(); bg.setColor(0xFF0D1117);
            canvas.drawRect(0, top, s.W, s.H, bg);
            bg.setColor(0xFF161B22); canvas.drawRect(0, top, s.W, top + 44*k, bg);
            text.setTextSize(19 * k); text.setColor(0xFFE6EDF3);
            canvas.drawText("gridvideo.py", 18*k, top + 30*k, text);
            text.setColor(0xFF3FB950);
            String run = "● running · " + s.fps + " fps";
            canvas.drawText(run, s.W - text.measureText(run) - 18*k, top + 30*k, text);
            float lh = 27 * k; text.setTextSize(18.5f * k);
            int areaTop = (int) (top + 52*k);
            double scroll = tSec * 1.6; // lines per second
            int first = (int) Math.floor(scroll);
            float frac = (float) (scroll - first);
            int visible = (int) ((s.H - areaTop) / lh) + 2;
            Paint hl = new Paint(); hl.setColor(0xFF1C2A1E);
            for (int i = 0; i < visible; i++) {
                int idx = ((first + i) % CODE.length + CODE.length) % CODE.length;
                float y = areaTop + (i - frac) * lh + lh * 0.75f;
                if (y < areaTop + 6*k || y > s.H + lh) continue;
                if (i == 4) canvas.drawRect(0, y - lh*0.78f, s.W, y + lh*0.22f, hl);
                text.setColor(0xFF484F58);
                String num = String.valueOf(401 + idx);
                canvas.drawText(num, 58*k - text.measureText(num), y, text);
                String line = CODE[idx];
                String tr = line.trim();
                if (tr.startsWith("#")) text.setColor(0xFF7D8590);
                else if (tr.startsWith("def ") || tr.startsWith("class ")) text.setColor(0xFFFF7B72);
                else if (tr.startsWith("return") || tr.startsWith("if ") || tr.startsWith("for ") || tr.startsWith("while")) text.setColor(0xFFD2A8FF);
                else if (line.contains("\"")) text.setColor(0xFFA5D6FF);
                else if (line.contains("=")) text.setColor(0xFF79C0FF);
                else text.setColor(0xFFE6EDF3);
                canvas.drawText(line, 76*k, y, text);
            }
        }
    }

    static final String[] CODE = {
        "# gridvideo - any video, one dot at a time",
        "import numpy as np",
        "from PIL import Image, ImageDraw",
        "",
        "COLS = 160          # dots across",
        "GAP = 0.22          # dark space between dots",
        "VIVID = 1.38        # colour, but not a cartoon",
        "",
        "def grade(frame, palette=\"vivid\"):",
        "    f = frame.astype(np.float32)",
        "    grey = f.mean(axis=2, keepdims=True)",
        "    f = grey + (f - grey) * VIVID",
        "    f = (f - 128) * 1.10 + 128",
        "    return np.clip(f, 0, 255).astype(np.uint8)",
        "",
        "def to_grid(frame, cols, rows):",
        "    # centre-crop to the reel, then shrink hard",
        "    h, w = frame.shape[:2]",
        "    want = cols / rows",
        "    if w / h > want:",
        "        cut = int(h * want); x = (w - cut) // 2",
        "        frame = frame[:, x:x + cut]",
        "    small = Image.fromarray(frame)",
        "    return np.asarray(small.resize((cols, rows)))",
        "",
        "def stamp_dots(cells, size, shape=\"square\"):",
        "    # one mask, every dot in a single pass",
        "    mask = dot_mask(cells.shape, size, shape)",
        "    big = np.kron(cells, np.ones((cell, cell, 1)))",
        "    return np.where(mask, big, BACKGROUND)",
        "",
        "def panel(t, lines, fps):",
        "    # the editor underneath, scrolling slowly",
        "    first = int(t * 1.6) % len(lines)",
        "    draw_header(\"gridvideo.py\", fps)",
        "    for i in range(VISIBLE):",
        "        line = lines[(first + i) % len(lines)]",
        "        draw_line(401 + i, highlight(line))",
        "",
        "def convert(src, out, cols=160, fps=24):",
        "    frames = decode(src, fps=fps)",
        "    for n, frame in enumerate(frames):",
        "        cells = grade(to_grid(frame, cols, rows))",
        "        img = stamp_dots(cells, SIZE)",
        "        hud(img, t=n / fps, dots=cells.size // 3)",
        "        panel(n / fps, SOURCE, fps)",
        "        encoder.write(img)",
        "        progress(n, total)   # never a blind wait",
        "    mux_audio(src, out)      # original sound back",
        "    return out",
        "",
        "if __name__ == \"__main__\":",
        "    convert(\"video.mp4\", \"reel.mp4\")",
        "    # 40,320 dots. one memory, kept.",
    };

    // ---------------- Conversion ----------------
    private void startConvert() {
        if (videoUri == null) { toast("Pehle video chuno bhai"); return; }
        if (working) return;
        working = true; cancelled = false; resultUri = null;
        final Settings s = settings();
        progress.setVisibility(View.VISIBLE); progress.setProgress(0);
        cancelBtn.setVisibility(View.VISIBLE); convertBtn.setEnabled(false);
        playBtn.setVisibility(View.GONE); shareBtn.setVisibility(View.GONE);
        statusText.setText("Convert shuru…");
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(new Runnable() { public void run() {
            String err = null; boolean audioOk = false;
            try {
                File vOnly = new File(getCacheDir(), "grid-video-only.mp4");
                File fin = new File(getCacheDir(), "grid-final.mp4");
                encodeVideo(s, vOnly);
                if (cancelled) throw new Exception("cancelled");
                uiStatus("Audio jod raha hu…");
                try { audioOk = remuxWithAudio(s, vOnly, fin); } catch (Exception e) { audioOk = false; }
                File use = audioOk && fin.length() > 1000 ? fin : vOnly;
                uiStatus("Gallery me save kar raha hu…");
                resultUri = saveToGallery(use);
            } catch (Exception e) { err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String ferr = err; final boolean fa = audioOk;
            runOnUiThread(new Runnable() { public void run() {
                working = false; cancelBtn.setVisibility(View.GONE); convertBtn.setEnabled(true);
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (ferr != null) {
                    progress.setVisibility(View.GONE);
                    statusText.setText("cancelled".equals(ferr) ? "Cancel kar diya." : "Fail ho gaya: " + ferr
                        + "\nChhoti clip / 720p / 24 fps try karo. Screenshot bhej dena agar phir aaye.");
                    progressText.setText("");
                } else {
                    progress.setProgress(1000);
                    progressText.setText("100% ✓");
                    statusText.setText("✓ Ho gaya! Gallery → Movies/GridVideo me save hai."
                        + (fa ? " Audio bhi saath hai." : " (Is clip ka audio jod nahi paya, video silent hai.)"));
                    playBtn.setVisibility(View.VISIBLE); shareBtn.setVisibility(View.VISIBLE);
                }
            }});
        }}).start();
    }
    private void uiStatus(final String s) { runOnUiThread(new Runnable() { public void run() { statusText.setText(s); }}); }

    private void encodeVideo(Settings s, File outFile) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(this, videoUri, null);
        int track = -1; MediaFormat inFmt = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat f = ex.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("video/")) { track = i; inFmt = f; break; }
        }
        if (track < 0) throw new Exception("video track nahi mila");
        ex.selectTrack(track);
        int rotation = inFmt.containsKey(MediaFormat.KEY_ROTATION) ? inFmt.getInteger(MediaFormat.KEY_ROTATION) : srcRot;
        ex.seekTo(s.startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

        inFmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        MediaCodec dec = MediaCodec.createDecoderByType(inFmt.getString(MediaFormat.KEY_MIME));
        dec.configure(inFmt, null, null, 0); dec.start();

        MediaFormat of = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, s.W, s.H);
        of.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        of.setInteger(MediaFormat.KEY_BIT_RATE, s.W > 720 ? 12000000 : 7000000);
        of.setInteger(MediaFormat.KEY_FRAME_RATE, s.fps);
        of.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        enc.configure(of, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); enc.start();
        MediaMuxer mux = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        EncoderSink sink = new EncoderSink(enc, mux);
        Renderer renderer = new Renderer(s);
        int[] pixels = new int[s.W * s.H];

        long interval = 1000000L / s.fps;
        long next = s.startUs;
        int totalFrames = Math.max(1, (int) ((s.endUs - s.startUs) / interval));
        int frameIdx = 0;
        long t0 = System.currentTimeMillis();
        boolean inputDone = false, outputDone = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        try {
            while (!outputDone && !cancelled) {
                if (!inputDone) {
                    int in = dec.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        ByteBuffer buf = dec.getInputBuffer(in);
                        int n = ex.readSampleData(buf, 0);
                        if (n < 0 || ex.getSampleTime() > s.endUs + 500000) {
                            dec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            dec.queueInputBuffer(in, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int out = dec.dequeueOutputBuffer(info, 5000);
                if (out >= 0) {
                    long pts = info.presentationTimeUs;
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                    if (info.size > 0 && pts >= s.startUs - interval && pts <= s.endUs && !cancelled) {
                        if (pts + interval / 2 >= next) {
                            Image img = dec.getOutputImage(out);
                            if (img != null) {
                                int[] cells = cellsFromImage(img, s, rotation);
                                while (next <= pts + interval / 2 && next < s.endUs && !cancelled) {
                                    Bitmap bmp = renderer.render(cells, (next - s.startUs) / 1000000.0, frameIdx);
                                    bmp.getPixels(pixels, 0, s.W, 0, 0, s.W, s.H);
                                    sink.feed(pixels, s, frameIdx * interval);
                                    frameIdx++; next += interval;
                                    if (frameIdx % 3 == 0) reportProgress(frameIdx, totalFrames, t0);
                                }
                            }
                        }
                    }
                    dec.releaseOutputBuffer(out, false);
                    if (pts > s.endUs) outputDone = true;
                } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    // decoder format known; Image carries real geometry
                }
            }
            if (frameIdx == 0 && !cancelled) throw new Exception("ek bhi frame decode nahi hua (codec support?)");
            sink.finish();
        } finally {
            try { dec.stop(); dec.release(); } catch (Exception ignored) {}
            try { sink.close(); } catch (Exception ignored) {}
            ex.release();
        }
        reportProgress(totalFrames, totalFrames, t0);
    }

    private void reportProgress(final int done, final int total, final long t0) {
        final int pct = Math.min(100, done * 100 / Math.max(1, total));
        long elapsed = (System.currentTimeMillis() - t0) / 1000;
        final long eta = done > 0 ? elapsed * Math.max(0, total - done) / done : 0;
        final long el = elapsed;
        runOnUiThread(new Runnable() { public void run() {
            progress.setProgress(pct * 10);
            progressText.setText(String.format(Locale.US, "%d%%  ·  frame %d/%d  ·  %ds ho gaye  ·  ~%ds bache",
                pct, Math.min(done, total), total, el, eta));
        }});
    }

    static int[] cellsFromImage(Image img, Settings s, int rotation) {
        Rect crop = img.getCropRect();
        int sw = crop.width(), sh = crop.height();
        boolean swap = rotation == 90 || rotation == 270;
        int dw = swap ? sh : sw, dh = swap ? sw : sh;
        float want = (float) s.W / s.gridH, have = (float) dw / dh;
        float cw = dw, ch = dh, ox = 0, oy = 0;
        if (have > want) { cw = dh * want; ox = (dw - cw) / 2; } else { ch = dw / want; oy = (dh - ch) / 2; }
        Image.Plane[] pl = img.getPlanes();
        int[] cells = new int[s.cols * s.rows];
        for (int gy = 0; gy < s.rows; gy++) for (int gx = 0; gx < s.cols; gx++) {
            long R = 0, G = 0, B = 0; int cnt = 0;
            for (int j = 0; j < 3; j++) for (int i = 0; i < 3; i++) {
                int dx = (int) (ox + (gx + (i + 0.5f) / 3f) * cw / s.cols);
                int dy = (int) (oy + (gy + (j + 0.5f) / 3f) * ch / s.rows);
                dx = Math.max(0, Math.min(dw - 1, dx)); dy = Math.max(0, Math.min(dh - 1, dy));
                int sx, sy;
                if (rotation == 90) { sx = dy; sy = sh - 1 - dx; }
                else if (rotation == 180) { sx = sw - 1 - dx; sy = sh - 1 - dy; }
                else if (rotation == 270) { sx = sw - 1 - dy; sy = dx; }
                else { sx = dx; sy = dy; }
                sx = Math.max(0, Math.min(sw - 1, sx)) + crop.left;
                sy = Math.max(0, Math.min(sh - 1, sy)) + crop.top;
                int yv = planeAt(pl[0], sx, sy);
                int uv = planeAt(pl[1], sx / 2, sy / 2);
                int vv = planeAt(pl[2], sx / 2, sy / 2);
                int y1 = (int) (1.164f * Math.max(0, yv - 16));
                R += clamp((int) (y1 + 1.596f * (vv - 128)));
                G += clamp((int) (y1 - 0.813f * (vv - 128) - 0.391f * (uv - 128)));
                B += clamp((int) (y1 + 2.018f * (uv - 128)));
                cnt++;
            }
            cells[gy * s.cols + gx] = grade(Color.rgb((int)(R/cnt), (int)(G/cnt), (int)(B/cnt)), s.palette);
        }
        return cells;
    }
    static int planeAt(Image.Plane p, int x, int y) {
        ByteBuffer b = p.getBuffer();
        int idx = y * p.getRowStride() + x * p.getPixelStride();
        if (idx < 0 || idx >= b.capacity()) return 128;
        return b.get(idx) & 0xFF;
    }

    static class EncoderSink {
        final MediaCodec enc; final MediaMuxer mux;
        int muxTrack = -1; boolean started = false;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        EncoderSink(MediaCodec e, MediaMuxer m) { enc = e; mux = m; }
        void feed(int[] pixels, Settings s, long ptsUs) {
            int in;
            while ((in = enc.dequeueInputBuffer(10000)) < 0) drain(false);
            Image img = enc.getInputImage(in);
            if (img != null) fillYuv(img, pixels, s.W, s.H);
            // Image input: offset/size are ignored by the codec
            enc.queueInputBuffer(in, 0, 0, ptsUs, 0);
            drain(false);
        }
        void finish() {
            int in;
            while ((in = enc.dequeueInputBuffer(10000)) < 0) drain(false);
            enc.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            drain(true);
        }
        void drain(boolean eos) {
            int stalls = 0;
            while (true) {
                int out = enc.dequeueOutputBuffer(info, eos ? 10000 : 0);
                if (out == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!eos || ++stalls > 300) return; else continue;
                }
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!started) { muxTrack = mux.addTrack(enc.getOutputFormat()); mux.start(); started = true; }
                    continue;
                }
                if (out < 0) continue;
                ByteBuffer buf = enc.getOutputBuffer(out);
                if (buf != null && info.size > 0 && started
                        && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    buf.position(info.offset); buf.limit(info.offset + info.size);
                    mux.writeSampleData(muxTrack, buf, info);
                }
                boolean done = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                enc.releaseOutputBuffer(out, false);
                if (done) return;
                if (!eos) {
                    // keep draining what is ready
                    continue;
                }
            }
        }
        void close() {
            try { enc.stop(); enc.release(); } catch (Exception ignored) {}
            try { if (started) mux.stop(); } catch (Exception ignored) {}
            try { mux.release(); } catch (Exception ignored) {}
        }
    }

    static void fillYuv(Image img, int[] px, int W, int H) {
        Image.Plane[] pl = img.getPlanes();
        ByteBuffer yb = pl[0].getBuffer(), ub = pl[1].getBuffer(), vb = pl[2].getBuffer();
        int yRow = pl[0].getRowStride(), yPix = pl[0].getPixelStride();
        int uRow = pl[1].getRowStride(), uPix = pl[1].getPixelStride();
        int vRow = pl[2].getRowStride(), vPix = pl[2].getPixelStride();
        Rect crop = img.getCropRect();
        for (int y = 0; y < H; y++) {
            int rowOff = y * W, yOff = (y + crop.top) * yRow + crop.left * yPix;
            for (int x = 0; x < W; x++) {
                int c = px[rowOff + x];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int yv = 16 + ((65 * r + 129 * g + 25 * b) >> 8);
                yb.put(yOff + x * yPix, (byte) clamp(yv));
            }
            if ((y & 1) == 0) {
                int cy = y / 2 + crop.top / 2;
                for (int x = 0; x < W; x += 2) {
                    int c = px[rowOff + x];
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    int uv = 128 + ((-38 * r - 74 * g + 112 * b) >> 8);
                    int vv = 128 + ((112 * r - 94 * g - 18 * b) >> 8);
                    ub.put(cy * uRow + (x/2 + crop.left/2) * uPix, (byte) clamp(uv));
                    vb.put(cy * vRow + (x/2 + crop.left/2) * vPix, (byte) clamp(vv));
                }
            }
        }
    }

    private boolean remuxWithAudio(Settings s, File videoFile, File outFile) throws Exception {
        MediaExtractor vex = new MediaExtractor(); vex.setDataSource(videoFile.getAbsolutePath());
        MediaExtractor aex = new MediaExtractor(); aex.setDataSource(this, videoUri, null);
        int vt = -1, at = -1; MediaFormat vf = null, af = null;
        for (int i = 0; i < vex.getTrackCount(); i++) {
            String m = vex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("video/")) { vt = i; vf = vex.getTrackFormat(i); break; }
        }
        for (int i = 0; i < aex.getTrackCount(); i++) {
            String m = aex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("audio/")) { at = i; af = aex.getTrackFormat(i); break; }
        }
        if (vt < 0 || at < 0) { vex.release(); aex.release(); return false; }
        vex.selectTrack(vt); aex.selectTrack(at);
        aex.seekTo(s.startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        MediaMuxer mux = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int vOut, aOut;
        try { vOut = mux.addTrack(vf); aOut = mux.addTrack(af); }
        catch (Exception e) { mux.release(); vex.release(); aex.release(); return false; }
        mux.start();
        ByteBuffer buf = ByteBuffer.allocate(2 * 1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean vDone = false, aDone = false;
        long lastA = -1;
        try {
            while (!vDone || !aDone) {
                long vTime = vDone ? Long.MAX_VALUE : vex.getSampleTime();
                long aTime = aDone ? Long.MAX_VALUE : aex.getSampleTime() - s.startUs;
                if (!vDone && vTime < 0) { vDone = true; continue; }
                if (!aDone && aex.getSampleTime() < 0) { aDone = true; continue; }
                if (vTime <= aTime && !vDone) {
                    buf.clear();
                    int n = vex.readSampleData(buf, 0);
                    if (n < 0) { vDone = true; continue; }
                    info.offset = 0; info.size = n; info.presentationTimeUs = vex.getSampleTime();
                    info.flags = (vex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    mux.writeSampleData(vOut, buf, info); vex.advance();
                } else if (!aDone) {
                    long t = aex.getSampleTime();
                    if (t > s.endUs) { aDone = true; continue; }
                    buf.clear();
                    int n = aex.readSampleData(buf, 0);
                    if (n < 0) { aDone = true; continue; }
                    long pts = Math.max(0, t - s.startUs);
                    if (t >= s.startUs - 30000 && pts > lastA) {
                        info.offset = 0; info.size = n; info.presentationTimeUs = pts;
                        info.flags = (aex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                            ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                        mux.writeSampleData(aOut, buf, info); lastA = pts;
                    }
                    aex.advance();
                }
            }
        } finally {
            try { mux.stop(); } catch (Exception ignored) {}
            mux.release(); vex.release(); aex.release();
        }
        return outFile.length() > 1000;
    }

    private Uri saveToGallery(File f) throws Exception {
        String name = "GridVideo_" + System.currentTimeMillis() + ".mp4";
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/GridVideo");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new Exception("gallery me jagah nahi mili");
        OutputStream os = getContentResolver().openOutputStream(uri);
        FileInputStream in = new FileInputStream(f);
        byte[] b = new byte[65536]; int n;
        while ((n = in.read(b)) > 0) os.write(b, 0, n);
        in.close(); os.close();
        v.clear(); v.put(MediaStore.Video.Media.IS_PENDING, 0);
        getContentResolver().update(uri, v, null, null);
        return uri;
    }
}
