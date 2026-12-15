package com.nice.mm.runtime.host.grouphistory;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GroupMemberHistorySettings;
import com.nice.mm.core.grouphistory.GroupMemberHistoryTarget;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;

/** Source profile entry and native Intent; Nice owns two hooks and deferred UI cleanup. */
public final class GroupMemberHistoryRuntime implements DeferredCleanup {
    static final String KEY = "nice_group_member_history";
    private static final int MAX_PROFILES = 32, MAX_PREFERENCES = 256, MAX_DISCOVERY = 2048;
    private final FeatureContext feature;
    private final GroupMemberHistoryTargets targets;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final WeakReference<HostRecoverySignals> cleanupToken = HostRecoverySignals.uiCleanupToken();
    private final ArrayList<Row> rows = new ArrayList<>(MAX_PROFILES);
    private final Runnable cleanup = this::cleanOnMain;
    private final boolean[] reported = new boolean[3];
    private volatile boolean closed, cleaned;
    private boolean cleanupQueued;
    private String currentTalker = "";
    private record Row(WeakReference<Activity> activity, WeakReference<Object> screen, WeakReference<Object> preference) { }

    private GroupMemberHistoryRuntime(FeatureContext feature, ClassLoader loader) throws Exception {
        this.feature = feature;
        targets = new GroupMemberHistoryTargets(loader, feature.requireHostCapability(
                com.nice.mm.core.host.HostCapability.GROUP_MEMBER_HISTORY));
    }
    public static void install(FeatureContext feature, Application application) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Group history installation requires worker");
        GroupMemberHistoryRuntime runtime = new GroupMemberHistoryRuntime(feature, application.getClassLoader());
        feature.own(runtime);
        feature.<String, GroupMemberHistoryRuntime>cache(runtime).put("group-history-state", runtime, GroupMemberHistorySettings.STATE_BYTES);
        // The source ChatPage API follows these same native chat enter/exit events.
        feature.after(runtime.targets.chatEnter, call -> {
            if (!runtime.activeOnMain()) return;
            try {
                String value = (String) HostReflection.invoke(runtime.targets.chatExtra, call.receiver(), "Chat_User");
                if (value != null && !value.isBlank()) runtime.currentTalker = value.trim();
            } catch (Throwable failure) { runtime.report(0, failure); }
        });
        feature.after(runtime.targets.chatExit, call -> {
            if (runtime.activeOnMain()) runtime.currentTalker = "";
        });
        // Both hooks modify behavior/host UI. Do not pretend insertion is a read-only observer.
        feature.modify(runtime.targets.initialize, call -> {
            Object result = call.proceed();
            if (runtime.activeOnMain() && call.receiver() instanceof Activity activity) {
                try { runtime.inject(activity); } catch (Throwable failure) { runtime.report(0, failure); }
            }
            return result;
        });
        feature.modify(runtime.targets.click, call -> {
            if (runtime.activeOnMain() && call.receiver() instanceof Activity activity && runtime.owns(activity, call.argument(1))) {
                try { runtime.open(activity); } catch (Throwable failure) { runtime.report(1, failure); }
                return true;
            }
            return call.proceed();
        });
    }
    private boolean activeOnMain() {
        return !closed && feature.isActive() && Looper.myLooper() == Looper.getMainLooper();
    }
    private GroupMemberHistoryTarget identity(Activity activity) {
        Intent intent = activity.getIntent();
        return intent == null ? null : GroupMemberHistoryTarget.resolve(currentTalker, intent::getStringExtra);
    }
    private boolean owns(Activity activity, Object preference) {
        if (preference == null) return false;
        for (Row row : rows)
            if (row.activity.get() == activity && row.preference.get() == preference) return true;
        return false;
    }
    private void inject(Activity activity) throws Exception {
        if (activity.isFinishing() || activity.isDestroyed() || identity(activity) == null) return;
        rows.removeIf(row -> {
            Activity owner = row.activity.get();
            return owner == null || owner.isDestroyed() || row.screen.get() == null || row.preference.get() == null;
        });
        Object screen = null;
        ListView list = findList(activity.getWindow() == null ? null : activity.getWindow().getDecorView());
        if (list != null && targets.screenType.isInstance(list.getAdapter())) screen = list.getAdapter();
        boolean adapterPath = screen != null;
        if (screen == null) screen = HostReflection.invoke(targets.screen, activity);
        if (!targets.screenType.isInstance(screen)) throw new IllegalStateException("Group history preference screen unavailable");
        Object existing = targets.find(screen);
        if (existing != null) {
            if (!owns(activity, existing)) throw new IllegalStateException("Group history entry already owned");
            bind(existing);
            if (adapterPath) {
                int before = indexOf(screen, existing), destination = insertionIndex(screen, existing, true);
                if (before != destination) {
                    if (!Boolean.TRUE.equals(HostReflection.invoke(targets.remove, screen, existing)))
                        throw new IllegalStateException("Group history reposition failed");
                    HostReflection.invoke(targets.add, screen, existing, destination);
                }
            } else HostReflection.invoke(targets.notifyChanged, screen);
            return;
        }
        // Rebuilding this same Activity retires only this feature's previous row.
        for (Iterator<Row> it = rows.iterator(); it.hasNext();) {
            Row row = it.next();
            if (row.activity.get() == activity) { remove(row); it.remove(); }
        }
        if (rows.size() >= MAX_PROFILES) throw new IllegalStateException("Group history profile capacity reached");
        Object preference = targets.create.newInstance(activity);
        bind(preference);
        int destination = insertionIndex(screen, null, adapterPath);
        // Retain ownership before native insertion, including a native throw after insertion.
        rows.add(new Row(new WeakReference<>(activity), new WeakReference<>(screen), new WeakReference<>(preference)));
        HostReflection.invoke(targets.add, screen, preference, destination);
        // g0.d already notifies. The source's optional getLayoutResource/OnClickListener APIs
        // are absent in 3180; native Preference and onPreferenceTreeClick provide those paths.
    }
    private void bind(Object preference) throws Exception {
        HostReflection.invoke(targets.setKey, preference, KEY);
        HostReflection.invoke(targets.setTitle, preference, GroupMemberHistorySettings.TITLE);
        HostReflection.invoke(targets.setSummary, preference, "");
    }
    private int count(Object screen) throws Exception {
        int size = ((Number) HostReflection.invoke(targets.count, screen)).intValue();
        if (size < 0 || size > MAX_PREFERENCES) throw new IllegalStateException("Group history preference capacity reached");
        return size;
    }
    private int indexOf(Object screen, Object preference) throws Exception {
        for (int i = 0, size = count(screen); i < size; i++)
            if (HostReflection.invoke(targets.item, screen, i) == preference) return i;
        return -1;
    }
    private int insertionIndex(Object screen, Object ignored, boolean adapterPath) throws Exception {
        int size = count(screen), skipped = 0;
        for (int i = 0; i < size; i++) {
            Object preference = HostReflection.invoke(targets.item, screen, i);
            if (ignored != null && preference == ignored) { skipped++; continue; }
            String key = targets.key(preference), title = targets.title(preference);
            if (GroupMemberHistoryTarget.isProfileId(key, title)) return i - skipped + 1;
            if (adapterPath && GroupMemberHistoryTarget.isBusiness(key, title)) return i - skipped;
        }
        if (!adapterPath) {
            for (int i = 0; i < size; i++) {
                Object preference = HostReflection.invoke(targets.item, screen, i);
                if (GroupMemberHistoryTarget.isBusiness(targets.key(preference), targets.title(preference))) return i;
            }
        }
        return size - skipped;
    }
    private static ListView findList(View root) {
        if (root == null) return null;
        ArrayDeque<View> pending = new ArrayDeque<>();
        pending.add(root);
        int remaining = MAX_DISCOVERY;
        while (!pending.isEmpty() && remaining-- > 0) {
            View view = pending.removeLast();
            if (view instanceof ListView list) return list;
            if (view instanceof ViewGroup group)
                for (int i = group.getChildCount() - 1; i >= 0 && pending.size() < remaining; i--)
                    pending.add(group.getChildAt(i));
        }
        return null;
    }
    private void open(Activity activity) {
        GroupMemberHistoryTarget identity = identity(activity);
        if (identity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Intent intent = new Intent(activity, targets.history);
        intent.putExtra("RoomInfo_Id", identity.group());
        intent.putExtra("room_member", identity.member());
        intent.putExtra("title", "查看群成员消息历史");
        activity.startActivity(intent);
    }
    private void remove(Row row) throws Exception {
        Activity activity = row.activity.get();
        Object screen = row.screen.get(), preference = row.preference.get();
        if (activity == null || activity.isDestroyed() || screen == null || preference == null) return;
        if (targets.find(screen) == preference) {
            boolean removed = Boolean.TRUE.equals(HostReflection.invoke(targets.remove, screen, preference));
            if (!removed && targets.find(screen) == preference)
                throw new IllegalStateException("Group history entry removal failed");
            HostReflection.invoke(targets.notifyChanged, screen);
        }
    }
    @Override public void close() {
        closed = true;
        if (cleaned) return;
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain();
        else synchronized (this) {
            if (!cleanupQueued) {
                cleanupQueued = true;
                if (!main.post(cleanup)) {
                    cleanupQueued = false;
                    throw new IllegalStateException("Group history cleanup queue unavailable");
                }
            }
        }
    }
    private void cleanOnMain() {
        synchronized (this) { cleanupQueued = false; }
        currentTalker = "";
        for (Iterator<Row> it = rows.iterator(); it.hasNext();) {
            try { remove(it.next()); it.remove(); }
            catch (Throwable failure) { report(2, failure); }
        }
        if (rows.isEmpty()) {
            cleaned = true;
            HostRecoverySignals.uiCleanupCompleted(cleanupToken);
        }
    }
    private void report(int stage, Throwable failure) {
        if (!reported[stage]) { reported[stage] = true; feature.report(failure); }
    }
    @Override public boolean cleanupComplete() { return cleaned; }
}
