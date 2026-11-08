package com.nice.mm.runtime.config;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import com.nice.mm.core.config.ConfigCodec;
import java.io.IOException;
import java.util.Objects;

/** Host reads configuration and submits bounded diagnostics; only Nice reads diagnostics. */
public final class ConfigProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context context = Objects.requireNonNull(getContext());
        boolean self = Binder.getCallingUid() == android.os.Process.myUid();
        if (!self) {
            String[] packages = context.getPackageManager().getPackagesForUid(Binder.getCallingUid());
            if (packages == null || packages.length != 1 || !"com.tencent.mm".equals(packages[0]))
                throw new SecurityException("Caller not allowed");
        }
        try {
            switch (method) {
                case "report":
                    if (self || extras == null) throw new SecurityException("Host report required");
                    new RuntimeDiagnostics(context).report(extras);
                    Bundle accepted = new Bundle(); accepted.putBoolean("ok", true); return accepted;
                case "clear-logs":
                    if (!self) throw new SecurityException("Private status");
                    new RuntimeDiagnostics(context).clearEvents();
                    Bundle cleared = new Bundle(); cleared.putBoolean("ok", true); return cleared;
                case "status":
                    if (!self) throw new SecurityException("Private status");
                    Bundle status = new RuntimeDiagnostics(context).snapshot();
                    status.putBoolean("ok", true); return status;
                case "snapshot":
                    Bundle result = new Bundle();
                    result.putByteArray("config", ConfigCodec.encode(ConfigStore.SCHEMA, new ConfigStore(context).read(), true));
                    result.putBoolean("ok", true);
                    return result;
                default: throw new IllegalArgumentException("Unsupported method");
            }
        } catch (IOException failure) {
            Bundle result = new Bundle(); result.putBoolean("ok", false); return result;
        }
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { throw denied(); }
    @Override public String getType(Uri uri) { return "application/vnd.com.nice.mm.config"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw denied(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw denied(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw denied(); }
    private UnsupportedOperationException denied() { return new UnsupportedOperationException("Call endpoint only"); }
}
