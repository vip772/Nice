package com.nice.mm.runtime.config;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import com.nice.mm.core.config.ConfigCodec;
import java.io.IOException;
import java.util.Objects;

/** Restricted host configuration transactions and diagnostics; only Nice reads diagnostics. */
public final class ConfigProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @SuppressWarnings("deprecation") // Raw Bundle values must be type-checked on supported older Android versions.
    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context context = Objects.requireNonNull(getContext());
        boolean self = Binder.getCallingUid() == android.os.Process.myUid();
        if (!self) {
            String[] packages = context.getPackageManager().getPackagesForUid(Binder.getCallingUid());
            if (packages == null || packages.length != 1 || !"com.tencent.mm".equals(packages[0]))
                throw new SecurityException("Caller not allowed");
        }
        if ("license-status".equals(method) || "license-install".equals(method)) {
            try {
                return com.nice.mm.runtime.license.OfflineLicenseProtocol.call(context, method, arg, extras, self);
            } catch (IOException | java.util.concurrent.RejectedExecutionException failure) {
                Bundle result = new Bundle();
                result.putBoolean("ok", false);
                result.putInt("licenseProtocol", 1);
                result.putString("error", failure instanceof java.util.concurrent.RejectedExecutionException
                        ? "WORKER_REQUIRED" : "AUTHORITY_UNAVAILABLE");
                return result;
            }
        }
        try {
            switch (method) {
                case "connect": {
                    if (self || arg != null || extras != null) throw new SecurityException("Host handshake required");
                    // The caller was checked above. Issue only Nice's fixed read grant as the owner.
                    long token = Binder.clearCallingIdentity();
                    try {
                        Bundle connected = new Bundle();
                        connected.putBoolean("ok", ConfigConnectionReceiver.grantHostRead(context));
                        return connected;
                    } finally {
                        Binder.restoreCallingIdentity(token);
                    }
                }
                case "report":
                    if (self || extras == null) throw new SecurityException("Host report required");
                    new ConfigStore(context).report(extras);
                    Bundle accepted = new Bundle(); accepted.putBoolean("ok", true); return accepted;
                case "clear-logs":
                    if (!self) throw new SecurityException("Private status");
                    new RuntimeDiagnostics(context).clearEvents();
                    Bundle cleared = new Bundle(); cleared.putBoolean("ok", true); return cleared;
                case "status":
                    if (!self) throw new SecurityException("Private status");
                    Bundle status = new RuntimeDiagnostics(context).snapshot();
                    try { status.putBundle("transferRecords", new ConfigStore(context).transferRecords()); }
                    catch (android.database.sqlite.SQLiteException failure) {
                        status.putBoolean("transferRecordsUnavailable", true);
                    }
                    status.putBoolean("ok", true); return status;
                case "group-leave-real-tail-text":
                    if (extras != null && extras.size() != 0)
                        throw new IllegalArgumentException("Unexpected real-name text request data");
                    return new ConfigStore(context).groupLeaveRealNameTailText();
                case "group-leave-invite-count":
                    if (extras == null || !(extras.size() == 4 || extras.size() == 5)
                            || !(extras.get("account") instanceof String)
                            || !(extras.get("room") instanceof String) || !(extras.get("inviter") instanceof String)
                            || !(extras.get("delta") instanceof Integer)
                            || (extras.size() == 5 && !(extras.get("epoch") instanceof String))
                            || (extras.size() == 4 && extras.containsKey("epoch")))
                        throw new IllegalArgumentException("Invalid invitation count request");
                    return new ConfigStore(context).recordGroupInvite(extras.getString("account"),
                            extras.getString("room"), extras.getString("inviter"), extras.getInt("delta"),
                            extras.getString("epoch", com.nice.mm.core.feature.GroupLeaveMonitorSettings.COUNT_EPOCH.defaultValue()));
                case "transfer-record-snapshot":
                    return new ConfigStore(context).transferRecords();
                case "transfer-record":
                    if (extras == null || extras.size() != 3 || !(extras.get("epoch") instanceof String) ||
                            !(extras.get("identity") instanceof String) || !(extras.get("fen") instanceof Integer))
                        throw new IllegalArgumentException("Invalid transfer record request");
                    Bundle recorded = new Bundle();
                    recorded.putBoolean("ok", new ConfigStore(context).recordTransfer(
                            extras.getString("identity"), extras.getInt("fen"), extras.getString("epoch")));
                    return recorded;
                case "payment-counter":
                    if (extras == null || extras.size() != 3 || !(extras.get("epoch") instanceof String) || !(extras.get("identity") instanceof String) ||
                            !(extras.get("success") instanceof Boolean))
                        throw new IllegalArgumentException("Invalid counter request");
                    Bundle counter = new Bundle();
                    counter.putBoolean("ok", new ConfigStore(context).recordPaymentCounter(
                            extras.getString("identity"), extras.getBoolean("success"), extras.getString("epoch")));
                    return counter;
                case "payment-amount":
                    if (extras == null || extras.size() != 3 || !(extras.get("epoch") instanceof String) || !extras.containsKey("identity") ||
                            !extras.containsKey("fen") || !(extras.get("identity") instanceof String) ||
                            !(extras.get("fen") instanceof Integer))
                        throw new IllegalArgumentException("Invalid amount request");
                    Bundle amount = new Bundle();
                    amount.putBoolean("ok", new ConfigStore(context).recordPaymentAmount(
                            extras.getString("identity"), extras.getInt("fen"), extras.getString("epoch")));
                    return amount;
                case "payment-has-amount":
                    Bundle known = new Bundle();
                    known.putBoolean("known", new ConfigStore(context).hasPaymentAmount(arg));
                    known.putBoolean("ok", true);
                    return known;
                case "payment-snapshot":
                    return new ConfigStore(context).paymentSnapshot();
                case PaymentConfigProtocol.METHOD:
                    Bundle transaction = new Bundle();
                    try {
                        boolean committed = new ConfigStore(context).updatePayment(PaymentConfigProtocol.decode(extras));
                        transaction.putBoolean("ok", committed);
                        transaction.putBoolean("conflict", false);
                    } catch (com.nice.mm.core.feature.PaymentConfigMutation.ConflictException conflict) {
                        transaction.putBoolean("ok", false);
                        transaction.putBoolean("conflict", true);
                    }
                    return transaction;
                case SnsFakeConfigProtocol.METHOD:
                    boolean saved = new ConfigStore(context).updateSnsFake(SnsFakeConfigProtocol.decode(extras));
                    Bundle fake = new Bundle(); fake.putBoolean("ok", saved); fake.putBoolean("conflict", !saved); return fake;
                case "specified-mentions-update":
                    if (self || extras == null || extras.size() != 4 ||
                            !(extras.get("account") instanceof String account) ||
                            !(extras.get("room") instanceof String room) ||
                            !(extras.get("expected") instanceof String expected) ||
                            expected.length() > com.nice.mm.core.feature.SpecifiedMentionTargets.MAX_BYTES ||
                            !(extras.get("ids") instanceof String[] ids) ||
                            ids.length > com.nice.mm.core.feature.MentionPolicy.MAX_RECIPIENTS)
                        throw new IllegalArgumentException("Invalid specified mention update");
                    return new ConfigStore(context).updateSpecifiedMentions(account, room, expected,
                            java.util.Arrays.asList(ids));
                case "pinned-groups-update":
                    if (extras == null || extras.size() > 5) throw new IllegalArgumentException("Pinned group update capacity");
                    new ConfigStore(context).updatePinnedGroups(extras);
                    Bundle pinned = new Bundle(); pinned.putBoolean("ok", true); return pinned;
                case "side-update":
                    if (extras == null || extras.size() > 64) throw new IllegalArgumentException("Home update capacity");
                    new ConfigStore(context).updateSide(extras);
                    Bundle side = new Bundle(); side.putBoolean("ok", true); return side;
                case "home-update":
                    if (extras == null || extras.size() > 64) throw new IllegalArgumentException("Home update capacity");
                    new ConfigStore(context).updateHome(extras);
                    Bundle home = new Bundle(); home.putBoolean("ok", true); return home;
                case AnalysisConfigProtocol.METHOD:
                    return new ConfigStore(context).updateAnalysis(AnalysisConfigProtocol.decode(extras));
                case MemberTitleConfigProtocol.METHOD:
                    return new ConfigStore(context).updateMemberTitle(MemberTitleConfigProtocol.decode(extras));
                case "snapshot":
                    return new ConfigStore(context).hostSnapshot();
                default: throw new IllegalArgumentException("Unsupported method");
            }
        } catch (IOException | android.database.sqlite.SQLiteException | java.util.concurrent.RejectedExecutionException failure) {
            Bundle result = new Bundle();
            result.putBoolean("ok", false);
            result.putString("error", failure instanceof java.util.concurrent.RejectedExecutionException
                    ? "WORKER_REQUIRED" : "CONFIGURATION_OR_STORAGE_UNAVAILABLE");
            return result;
        }
    }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        Context context = Objects.requireNonNull(getContext());
        int uid = Binder.getCallingUid();
        if (uid != android.os.Process.myUid()) {
            String[] packages = context.getPackageManager().getPackagesForUid(uid);
            if (packages == null || packages.length != 1 || !"com.tencent.mm".equals(packages[0]))
                throw new SecurityException("Caller not allowed");
        }
        var parts = uri.getPathSegments();
        if (!"r".equals(mode) || parts.size() != 2 || !"payment-media".equals(parts.get(0)))
            throw new java.io.FileNotFoundException("Unsupported media request");
        try {
            return new ConfigStore(context).openPaymentMedia(parts.get(1));
        } catch (IOException | java.util.concurrent.RejectedExecutionException failure) {
            throw new java.io.FileNotFoundException("Media unavailable");
        }
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { throw denied(); }
    @Override public String getType(Uri uri) { return "application/vnd.com.nice.mm.config"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw denied(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw denied(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw denied(); }
    private UnsupportedOperationException denied() { return new UnsupportedOperationException("Call endpoint only"); }
}
