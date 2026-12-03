package com.draxter.jarvishub;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Rende condivisibili (solo in lettura, solo su richiesta) i due file di esportazione. */
public class ShareProvider extends ContentProvider {

    public static final String AUTHORITY = "com.draxter.jarvishub.files";

    public static Uri uri(String name) { return Uri.parse("content://" + AUTHORITY + "/" + name); }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if ("jarvis_hub.json".equals(n)) return Export.jsonFile(getContext());
        if ("jarvis_hub.md".equals(n)) return Export.mdFile(getContext());
        throw new FileNotFoundException(n);
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && mode.contains("w")) throw new SecurityException("sola lettura");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File f = file(uri);
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        return n != null && n.endsWith(".md") ? "text/markdown" : "application/json";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
