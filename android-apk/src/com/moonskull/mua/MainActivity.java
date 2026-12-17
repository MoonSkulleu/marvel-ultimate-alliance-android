package com.moonskull.mua;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Launcher for the Marvel: Ultimate Alliance (PS2) ROM on Android.
 *
 * The app does NOT contain the game: it imports a user-provided ROM
 * (a .iso, or a .zip containing it) and only lets an unmodified dump of
 * the original disc play, verified against a known SHA-1.
 *
 * Variant "launcher": the game itself runs in an installed PS2 emulator.
 */
public class MainActivity extends Activity {

    static final int REQ_IMPORT = 100;
    static final int REQ_MANAGE = 101;
    static final int REQ_READ_PERM = 102;

    /** Files smaller than this are not a PS2 ROM. */
    static final long MIN_ROM_BYTES = 500L * 1024L * 1024L;
    static final String PREFS = "mua";

    /**
     * Known-good SHA-1 of the original game disc dump
     * (Redump: Marvel: Ultimate Alliance, USA, SLUS-21374,
     * size 2948825088, MD5 0fb65e2c3118026d76ab290cc05bc6a4).
     * Only files matching this hash are allowed to run.
     */
    static final String KNOWN_SHA1 = "627f726a19c651f12217aec3fa8c6ebca7427a7f";

    TextView statusView;
    TextView progressLabel;
    ProgressBar progressBar;
    Button importBtn, scanBtn, playBtn, removeBtn;
    boolean copying = false;
    boolean verifying = false;
    boolean pendingScan = false;

    /** SHA-1 of the last file checked (for the error dialog). */
    volatile String lastSha1 = null;

    /** Progress callback used while hashing/copying. */
    interface Progress {
        void on(long done, long total);
    }

    /** Result of a verification run. */
    static class Prepared {
        final File file;
        final String sha1;
        final boolean ok;

        Prepared(File file, String sha1, boolean ok) {
            this.file = file;
            this.sha1 = sha1;
            this.ok = ok;
        }
    }

