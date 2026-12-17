package com.moonskull.mua;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Serve o arquivo da ROM via content:// para o emulador escolhido.
 * Desde o Android 7 n\u00E3o d\u00E1 para passar file:// direto entre apps,
 * ent\u00E3o o launcher exp\u00F5e a ROM por este provider (somente leitura).
 */
public class GameFileProvider extends ContentProvider {

    public static String authority(Context ctx) {
        return ctx.getPackageName() + ".fileprovider";
    }

    /** Uri do arquivo da ROM (o path \u00E9 s\u00F3 cosm\u00E9tico; o provider serve a ROM atual). */
    public static Uri uriFor(Context ctx, File file) {
        return Uri.parse("content://" + authority(ctx) + "/" + Uri.encode(file.getName()));
    }

    private File romFile() {
        Context ctx = getContext();
        return ctx != null ? MainActivity.resolveRom(ctx) : null;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = romFile();
        if (f == null || !f.exists()) throw new FileNotFoundException("ROM n\u00E3o encontrada");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File f = romFile();
        MatrixCursor c = new MatrixCursor(
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        if (f != null && f.exists()) {
            c.addRow(new Object[]{f.getName(), f.length()});
        }
        return c;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
