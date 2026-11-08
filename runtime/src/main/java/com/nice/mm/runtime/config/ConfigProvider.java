package com.nice.mm.runtime.config;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import com.nice.mm.core.config.*;
import java.io.IOException;
import java.util.*;

/** Read-only, allowlisted IPC. Never returns excluded/sensitive keys to the host. */
public final class ConfigProvider extends ContentProvider {
    private static volatile long lastSeen;
    private static volatile long hostVersion;
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context context=Objects.requireNonNull(getContext());
        int uid=Binder.getCallingUid();
        if (uid!=android.os.Process.myUid()) {
            String[] packages=context.getPackageManager().getPackagesForUid(uid);
            if (packages==null || packages.length!=1 || !"com.tencent.mm".equals(packages[0]))
                throw new SecurityException("Caller not allowed");
        }
        if ("report".equals(method)) {
            if (uid==android.os.Process.myUid()) throw new SecurityException("Host-only report");
            if (extras==null) throw new IllegalArgumentException("Missing status");
            hostVersion=extras.getLong("version"); lastSeen=SystemClock.elapsedRealtime();
            return new Bundle();
        }
        if ("status".equals(method)) {
            if (uid!=android.os.Process.myUid()) throw new SecurityException("Private status");
            Bundle status=new Bundle(); status.putLong("lastSeen",lastSeen);
            status.putLong("version",hostVersion); return status;
        }
        if (!"snapshot".equals(method)) throw new IllegalArgumentException("Unsupported method");
        Bundle result=new Bundle();
        try {
            result.putByteArray("config",ConfigCodec.encode(ConfigStore.SCHEMA,new ConfigStore(context).read(),true));
            result.putBoolean("ok",true);
        } catch (IOException | IllegalArgumentException failure) { result.putBoolean("ok",false); }
        return result;
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort) { throw denied(); }
    @Override public String getType(Uri uri) { return "application/vnd.com.nice.mm.config"; }
    @Override public Uri insert(Uri uri,ContentValues values) { throw denied(); }
    @Override public int delete(Uri uri,String selection,String[] args) { throw denied(); }
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args) { throw denied(); }
    private UnsupportedOperationException denied() { return new UnsupportedOperationException("Read-only call endpoint"); }
}