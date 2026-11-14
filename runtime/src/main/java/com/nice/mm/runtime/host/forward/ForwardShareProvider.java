package com.nice.mm.runtime.host.forward;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/** Host-only upload; external readers require an explicit Android read URI grant. */
public final class ForwardShareProvider extends ContentProvider {
    public static final String AUTHORITY = "com.nice.mm.forward.share";
    public static final Uri ROOT = Uri.parse("content://" + AUTHORITY);
    private ForwardShareFiles files;
    @Override public boolean onCreate() {
        files = new ForwardShareFiles(new File(Objects.requireNonNull(getContext()).getNoBackupFilesDir(), "forward-share"), System::currentTimeMillis,
                token -> Objects.requireNonNull(getContext()).revokeUriPermission(
                        ROOT.buildUpon().appendPath(token).build(), Intent.FLAG_GRANT_READ_URI_PERMISSION));
        return true;
    }
    private void writer() {
        if (Binder.getCallingUid() == android.os.Process.myUid()) return;
        String[] packages = Objects.requireNonNull(getContext()).getPackageManager().getPackagesForUid(Binder.getCallingUid());
        if (packages == null || packages.length != 1 || !"com.tencent.mm".equals(packages[0])) throw new SecurityException("Share writer denied");
    }
    private String token(Uri uri) throws FileNotFoundException {
        List<String> parts = uri.getPathSegments();
        if (!AUTHORITY.equals(uri.getAuthority()) || parts.size() != 1) throw new FileNotFoundException("Share URI invalid");
        return parts.get(0);
    }
    private void reader(Uri uri) {
        Context context = Objects.requireNonNull(getContext());
        if (Binder.getCallingUid() == android.os.Process.myUid()) return;
        if (context.checkCallingUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) != PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Share read grant required");
    }
    @Override public Bundle call(String method, String arg, Bundle extras) {
        writer();
        Bundle result = new Bundle();
        try {
            switch (method) {
                case "stage":
                    if (extras == null) throw new IllegalArgumentException("Share metadata required");
                    String value = files.stage(extras.getLong("bytes"), extras.getString("extension"));
                    result.putString("token", value);
                    result.putString("uri", ROOT.buildUpon().appendPath(value).build().toString());
                    break;
                case "commit":
                    files.commit(arg);
                    Objects.requireNonNull(getContext()).grantUriPermission("com.tencent.mm",
                            ROOT.buildUpon().appendPath(arg).build(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    break;
                case "abort": files.abort(arg); break;
                default: throw new IllegalArgumentException("Unsupported share call");
            }
            result.putBoolean("ok", true);
        } catch (IOException failure) { result.putBoolean("ok", false); }
        return result;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        try {
            String value = token(uri);
            if ("w".equals(mode)) {
                writer();
                return ParcelFileDescriptor.open(files.writable(value), ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_TRUNCATE);
            }
            if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
            reader(uri);
            return ParcelFileDescriptor.open(files.readable(value), ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException failure) { throw new FileNotFoundException("Share unavailable"); }
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        reader(uri);
        try {
            String value = token(uri);
            File file = files.readable(value);
            String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
            if (columns.length > 16) throw new IllegalArgumentException("Share projection capacity");
            MatrixCursor result = new MatrixCursor(columns, 1);
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) row[i] = "forward." + files.extension(value);
                else if (OpenableColumns.SIZE.equals(columns[i])) row[i] = file.length();
            }
            result.addRow(row);
            return result;
        } catch (IOException failure) { return null; }
    }
    @Override public String getType(Uri uri) {
        try {
            String extension = files.extension(token(uri));
            String type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            return type == null ? "application/octet-stream" : type;
        } catch (IOException failure) { return null; }
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}