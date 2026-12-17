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
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Launcher da ROM de Marvel: Ultimate Alliance (PS2) para Android.
 *
 * O app NÃO contém o jogo: ele importa uma ROM que o usuário fornece
 * (arquivo ou pasta) e a compartilha com um emulador de PS2 instalado
 * (Play!, NetherSX2, etc.) via content:// — variante "disparador".
 */
public class MainActivity extends Activity {

    static final int REQ_IMPORT = 100;
    static final int REQ_MANAGE = 101;
    static final int REQ_READ_PERM = 102;

    /** Arquivos menores que isso não são uma ROM de PS2. */
    static final long MIN_ROM_BYTES = 500L * 1024L * 1024L;
    static final String PREFS = "mua";

    TextView statusView;
    TextView progressLabel;
    ProgressBar progressBar;
    Button importBtn, scanBtn, playBtn, removeBtn;
    boolean copying = false;
    boolean pendingScan = false;

    // ----------------------------------------------------- ciclo de vida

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

        // Banner da capa no topo da tela inicial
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
        sub.setText("Launcher de ROM • PS2 no Android");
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

        importBtn = makeButton("Importar ROM (arquivo)", Color.rgb(0xE6, 0x25, 0x35), Color.WHITE, 0);
        importBtn.setOnClickListener(v -> openImport());
        root.addView(importBtn, spaced(16));

        scanBtn = makeButton("Procurar no celular", Color.rgb(0x26, 0x29, 0x32), Color.rgb(0xEC, 0xEC, 0xF1), 0);
        scanBtn.setOnClickListener(v -> ensureScanAccess());
        root.addView(scanBtn, spaced(10));

        playBtn = makeButton("\u25B6  JOGAR", Color.rgb(0x14, 0x2A, 0x1C), Color.rgb(0x3D, 0xDC, 0x84), Color.rgb(0x2A, 0x5C, 0x3C));
        playBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        playBtn.setOnClickListener(v -> launchGame());
        root.addView(playBtn, spaced(10));

        removeBtn = makeButton("Remover ROM", Color.rgb(0x17, 0x19, 0x20), Color.rgb(0x9A, 0xA0, 0xAE), Color.rgb(0x3A, 0x3F, 0x4B));
        removeBtn.setOnClickListener(v -> confirmRemove());
        root.addView(removeBtn, spaced(10));

        TextView imgLabel = new TextView(this);
        imgLabel.setText("LAYOUT DOS BOT\u00D5ES (PS2)");
        imgLabel.setTextColor(Color.rgb(0x9A, 0xA0, 0xAE));
        imgLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        imgLabel.setGravity(Gravity.CENTER);
        root.addView(imgLabel, spaced(26));

