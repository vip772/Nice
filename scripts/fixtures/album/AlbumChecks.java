package com.nice.mm.runtime;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.ui.base.MMViewPager;
import com.tencent.mm.ui.chatting.gallery.ImageGalleryUI;
import java.util.*;
import static com.nice.mm.runtime.HalfScreenAlbumChecks.HOST;
import static com.nice.mm.runtime.MediaFeatureChecks.check;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Actual managed installers and hook delegates in separate 3180/3220 fixture JVMs. */
public final class AlbumChecks {
    private static final String HALF = "half_screen_album", MERGE = "auto_merge", VIEW = "auto_view_original";
    private static final Map<String, HostCapability> REQUIRED = Map.of(HALF, HostCapability.HALF_SCREEN_ALBUM,
            MERGE, HostCapability.AUTO_MERGE, VIEW, HostCapability.AUTO_VIEW_ORIGINAL);

    private static void apply(HalfScreenAlbumChecks.Session session, FeatureEnvironment env) {
        session.registry.apply(session.values, env); Handler.drain();
        session.registry.apply(session.values, env); Handler.drain();
    }

    private static void admission() throws Exception {
        check(HOST.capabilities().containsAll(REQUIRED.values()), "Three media contracts available");
        check(HOST.profile() != HostProfile.V8080_3220 || !HOST.supports(HostCapability.LEGACY_CONTRACTS),
                "No blanket legacy grant on 3220");
        try (var s = new HalfScreenAlbumChecks.Session()) {
            s.apply(); check(s.contexts.isEmpty() && nativeHooks.isEmpty(), "All off by default");
            REQUIRED.keySet().forEach(id -> s.values.put(id + ".enabled", true));
            apply(s, new FeatureEnvironment(HostProfile.UNKNOWN, Set.of(HostCapability.values())));
            check(s.contexts.isEmpty() && nativeHooks.isEmpty(), "Even all grants cannot enable an unknown host");
            apply(s, new FeatureEnvironment(HOST.profile(), Set.copyOf(REQUIRED.values())));
            s.healthy(); check(nativeHooks.size() == 9, "Exactly nine targets, no directory or legacy dependency");
            check(budget(s.services, RuntimeServices.class, "handles") == 11
                    && budget(s.services, RuntimeServices.class, "ownedHandles") == 2
                    && budget(s.services, RuntimeServices.class, "cacheBytes") == 65536
                    && budget(s.services, RuntimeServices.class, "cacheEntries") == 1
                    && budget(s.services, RuntimeServices.class, "capabilityLeases") == 0, "Exact simultaneous holdings");
            for (var entry : REQUIRED.entrySet()) {
                var previous = new HashMap<>(s.contexts);
                var caps = new HashSet<>(HOST.capabilities());
                caps.remove(entry.getValue());
                apply(s, new FeatureEnvironment(HOST.profile(), caps));
                var status = s.registry.featureStatuses().get(entry.getKey());
                check(status.installationRequested() && status.runtimeState().equals("UNSUPPORTED")
                        && status.missingRequired().equals(Set.of(entry.getValue())), "Exact missing " + entry.getKey());
                check(!previous.get(entry.getKey()).isActive() && nativeHooks.size() == (entry.getKey().equals(HALF) ? 4 : 7),
                        "Only unsupported owner released");
                var remaining = new HashMap<>(nativeHooks);
                apply(s, HOST); s.healthy();
                check(nativeHooks.size() == 9 && previous.get(entry.getKey()) != s.contexts.get(entry.getKey()), "Fresh restored owner");
                remaining.forEach((target, handle) -> check(nativeHooks.get(target) == handle, "Unaffected hook retained"));
                previous.forEach((id, context) -> {
                    if (!id.equals(entry.getKey())) check(context == s.contexts.get(id) && context.isActive(), "Unrelated owner stable");
                });
            }
            apply(s, HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check(nativeHooks.isEmpty() && budget(s.services, RuntimeServices.class, "cacheBytes") == 0, "Unknown replaces active host");
        }
        System.out.println("PASS independent capabilities, unknown host, removal/reinstall, exact 9 targets/11 handles/2 owned/64 KiB");
    }

    private static void coexistence() throws Exception {
        for (boolean reverse : new boolean[]{false, true}) for (boolean reverseClose : new boolean[]{false, true}) {
            var enable = new ArrayList<>(List.of(HALF, MERGE, VIEW, "auto_original_image"));
            var disable = new ArrayList<>(enable);
            if (reverse) Collections.reverse(enable);
            if (reverseClose) Collections.reverse(disable);
            try (var s = new HalfScreenAlbumChecks.Session()) {
                for (int i = 0; i < 20; i++) {
                    int size = 0;
                    for (var id : enable) {
                        var existing = new HashMap<>(nativeHooks);
                        s.set(id, true); s.healthy();
                        size += id.equals(HALF) ? 5 : 2;
                        check(nativeHooks.size() == size, "Incremental enable " + id);
                        existing.forEach((method, hook) -> check(nativeHooks.get(method) == hook, "Existing owner stable"));
                    }
                    for (var id : disable) {
                        var existing = new HashMap<>(nativeHooks);
                        s.set(id, false); Handler.drain(); s.apply(); s.healthy();
                        size -= id.equals(HALF) ? 5 : 2;
                        check(!s.contexts.get(id).isActive() && nativeHooks.size() == size, "Incremental disable " + id);
                        nativeHooks.forEach((method, hook) -> check(existing.get(method) == hook, "Remaining owner stable"));
                    }
                    check(budget(s.services, RuntimeServices.class, "handles") == 0 && Handler.pending() == 0, "Cycle cleanup");
                }
            }
        }
        System.out.println("PASS half/merge/view/raw 11 physical hooks, both enable/close orders, 80 cycles without residue");
    }

    private static void failures() throws Exception {
        for (String id : List.of(MERGE, VIEW)) {
            for (int point = 1; point <= 2; point++) try (var s = new HalfScreenAlbumChecks.Session()) {
                s.set(HALF, true); var others = new HashMap<>(nativeHooks);
                attempts = 0; failAt = point;
                s.set(id, true); failAt = -1;
                check(s.registry.states().get(id).equals("FAILED") && nativeHooks.equals(others), "Rollback " + id + point);
                Handler.drain(); s.errors.clear(); s.apply(); s.healthy();
                check(nativeHooks.size() == 7 && s.registry.states().get(id).equals("ENABLED"), "Reinstall " + id);
            }
            try (var s = new HalfScreenAlbumChecks.Session()) {
                var spare = HalfScreenAlbumChecks.class.getDeclaredMethod("spare");
                try (var held = s.services.modify(spare, id, FeatureInvocation::proceed)) {
                    s.set(id, true);
                    check(s.registry.states().get(id).equals("FAILED") && nativeHooks.keySet().equals(Set.of(spare)),
                            "Third target rejected without stealing existing permit");
                }
                Handler.drain(); s.errors.clear(); s.apply(); s.healthy();
                check(nativeHooks.size() == 2, "Restore after capacity refusal");
            }
        }
        System.out.println("PASS merge/view four partial-install failures and two target-capacity refusals with retry");
    }

    private static void lifecycle(ImageGalleryUI page, String name) throws Exception {
        var target = ImageGalleryUI.class.getDeclaredMethod(name);
        MediaFeatureChecks.mainThread(() -> MediaFeatureChecks.invoke(target, page, new Object[0], () -> {
            if (name.equals("onResume")) page.onResume(); else page.onDestroy();
            return null;
        }));
    }

    private static void pageBoundaries() throws Exception {
        try (var s = new MediaFeatureChecks.Session(HOST)) {
            s.set(VIEW, true);
            var page = new ImageGalleryUI();
            var image = new View(page); image.setOnClickListener(v -> {}); image.setEnabled(false);
            var video = new View(page); video.setOnClickListener(v -> {});
            page.views.put(101, image); page.views.put(102, video);
            lifecycle(page, "onResume"); Handler.drain();
            check(video.clicks == 1 && image.clicks == 0, "Disabled image skipped, video uses its native listener");
            var old = page.n;
            Looper.onMain(() -> old.select(1)); page.n = new MMViewPager(); Handler.expire();
            check(video.clicks == 1, "Detached pager cannot operate on the new page");
            lifecycle(page, "onResume"); Handler.drain();
            check(old.listeners.isEmpty() && page.n.listeners.size() == 1 && video.clicks == 2, "Pager migration");
            lifecycle(page, "onDestroy");
            var pages = new ArrayList<ImageGalleryUI>();
            for (int i = 0; i < 5; i++) { var next = new ImageGalleryUI(); pages.add(next); lifecycle(next, "onResume"); }
            check(Handler.pending() == 4 && pages.get(4).n.listeners.isEmpty() && s.errors.size() == 1,
                    "Four active slots; fifth page refused");
            s.errors.clear(); Handler.drain();
            for (int i = 0; i < 6; i++) { check(Handler.pending() == 4, "One retry per page"); Handler.expire(); }
            check(Handler.pending() == 0, "No indefinite retries");
            lifecycle(pages.get(0), "onDestroy"); lifecycle(pages.get(4), "onResume");
            check(pages.get(4).n.listeners.size() == 1, "Released slot reusable");
            s.set(VIEW, false); s.healthy();
            check(pages.stream().allMatch(p -> p.n.listeners.isEmpty()) && Handler.pending() == 0, "All listeners and pending work retired");
        }
        System.out.println("PASS video action, stale pager, replacement, four slots, six retries, fifth refusal/recovery and close");
    }

    public static void main(String[] args) throws Exception {
        admission(); coexistence(); failures();
        MediaFeatureChecks.gallery(HOST); MediaFeatureChecks.pages(HOST); pageBoundaries();
        AutoOriginalImage8080Checks.run();
    }
}