    // ----------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        if (pendingScan && hasScanAccess()) {
            pendingScan = false;
            doScan();
        }
    }

    boolean busy() {
        return copying || verifying;
    }

    void ui(Runnable r) {
        runOnUiThread(r);
    }

    // ------------------------------------------------------------ UI

    void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(0x10, 0x10, 0x14));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(30), dp(20), dp(30));
        scroll.addView(root);
        setContentView(scroll);

        // Cover-art banner at the top of the home screen
        ImageView coverView = new ImageView(this);
        coverView.setAdjustViewBounds(false);
        coverView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        coverView.setPadding(0, 0, 0, dp(4));
        root.addView(coverView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(240)));
        try (InputStream is = getAssets().open("cover.webp")) {
            android.graphics.Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) {
                coverView.setImageBitmap(bmp);
            } else {
                coverView.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            coverView.setVisibility(View.GONE);
        }

        TextView title = new TextView(this);
        title.setText("MARVEL\nULTIMATE ALLIANCE");
        title.setTextColor(Color.rgb(0xE6, 0x25, 0x35));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title, match());

        TextView sub = new TextView(this);
        sub.setText("ROM launcher \u2022 PS2 on Android");
        sub.setTextColor(Color.rgb(0x9A, 0xA0, 0xAE));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = spaced(6);
        subLp.bottomMargin = dp(18);
        root.addView(sub, subLp);

        statusView = new TextView(this);
        statusView.setTextColor(Color.rgb(0xFF, 0x6B, 0x6B));
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        statusView.setPadding(dp(16), dp(14), dp(16), dp(14));
        statusView.setBackground(bg(Color.rgb(0x1B, 0x1D, 0x24), 14, Color.rgb(0x2E, 0x32, 0x3E)));
        root.addView(statusView, spaced(14));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, spaced(12));

        progressLabel = new TextView(this);
        progressLabel.setTextColor(Color.rgb(0x9A, 0xA0, 0xAE));
        progressLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressLabel.setVisibility(View.GONE);
        root.addView(progressLabel, spaced(6));

        importBtn = makeButton("Import ROM (file or .zip)", Color.rgb(0xE6, 0x25, 0x35), Color.WHITE, 0);
        importBtn.setOnClickListener(v -> openImport());
        root.addView(importBtn, spaced(16));

        scanBtn = makeButton("Search device", Color.rgb(0x26, 0x29, 0x32), Color.rgb(0xEC, 0xEC, 0xF1), 0);
        scanBtn.setOnClickListener(v -> ensureScanAccess());
        root.addView(scanBtn, spaced(10));

        playBtn = makeButton("\u25B6  PLAY", Color.rgb(0x14, 0x2A, 0x1C), Color.rgb(0x3D, 0xDC, 0x84), Color.rgb(0x2A, 0x5C, 0x3C));
        playBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        playBtn.setOnClickListener(v -> launchGame());
        root.addView(playBtn, spaced(10));

        removeBtn = makeButton("Remove ROM", Color.rgb(0x17, 0x19, 0x20), Color.rgb(0x9A, 0xA0, 0xAE), Color.rgb(0x3A, 0x3F, 0x4B));
        removeBtn.setOnClickListener(v -> confirmRemove());
        root.addView(removeBtn, spaced(10));

        TextView footer = new TextView(this);
        footer.setText("Created by MoonSkulleu with OpenCode \u00B7 MiMo model");
        footer.setTextColor(Color.rgb(0x6A, 0x70, 0x7E));
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        footer.setGravity(Gravity.CENTER);
        root.addView(footer, spaced(26));
    }

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    LinearLayout.LayoutParams spaced(int topMargin) {
        LinearLayout.LayoutParams lp = match();
        lp.topMargin = dp(topMargin);
        return lp;
    }

    GradientDrawable bg(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    Button makeButton(String text, int bgColor, int textColor, int stroke) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setBackground(bg(bgColor, 12, stroke));
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        return b;
    }

    // ------------------------------------------------------- status/ROM

    void refreshStatus() {
        File rom = resolveRom(this);
        if (rom == null) {
            statusView.setText("No ROM imported yet.\nImport a .iso (or a .zip containing it).");
            statusView.setTextColor(Color.rgb(0xFF, 0x6B, 0x6B));
            playBtn.setEnabled(false);
            playBtn.setAlpha(0.45f);
            return;
        }

        boolean verified = isCachedVerified(rom);
        String head = verified
                ? "Original ROM verified \u2713"
                : "ROM found \u2014 not checked yet";
        String detail = rom.getName() + " \u00B7 " + fmtSize(rom.length());
        String note = verified
                ? "SHA-1 matches the original disc (SLUS-21374)"
                : "It will be verified when you press PLAY";

        statusView.setText(head + "\n" + detail + "\n" + note);
        statusView.setTextColor(verified
                ? Color.rgb(0x3D, 0xDC, 0x84)
                : Color.rgb(0xFF, 0xB0, 0x20));

        playBtn.setEnabled(!busy());
        playBtn.setAlpha(busy() ? 0.45f : 1f);
    }

    /** Resolves the current ROM: external reference, copy in the app folder or auto-search. */
    static File resolveRom(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        String path = sp.getString("rom_path", null);
        if (path != null) {
            File f = new File(path);
            if (f.isFile() && f.length() >= MIN_ROM_BYTES) return f;
        }

        String name = sp.getString("rom_name", null);
        File dir = extDir(ctx);
        if (name != null) {
            File f = new File(dir, name);
            if (f.isFile()) return f;
        }

        // The user may have dropped the file into the app folder from a computer.
        File[] list = dir.listFiles();
        if (list != null) {
            File fallback = null;
            for (File f : list) {
                if (f.isFile() && f.length() >= MIN_ROM_BYTES && hasGameExt(f.getName())) {
                    if (isMarvel(f.getName())) return f;
                    if (fallback == null) fallback = f;
                }
            }
            if (fallback != null) return fallback;
        }
        return null;
    }

    static File extDir(Context ctx) {
        File d = ctx.getExternalFilesDir(null);
        return d != null ? d : ctx.getFilesDir();
    }

    static boolean hasGameExt(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.endsWith(".iso") || l.endsWith(".bin") || l.endsWith(".chd")
                || l.endsWith(".cso") || l.endsWith(".img") || l.endsWith(".zip");
    }

    static boolean isZipName(String n) {
        return n != null && n.toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    static boolean isMarvel(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.contains("marvel") || l.contains("ultimate") || l.contains("alliance");
    }

    /** Last path segment of a (possibly zipped) entry path. */
    static String baseName(String p) {
        int i = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'));
        return i >= 0 ? p.substring(i + 1) : p;
    }

    static String fmtSize(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.0f MB", bytes / (1024.0 * 1024.0));
        }
        return bytes + " B";
    }

    void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }

    // ================================================ verification

    static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) {
            sb.append(Character.forDigit((x >> 4) & 0xF, 16));
            sb.append(Character.forDigit(x & 0xF, 16));
        }
        return sb.toString();
    }

    /** SHA-1 of a whole file, publishing progress every ~16 MB. */
    String sha1Hex(File f, Progress cb) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] buf = new byte[8 * 1024 * 1024];
        long total = 0, lastPub = 0;
        long size = f.length();
        try (FileInputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
                total += n;
                if (cb != null && total - lastPub >= 16L * 1024L * 1024L) {
                    lastPub = total;
                    final long d = total;
                    cb.on(d, size);
                }
            }
        }
        return toHex(md.digest());
    }

    String cacheKey(File f) {
        return f.getAbsolutePath() + "|" + f.length() + "|" + f.lastModified();
    }

    boolean isCachedVerified(File f) {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        return cacheKey(f).equals(sp.getString("verified", null));
    }

    void markVerified(File f) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("verified", cacheKey(f)).apply();
    }

    void clearVerified() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("verified").apply();
    }

    /**
     * Makes a file ready to play: extracts it out of a .zip when needed and
     * checks the SHA-1 against the original disc. Returns the playable file
     * (null when the file is not the original ROM).
     */
    Prepared prepare(File f) {
        lastSha1 = null;
        try {
            if (isZipName(f.getName())) {
                ui(() -> showProgress("Opening archive\u2026"));
                File out = extractZipToFile(f);
                if (out == null) return new Prepared(null, null, false);
                f = out;
            }

            if (f.length() < MIN_ROM_BYTES) return new Prepared(null, null, false);
            if (isCachedVerified(f)) return new Prepared(f, KNOWN_SHA1, true);

            ui(() -> showProgress("Verifying original ROM\u2026"));
            String hex = sha1Hex(f, (d, t) -> ui(() -> publishProgress(d, t, "Verifying")));
            lastSha1 = hex;

            if (!KNOWN_SHA1.equalsIgnoreCase(hex)) return new Prepared(f, hex, false);
            markVerified(f);
            return new Prepared(f, hex, true);
        } catch (Exception e) {
            lastSha1 = null;
            return new Prepared(null, null, false);
        }
    }

    // ------------------------------------------------- import (file)

    void openImport() {
        if (busy()) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (ActivityNotFoundException e) {
            toast("Could not open the file picker");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importUri(data.getData());
        }
    }

    void importUri(Uri uri) {
        if (busy()) return;
        copying = true;
        setBusy(true);
        ui(() -> showProgress("Opening file\u2026"));

        new Thread(() -> {
            File dest = null;
            String err = null;
            try {
                String name = queryName(uri);
                long expected = querySize(uri);
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new IOException("could not open the file");

                if (isZipName(name)) {
                    // Pull the image straight out of the archive; the .zip is never kept.
                    ZipInputStream zin = new ZipInputStream(in);
                    ZipEntry pick = null;
                    ZipEntry e;
                    while ((e = zin.getNextEntry()) != null) {
                        if (e.isDirectory()) {
                            zin.closeEntry();
                            continue;
                        }
                        String base = baseName(e.getName());
                        long sz = e.getSize();
                        if (hasGameExt(base) && (sz < 0 || sz >= MIN_ROM_BYTES)) {
                            pick = e;
                            break;
                        }
                        zin.closeEntry();
                    }
                    if (pick == null) {
                        zin.close();
                        throw new IOException("no game image found inside the .zip");
                    }
                    name = baseName(pick.getName());
                    expected = pick.getSize();
                    final String entryName = name;
                    dest = new File(extDir(MainActivity.this), sanitize(name));
                    if (dest.exists() && !dest.delete()) {
                        throw new IOException("couldn't replace " + name);
                    }
                    ui(() -> showProgress("Extracting " + entryName + "\u2026"));
                    copyStream(zin, dest, "Extracting", expected);
                    zin.close();
                } else {
                    dest = new File(extDir(MainActivity.this), sanitize(name));
                    if (dest.exists() && !dest.delete()) {
                        throw new IOException("couldn't replace " + name);
                    }
                    ui(() -> showProgress("Copying\u2026"));
                    copyStream(in, dest, "Copying", expected);
                    in.close();
                }

                if (dest == null || dest.length() < MIN_ROM_BYTES) {
                    if (dest != null) dest.delete();
                    throw new IOException("file too small \u2014 doesn't look like a PS2 ROM");
                }

                // --- only the original disc dump is accepted ---
                ui(() -> showProgress("Verifying original ROM\u2026"));
                String hex = sha1Hex(dest, (d, t) -> ui(() -> publishProgress(d, t, "Verifying")));
                lastSha1 = hex;

                if (!KNOWN_SHA1.equalsIgnoreCase(hex)) {
                    final String got = hex;
                    dest.delete();
                    ui(() -> {
                        copying = false;
                        setBusy(false);
                        hideProgress();
                        clearVerified();
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .remove("rom_path").remove("rom_name").apply();
                        refreshStatus();
                        showBadRom(null, got, true);
                    });
                    return;
                }

                markVerified(dest);
                final String fname = dest.getName();
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .remove("rom_path").putString("rom_name", fname).apply();

                ui(() -> {
                    copying = false;
                    setBusy(false);
                    hideProgress();
                    refreshStatus();
                    toast("ROM verified \u2713 original disc dump");
                });
            } catch (final Exception e) {
                if (dest != null && dest.exists() && dest.length() < MIN_ROM_BYTES) dest.delete();
                err = e.getMessage();
                final String msg = err != null ? err : "unknown error";
                ui(() -> {
                    copying = false;
                    setBusy(false);
                    hideProgress();
                    refreshStatus();
                    toast("Import failed: " + msg);
                });
            }
        }, "import-rom").start();
    }

    /** Streams an InputStream into a file, publishing progress. */
    void copyStream(InputStream in, File dest, String verb, long expected) throws IOException {
        try (OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[1024 * 1024];
            long total = 0, lastPub = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total - lastPub >= 4L * 1024L * 1024L) {
                    lastPub = total;
                    final long d = total;
                    ui(() -> publishProgress(d, expected, verb));
                }
            }
        }
    }

    /** Extracts the best game image out of a .zip that is already a real file. */
    File extractZipToFile(File zip) {
        try (ZipFile zf = new ZipFile(zip)) {
            ZipEntry best = null;
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                if (!hasGameExt(baseName(e.getName()))) continue;
                if (best == null || e.getSize() > best.getSize()) best = e;
            }
            if (best == null) return null;

            final String base = baseName(best.getName());
            final File out = new File(extDir(this), sanitize(base));
            if (out.getCanonicalFile().equals(zip.getCanonicalFile())) return null;
            if (out.exists() && !out.delete()) throw new IOException("couldn't replace " + base);

            final long total = best.getSize();
            ui(() -> showProgress("Extracting " + base + "\u2026"));
            try (InputStream in = zf.getInputStream(best)) {
                copyStream(in, out, "Extracting", total);
            }
            if (out.length() < MIN_ROM_BYTES) {
                out.delete();
                return null;
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    String queryName(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = c.getString(idx);
                    if (n != null && !n.trim().isEmpty()) return sanitize(n);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "rom.iso";
    }

    String sanitize(String n) {
        n = n.replace('/', '_').replace('\\', '_').trim();
        return n.isEmpty() ? "rom.iso" : n;
    }

    long querySize(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0) return c.getLong(idx);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return -1;
    }

    // --------------------------------------------- search device

    boolean hasScanAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        if (Build.VERSION.SDK_INT >= 23) {
            return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    void ensureScanAccess() {
        if (busy()) return;
        if (hasScanAccess()) {
            doScan();
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("File access")
                    .setMessage("To find the ROM in the device folders, the app needs All files access \u2014 used only to locate the game.")
                    .setPositiveButton("Continue", (d, w) -> {
                        pendingScan = true;
                        try {
                            startActivityForResult(
                                    new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:" + getPackageName())),
                                    REQ_MANAGE);
                        } catch (Exception e) {
                            try {
                                startActivityForResult(
                                        new Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"),
                                        REQ_MANAGE);
                            } catch (Exception e2) {
                                toast("Open the app permissions in Android settings");
                            }
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_READ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_READ_PERM) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            doScan();
        } else {
            toast("Permission denied \u2014 cannot search files");
        }
    }

    void doScan() {
        File root = Environment.getExternalStorageDirectory();
        String[] dirs = {"", "/Download", "/PS2", "/ps2", "/Games", "/games",
                "/ROMs", "/ROMS", "/roms", "/Jogos", "/jogos"};
        List<File> found = new ArrayList<>();
        for (String d : dirs) {
            File dir = d.isEmpty() ? root : new File(root, d);
            File[] list = dir.listFiles();
            if (list == null) continue;
            for (File f : list) {
                if (f.isFile() && f.length() >= MIN_ROM_BYTES
                        && hasGameExt(f.getName()) && !found.contains(f)) {
                    found.add(f);
                }
            }
        }

        if (found.isEmpty()) {
            toast("No ROM found. Use \u201CImport ROM\u201D.");
            return;
        }

        Collections.sort(found, (a, b) -> {
            boolean ma = isMarvel(a.getName()), mb = isMarvel(b.getName());
            if (ma != mb) return ma ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        final List<File> results = found;
        final String[] items = new String[found.size()];
        for (int i = 0; i < found.size(); i++) {
            String tag = isZipName(found.get(i).getName()) ? " (zip \u2014 ROM inside)" : "";
            items[i] = found.get(i).getName() + tag + "\n" + fmtSize(found.get(i).length());
        }

        new AlertDialog.Builder(this)
                .setTitle("Choose the ROM found")
                .setItems(items, (d, which) -> adoptRom(results.get(which)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    void adoptRom(File f) {
        if (busy()) return;
        copying = true;
        setBusy(true);
        ui(() -> showProgress("Preparing\u2026"));

        new Thread(() -> {
            Prepared p = prepare(f);
            ui(() -> {
                copying = false;
                setBusy(false);
                hideProgress();

                if (!p.ok || p.file == null) {
                    refreshStatus();
                    showBadRom(f, lastSha1, false);
                    return;
                }

                SharedPreferences.Editor ed = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
                if (isInsideAppDir(p.file)) {
                    ed.remove("rom_path").putString("rom_name", p.file.getName());
                } else {
                    ed.remove("rom_name").putString("rom_path", p.file.getAbsolutePath());
                }
                ed.apply();
                refreshStatus();

                String msg = "ROM verified \u2713 " + p.file.getName();
                if (isZipName(f.getName())) msg += "\nExtracted from the .zip";
                toast(msg);
            });
        }, "adopt-rom").start();
    }

    // ---------------------------------------------------------- play

    void launchGame() {
        if (busy()) return;
        final File rom = resolveRom(this);
        if (rom == null) {
            toast("Import the ROM first");
            return;
        }

        // Fast path: already verified and not an archive.
        if (!isZipName(rom.getName()) && isCachedVerified(rom)) {
            doLaunch(rom);
            return;
        }

        verifying = true;
        setBusy(true);
        ui(() -> showProgress("Verifying original ROM\u2026"));

        new Thread(() -> {
            Prepared p = prepare(rom);
            ui(() -> {
                verifying = false;
                setBusy(false);
                hideProgress();
                refreshStatus();

                if (p.ok && p.file != null) {
                    doLaunch(p.file);
                } else {
                    showBadRom(p.file != null ? p.file : rom, lastSha1, false);
                }
            });
        }, "verify-rom").start();
    }

    void doLaunch(File rom) {
        Uri uri = GameFileProvider.uriFor(this, rom);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/octet-stream");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        if (getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) == null) {
            showNoEmulator(rom);
            return;
        }
        try {
            startActivity(Intent.createChooser(i, "Open game with"));
        } catch (ActivityNotFoundException e) {
            showNoEmulator(rom);
        }
    }

    /** Shown when the file is not an unmodified dump of the original disc. */
    void showBadRom(File rom, String actual, boolean fromImport) {
        StringBuilder msg = new StringBuilder();
        msg.append("This file is NOT the original Marvel: Ultimate Alliance (PS2) disc.\n\n");
        msg.append("Expected SHA-1:\n").append(KNOWN_SHA1).append("\n");
        if (actual != null) {
            msg.append("\nThis file:\n").append(actual).append("\n");
        }
        msg.append("\nOnly an unmodified dump of the original disc ")
                .append("(SLUS-21374, 2948825088 bytes) can be played.");
        if (fromImport) {
            msg.append("\n\nThe file was discarded.");
        }

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("ROM verification failed")
                .setMessage(msg.toString())
                .setNegativeButton("Close", null);

        if (rom != null && isInsideAppDir(rom)) {
            b.setNeutralButton("Delete this file", (d, w) -> {
                clearVerified();
                rom.delete();
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .remove("rom_path").remove("rom_name").apply();
                refreshStatus();
                toast("File removed");
            });
        }
        b.show();
    }

    void showNoEmulator(File rom) {
        new AlertDialog.Builder(this)
                .setTitle("No emulator found")
                .setMessage("This launcher opens the game in a PS2 emulator "
                        + "(Play!, NetherSX2 or similar). No app accepted the file.\n\n"
                        + "If you already have an emulator, pick the file manually inside it:\n"
                        + rom.getAbsolutePath())
                .setPositiveButton("Find emulator on Play Store", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/search?q=ps2+emulator&c=apps")));
                    } catch (Exception e) {
                        toast("Couldn't open the Play Store");
                    }
                })
                .setNeutralButton("Copy path", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("rom", rom.getAbsolutePath()));
                        toast("Path copied");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    // -------------------------------------------------------- remove

    void confirmRemove() {
        final File rom = resolveRom(this);
        if (rom == null) return;
        final boolean inApp = isInsideAppDir(rom);
        new AlertDialog.Builder(this)
                .setTitle("Remove ROM?")
                .setMessage(inApp
                        ? "The file inside the app folder will be deleted (" + fmtSize(rom.length()) + ")."
                        : "The reference will be removed. The original file stays on the device.")
                .setPositiveButton("Remove", (d, w) -> {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .remove("rom_path").remove("rom_name").apply();
                    clearVerified();
                    if (inApp && rom.exists()) rom.delete();
                    refreshStatus();
                    toast("ROM removed");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    boolean isInsideAppDir(File f) {
        return f.getParentFile() != null && f.getParentFile().equals(extDir(this));
    }

    // ------------------------------------------------------ progress

    void showProgress(String label) {
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setIndeterminate(true);
        progressLabel.setVisibility(View.VISIBLE);
        progressLabel.setText(label);
    }

    void publishProgress(long done, long total, String verb) {
        if (total > 0) {
            int pct = (int) Math.min(100, done * 100 / total);
            progressBar.setIndeterminate(false);
            progressBar.setProgress(pct);
            progressLabel.setText(verb + "\u2026 " + pct + "% (" + fmtSize(done)
                    + " of " + fmtSize(total) + ")");
        } else {
            progressLabel.setText(verb + "\u2026 " + fmtSize(done));
        }
    }

    void hideProgress() {
        progressBar.setVisibility(View.GONE);
        progressLabel.setVisibility(View.GONE);
    }

    void setBusy(boolean busy) {
        importBtn.setEnabled(!busy);
        scanBtn.setEnabled(!busy);
        removeBtn.setEnabled(!busy);
        importBtn.setAlpha(busy ? 0.45f : 1f);
        scanBtn.setAlpha(busy ? 0.45f : 1f);
        removeBtn.setAlpha(busy ? 0.45f : 1f);
        if (busy) {
            playBtn.setEnabled(false);
            playBtn.setAlpha(0.45f);
        }
    }
}