        ImageView buttonsView = new ImageView(this);
        buttonsView.setAdjustViewBounds(true);
        buttonsView.setMaxHeight(dp(420));
        buttonsView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        buttonsView.setPadding(dp(8), dp(8), dp(8), dp(8));
        root.addView(buttonsView, spaced(8));
        try (InputStream is = getAssets().open("buttons.jpg")) {
            android.graphics.Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) buttonsView.setImageBitmap(bmp);
            else buttonsView.setVisibility(View.GONE);
        } catch (Exception e) {
            buttonsView.setVisibility(View.GONE);
        }

        TextView footer = new TextView(this);
        footer.setText("Criado por MoonSkulleu com OpenCode \u00B7 Modelo MiMo");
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
        if (rom != null) {
            statusView.setText("ROM encontrada \u2713\n" + rom.getName() + " \u00B7 " + fmtSize(rom.length()));
            statusView.setTextColor(Color.rgb(0x3D, 0xDC, 0x84));
            playBtn.setEnabled(!copying);
            playBtn.setAlpha(copying ? 0.45f : 1f);
        } else {
            statusView.setText("Nenhuma ROM importada.\nImporte o .iso ou coloque o arquivo na pasta do app.");
            statusView.setTextColor(Color.rgb(0xFF, 0x6B, 0x6B));
            playBtn.setEnabled(false);
            playBtn.setAlpha(0.45f);
        }
    }

    /** Resolve a ROM atual: refer\u00EAncia externa, c\u00F3pia na pasta do app ou busca autom\u00E1tica. */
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

        // O usu\u00E1rio pode ter colocado o arquivo na pasta do app pelo computador.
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

    static boolean isMarvel(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.contains("marvel") || l.contains("ultimate") || l.contains("alliance");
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

    // ------------------------------------------------- importar (arquivo)

    void openImport() {
        if (copying) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (ActivityNotFoundException e) {
            toast("N\u00E3o foi poss\u00EDvel abrir o seletor de arquivos");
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
        if (copying) return;
        copying = true;
        setBusy(true);
        showProgress("Abrindo arquivo\u2026");

        new Thread(() -> {
            File dest = null;
            try {
                String name = queryName(uri);
                long size = querySize(uri);
                dest = new File(extDir(MainActivity.this), name);
                if (dest.exists() && !dest.delete()) {
                    throw new IOException("n\u00E3o consegui substituir " + name);
                }

                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new IOException("n\u00E3o abriu o arquivo");

                OutputStream out = new FileOutputStream(dest);
                byte[] buf = new byte[1024 * 1024];
                long total = 0, lastPub = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    total += n;
                    if (total - lastPub >= 4L * 1024L * 1024L) {
                        lastPub = total;
                        final long t = total;
                        runOnUiThread(() -> publishProgress(t, size));
                    }
                }
                out.close();
                in.close();

                if (dest.length() < MIN_ROM_BYTES) {
                    dest.delete();
                    throw new IOException("arquivo pequeno demais \u2014 n\u00E3o parece uma ROM de PS2");
                }

                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .remove("rom_path").putString("rom_name", name).apply();

                runOnUiThread(() -> {
                    copying = false;
                    setBusy(false);
                    hideProgress();
                    refreshStatus();
                    toast("ROM importada com sucesso!");
                });
            } catch (final Exception e) {
                if (dest != null && dest.exists() && dest.length() < MIN_ROM_BYTES) dest.delete();
                runOnUiThread(() -> {
                    copying = false;
                    setBusy(false);
                    hideProgress();
                    refreshStatus();
                    toast("Falha ao importar: " + e.getMessage());
                });
            }
        }, "import-rom").start();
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

    // --------------------------------------------- procurar no celular

    boolean hasScanAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        if (Build.VERSION.SDK_INT >= 23) {
            return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    void ensureScanAccess() {
        if (copying) return;
        if (hasScanAccess()) {
            doScan();
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("Acesso aos arquivos")
                    .setMessage("Para procurar a ROM nas pastas do celular, o app precisa de acesso total aos arquivos \u2014 usado apenas para localizar o jogo.")
                    .setPositiveButton("Continuar", (d, w) -> {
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
                                toast("Abra as permiss\u00F5es do app nas configura\u00E7\u00F5es do Android");
                            }
                        }
                    })
                    .setNegativeButton("Cancelar", null)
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
            toast("Sem permiss\u00E3o, n\u00E3o d\u00E1 para procurar arquivos");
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
            toast("Nenhuma ROM encontrada. Use \u201CImportar ROM\u201D.");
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
            items[i] = found.get(i).getName() + "\n" + fmtSize(found.get(i).length());
        }

        new AlertDialog.Builder(this)
                .setTitle("Escolha a ROM encontrada")
                .setItems(items, (d, which) -> adoptRom(results.get(which)))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    void adoptRom(File f) {
        File appDir = extDir(this);
        SharedPreferences.Editor ed = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        if (f.getParentFile() != null && f.getParentFile().equals(appDir)) {
            ed.remove("rom_path").putString("rom_name", f.getName());
        } else {
            ed.remove("rom_name").putString("rom_path", f.getAbsolutePath());
        }
        ed.apply();
        refreshStatus();

        String msg = "ROM selecionada: " + f.getName();
        if (f.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            msg += "\nAten\u00E7\u00E3o: alguns emuladores n\u00E3o abrem .zip";
        }
        toast(msg);
    }

    // ---------------------------------------------------------- jogar

    void launchGame() {
        File rom = resolveRom(this);
        if (rom == null) {
            toast("Importe a ROM primeiro");
            return;
        }
        Uri uri = GameFileProvider.uriFor(this, rom);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/octet-stream");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        if (getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) == null) {
            showNoEmulator(rom);
            return;
        }
        try {
            startActivity(Intent.createChooser(i, "Abrir jogo com"));
        } catch (ActivityNotFoundException e) {
            showNoEmulator(rom);
        }
    }

    void showNoEmulator(File rom) {
        new AlertDialog.Builder(this)
                .setTitle("Nenhum emulador encontrado")
                .setMessage("Este launcher abre o jogo em um emulador de PS2 "
                        + "(Play!, NetherSX2 ou similar). Nenhum app aceitou o arquivo.\n\n"
                        + "Se j\u00E1 tem um emulador, escolha o arquivo nele manualmente:\n"
                        + rom.getAbsolutePath())
                .setPositiveButton("Buscar emulador na Play Store", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/search?q=emulador+ps2&c=apps")));
                    } catch (Exception e) {
                        toast("N\u00E3o abriu a Play Store");
                    }
                })
                .setNeutralButton("Copiar caminho", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("rom", rom.getAbsolutePath()));
                        toast("Caminho copiado");
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    // -------------------------------------------------------- remover

    void confirmRemove() {
        final File rom = resolveRom(this);
        if (rom == null) return;
        final boolean inApp = isInsideAppDir(rom);
        new AlertDialog.Builder(this)
                .setTitle("Remover ROM?")
                .setMessage(inApp
                        ? "O arquivo dentro da pasta do app ser\u00E1 apagado (" + fmtSize(rom.length()) + ")."
                        : "A refer\u00EAncia ser\u00E1 removida. O arquivo original continua no celular.")
                .setPositiveButton("Remover", (d, w) -> {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .remove("rom_path").remove("rom_name").apply();
                    if (inApp && rom.exists()) rom.delete();
                    refreshStatus();
                    toast("ROM removida");
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    boolean isInsideAppDir(File f) {
        return f.getParentFile() != null && f.getParentFile().equals(extDir(this));
    }

    // ------------------------------------------------------ progresso

    void showProgress(String label) {
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setIndeterminate(true);
        progressLabel.setVisibility(View.VISIBLE);
        progressLabel.setText(label);
    }

    void publishProgress(long total, long size) {
        if (size > 0) {
            int pct = (int) Math.min(100, total * 100 / size);
            progressBar.setIndeterminate(false);
            progressBar.setProgress(pct);
            progressLabel.setText("Copiando\u2026 " + pct + "% (" + fmtSize(total)
                    + " de " + fmtSize(size) + ")");
        } else {
            progressLabel.setText("Copiando\u2026 " + fmtSize(total));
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
