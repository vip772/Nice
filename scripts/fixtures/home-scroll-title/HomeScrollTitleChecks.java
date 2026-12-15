package com.nice.mm.runtime.host.home;

import android.view.View;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
import com.tencent.mm.plugin.taskbar.ui.TaskBarContainer;
import com.tencent.mm.ui.conversation.ConversationListView;
import com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView;
import com.nice.mm.runtime.host.home.HomeScrollTitleSuppression.Lease;
import com.nice.mm.runtime.host.home.HomeScrollTitleSuppression.Owner;
import fixture.TitleHooks;
import java.lang.reflect.Field;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;

/** Real helper; Android main-thread, view setter and multiple hook wrappers are explicit doubles. */
public final class HomeScrollTitleChecks {
    private static final int ID = 0x7f0a1620;
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    private static RelativeLayout row(int visibility) {
        RelativeLayout row = new RelativeLayout(); row.setId(ID); row.fixtureVisibility(visibility); return row;
    }
    private static void clean() throws Exception {
        Field entries = HomeScrollTitleSuppression.class.getDeclaredField("ENTRIES"); entries.setAccessible(true);
        Field counts = HomeScrollTitleSuppression.class.getDeclaredField("LEASE_COUNTS"); counts.setAccessible(true);
        check(((Map<?, ?>) entries.get(null)).isEmpty(), "all weak entries released");
        for (int count : (int[]) counts.get(null)) check(count == 0, "all owner claim reservations released");
    }
    private static void expect(Throwable wanted, Runnable action) {
        try { action.run(); throw new AssertionError("missing original native exception"); }
        catch (RuntimeException actual) { check(actual == wanted, "native error identity is preserved"); }
    }
    private static void ownership() throws Exception {
        for (boolean pinnedFirst : new boolean[]{false, true})
            for (boolean pinnedClosesFirst : new boolean[]{false, true})
                for (int cycle = 0; cycle < 20; cycle++) {
                    RelativeLayout row = row(View.VISIBLE);
                    Owner first = pinnedFirst ? Owner.PINNED_GROUPS : Owner.SIDE_PANEL;
                    Owner second = pinnedFirst ? Owner.SIDE_PANEL : Owner.PINNED_GROUPS;
                    Lease a = HomeScrollTitleSuppression.acquire(row, first);
                    check(row.nativeCalls == 0 && row.getVisibility() == View.VISIBLE, "acquire registers without writing");
                    a.ensure();
                    Lease b = HomeScrollTitleSuppression.acquire(row, second); b.ensure();
                    check(row.getVisibility() == View.GONE && row.nativeCalls == 1, "second owner adopts one shared native baseline");
                    int calls = row.nativeCalls;
                    row.setVisibility(View.INVISIBLE);
                    check(row.getVisibility() == View.GONE && row.nativeCalls == calls + 1,
                            "two feature wrappers execute the host once and never expose requested INVISIBLE");
                    Lease closing = pinnedClosesFirst == pinnedFirst ? a : b;
                    Lease remaining = closing == a ? b : a;
                    closing.close(); closing.close();
                    check(row.getVisibility() == View.GONE, "first owner close leaves the other owner's suppression intact");
                    row.setVisibility(View.VISIBLE);
                    check(row.getVisibility() == View.GONE, "latest host request remains suppressed by remaining owner");
                    remaining.close(); remaining.close();
                    check(row.getVisibility() == View.VISIBLE, "last close restores latest successful native request");
                    a.ensure(); b.ensure();
                    check(row.getVisibility() == View.VISIBLE, "closed leases cannot hide a new generation");
                    clean();
                }
        for (Owner owner : Owner.values()) {
            RelativeLayout row = row(View.INVISIBLE);
            Lease a = HomeScrollTitleSuppression.acquire(row, owner); a.ensure();
            Lease b = HomeScrollTitleSuppression.acquire(row, owner); b.ensure();
            a.close();
            check(row.getVisibility() == View.GONE, "same owner two sessions retain independent claims");
            b.close();
            check(row.getVisibility() == View.INVISIBLE, "last same-owner lease restores its actual initial baseline");
            clean();
        }
        System.out.println("PASS 80 cross-owner enable/close order cycles, same-owner double leases, host-once and latest successful native baseline");
    }
    private static void wrapperAndNestedCalls() throws Exception {
        TitleHooks.wrappers = 0; // Pinned-only mode does not install a global visibility hook.
        RelativeLayout pinnedOnly = row(View.VISIBLE);
        Lease pinned = HomeScrollTitleSuppression.acquire(pinnedOnly, Owner.PINNED_GROUPS);
        pinned.ensure();
        int writes = pinnedOnly.writes;
        for (int frame = 0; frame < 120; frame++) pinned.ensure();
        check(pinnedOnly.getVisibility() == View.GONE && pinnedOnly.writes == writes,
                "pinned-only lease works with no visibility wrapper or stable-frame setter work");
        pinned.close();
        check(pinnedOnly.getVisibility() == View.VISIBLE, "pinned-only close restores native baseline without a global hook");
        clean();
        for (int wrappers : new int[]{1, 2}) for (int requested : new int[]{View.VISIBLE, View.INVISIBLE, View.GONE}) {
            TitleHooks.wrappers = wrappers;
            RelativeLayout row = row(View.VISIBLE);
            Lease lease = HomeScrollTitleSuppression.acquire(row, Owner.PINNED_GROUPS); lease.ensure();
            int calls = row.nativeCalls;
            row.setVisibility(requested);
            check(row.getVisibility() == View.GONE && row.nativeCalls == calls + 1, "wrapper count never repeats native setter");
            lease.close();
            check(row.getVisibility() == requested, "mapped GONE never replaces the actual native requested value");
            clean();
        }
        TitleHooks.wrappers = 2;
        RelativeLayout first = row(View.VISIBLE), second = row(View.INVISIBLE);
        Lease a = HomeScrollTitleSuppression.acquire(first, Owner.SIDE_PANEL);
        Lease b = HomeScrollTitleSuppression.acquire(second, Owner.PINNED_GROUPS);
        first.afterNative = () -> second.setVisibility(View.VISIBLE);
        a.ensure(); b.ensure();
        check(first.getVisibility() == View.GONE && second.getVisibility() == View.GONE, "internal first-row write does not bypass another entry's native request");
        first.afterNative = () -> {};
        b.close(); a.close();
        check(second.getVisibility() == View.VISIBLE, "nested different-row request is retained independently");
        clean();
        System.out.println("PASS pinned-only without global hook, one/two wrapper chains, requested visibility values and per-entry nested native dispatch");
    }
    private static void failures() throws Exception {
        RelativeLayout before = row(View.VISIBLE);
        Lease untouched = HomeScrollTitleSuppression.acquire(before, Owner.PINNED_GROUPS);
        before.failBefore = 1;
        expect(TitleHooks.BEFORE, untouched::ensure);
        check(before.getVisibility() == View.VISIBLE, "failed initial hide leaves native baseline untouched");
        untouched.close(); clean();

        RelativeLayout partial = row(View.INVISIBLE);
        Lease applied = HomeScrollTitleSuppression.acquire(partial, Owner.SIDE_PANEL);
        partial.failAfter = 1;
        expect(TitleHooks.AFTER, applied::ensure);
        check(partial.getVisibility() == View.GONE, "partial initial hide is recorded before cleanup");
        applied.close();
        check(partial.getVisibility() == View.INVISIBLE, "partial initial hide can be restored");
        clean();

        for (boolean after : new boolean[]{false, true}) {
            RelativeLayout row = row(View.INVISIBLE);
            Lease lease = HomeScrollTitleSuppression.acquire(row, Owner.PINNED_GROUPS); lease.ensure();
            if (after) row.failAfter = 1; else row.failBefore = 1;
            expect(after ? TitleHooks.AFTER : TitleHooks.BEFORE, () -> row.setVisibility(View.VISIBLE));
            check(row.getVisibility() == View.GONE, "failed native request never exposes duplicate title");
            lease.close();
            check(row.getVisibility() == View.INVISIBLE, "failed native request does not overwrite last successful baseline");
            clean();
        }
        for (boolean after : new boolean[]{false, true}) {
            RelativeLayout row = row(View.VISIBLE);
            Lease lease = HomeScrollTitleSuppression.acquire(row, Owner.PINNED_GROUPS); lease.ensure();
            if (after) row.failAfter = 1; else row.failBefore = 1;
            expect(after ? TitleHooks.AFTER : TitleHooks.BEFORE, lease::close);
            if (after) check(row.getVisibility() == View.VISIBLE, "partial restore is visible but still owns cleanup obligation");
            else check(row.getVisibility() == View.GONE, "failed restore retains temporary GONE");
            lease.close(); lease.close();
            check(row.getVisibility() == View.VISIBLE, "restore failure is retryable without losing claim or overwriting later result");
            clean();
        }
        RelativeLayout later = row(View.VISIBLE);
        Lease compare = HomeScrollTitleSuppression.acquire(later, Owner.SIDE_PANEL); compare.ensure();
        later.fixtureVisibility(View.INVISIBLE); // A different owner writes outside our verified setter entry.
        compare.close();
        check(later.getVisibility() == View.INVISIBLE, "last close preserves a foreign later value");
        clean();
        System.out.println("PASS before/after native failures, partial hide/restore, last-owner retry and comparison-only recovery");
    }
    private static void capacityAndIdle() throws Exception {
        var leases = new ArrayList<Lease>();
        var rows = new ArrayList<RelativeLayout>();
        for (int i = 0; i < 4; i++) {
            RelativeLayout row = row(View.VISIBLE); rows.add(row);
            Lease lease = HomeScrollTitleSuppression.acquire(row, i % 2 == 0 ? Owner.SIDE_PANEL : Owner.PINNED_GROUPS);
            leases.add(lease); lease.ensure();
        }
        RelativeLayout refused = row(View.VISIBLE);
        try { HomeScrollTitleSuppression.acquire(refused, Owner.PINNED_GROUPS); throw new AssertionError("missing row capacity refusal"); }
        catch (RejectedExecutionException expected) { }
        check(refused.getVisibility() == View.VISIBLE && refused.nativeCalls == 0, "row rejection is zero-write and does not evict other owners");
        for (Lease lease : leases) lease.close(); clean();
        RelativeLayout row = row(View.VISIBLE); leases.clear();
        for (int i = 0; i < 4; i++) leases.add(HomeScrollTitleSuppression.acquire(row, Owner.SIDE_PANEL));
        try { HomeScrollTitleSuppression.acquire(row, Owner.SIDE_PANEL); throw new AssertionError("missing owner capacity refusal"); }
        catch (RejectedExecutionException expected) { }
        for (Lease lease : leases) lease.ensure();
        int writes = row.writes, calls = row.nativeCalls, reads = row.reads;
        for (int frame = 0; frame < 120; frame++) leases.get(0).ensure();
        check(row.writes == writes && row.nativeCalls == calls && row.reads - reads <= 240,
                "120 stable ensures do constant bounded state reads and no native setters");
        for (Lease lease : leases) lease.close(); clean();
        System.out.println("PASS fixed row/owner capacities, rejection without prefix/eviction and 120 stable ensures without setter work");
    }
    private static void boundaries() throws Exception {
        RelativeLayout wrong = row(View.VISIBLE); wrong.setId(10);
        try { HomeScrollTitleSuppression.acquire(wrong, Owner.SIDE_PANEL); throw new AssertionError("wrong id admitted"); }
        catch (IllegalArgumentException expected) { }
        View wrongType = new View(); wrongType.setId(ID);
        try { HomeScrollTitleSuppression.acquire(wrongType, Owner.PINNED_GROUPS); throw new AssertionError("wrong type admitted"); }
        catch (IllegalArgumentException expected) { }
        class Unknown extends RelativeLayout { }
        Unknown subclass = new Unknown(); subclass.setId(ID);
        try { HomeScrollTitleSuppression.acquire(subclass, Owner.PINNED_GROUPS); throw new AssertionError("subclass admitted"); }
        catch (IllegalArgumentException expected) { }
        wrong.setVisibility(View.INVISIBLE); wrongType.setVisibility(View.GONE);
        check(wrong.getVisibility() == View.INVISIBLE && wrongType.getVisibility() == View.GONE, "unowned/wrong-id views pass through");
        RelativeLayout row = row(View.VISIBLE);
        AtomicReference<Throwable> captured = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try { HomeScrollTitleSuppression.acquire(row, Owner.PINNED_GROUPS); }
            catch (Throwable failure) { captured.set(failure); }
        });
        worker.start(); worker.join();
        check(captured.get() instanceof IllegalStateException && row.getVisibility() == View.VISIBLE, "worker acquire is rejected without mutation");
        Lease lease = HomeScrollTitleSuppression.acquire(row, Owner.PINNED_GROUPS); lease.ensure();
        captured.set(null);
        Thread wrongClose = new Thread(() -> { try { lease.close(); } catch (Throwable failure) { captured.set(failure); } });
        wrongClose.start(); wrongClose.join();
        check(captured.get() instanceof IllegalStateException && row.getVisibility() == View.GONE, "worker close cannot drop a main-thread claim");
        lease.close(); clean();
        Class<?> entry = null;
        for (Class<?> candidate : HomeScrollTitleSuppression.class.getDeclaredClasses()) if (candidate.getSimpleName().equals("Entry")) entry = candidate;
        check(entry != null, "bounded entry exists");
        boolean weak = false;
        for (Field field : entry.getDeclaredFields()) {
            check(!View.class.isAssignableFrom(field.getType()), "central entry never holds a strong native View");
            weak |= WeakReference.class.isAssignableFrom(field.getType());
        }
        check(weak, "central entry owns only a weak view reference");
        System.out.println("PASS exact row class/id boundaries, unrelated setters, main-thread ownership and weak-view entry shape");
    }
    private static void layoutContract() throws Exception {
        var contract = new HomeScrollTitleSuppression.Contract(TaskBarContainer.class.getClassLoader());
        var list = new ConversationListView();
        var recycler = new ConversationRecyclerView();
        Field listTaskBar = contract.listTaskBarField(ConversationListView.class, "i");
        Field recyclerTaskBar = contract.listTaskBarField(ConversationRecyclerView.class, "Y2");
        for (boolean legacyList : new boolean[]{true, false}) {
            var taskBar = new TaskBarContainer();
            var layout = new RelativeLayout();
            layout.fixtureParent(taskBar);
            var bottomHost = new FrameLayout();
            bottomHost.setId(0x7f0a047a);
            bottomHost.fixtureParent(layout);
            var wrapper = new FrameLayout();
            wrapper.fixtureParent(bottomHost);
            var bottom = new View();
            bottom.fixtureParent(wrapper);
            var copy = row(View.VISIBLE);
            copy.fixtureParent(wrapper);
            var fixed = new View();
            fixed.setId(0x7f0a00d4);
            taskBar.n = fixed;
            taskBar.o = wrapper;
            taskBar.p = copy;
            Field field = legacyList ? listTaskBar : recyclerTaskBar;
            View owner = legacyList ? list : recycler;
            check(contract.row(field.get(owner)) == null, "pending native header stays unbound");
            field.set(owner, taskBar);
            check(contract.row(field.get(owner)) == copy, "both native list fields resolve exactly the duplicate");
            copy.fixtureParent(layout);
            check(contract.row(taskBar) == null, "same-ID row outside the dedicated wrapper is rejected");
            copy.fixtureParent(wrapper);
            bottomHost.setId(0x7f0a00d4);
            check(contract.row(taskBar) == null, "wrong native bottom host is rejected");
            bottomHost.setId(0x7f0a047a);
            layout.fixtureParent(new TaskBarContainer());
            check(contract.row(taskBar) == null, "row belonging to another container is rejected");
            layout.fixtureParent(taskBar);
            Lease lease = HomeScrollTitleSuppression.acquire(contract.row(taskBar), Owner.PINNED_GROUPS);
            lease.ensure();
            check(copy.getVisibility() == View.GONE && fixed.getVisibility() == View.VISIBLE &&
                    bottom.getVisibility() == View.VISIBLE && wrapper.getVisibility() == View.VISIBLE,
                    "hide only the duplicate; retain fixed toolbar, bottom controls and wrapper");
            wrapper.setVisibility(View.INVISIBLE);
            wrapper.setVisibility(View.VISIBLE);
            check(copy.getVisibility() == View.GONE, "host making its wrapper visible cannot reveal the duplicate");
            lease.close();
            check(copy.getVisibility() == View.VISIBLE && fixed.nativeCalls == 0 && bottom.nativeCalls == 0,
                    "last close restores the duplicate alone");
            clean();
        }
        System.out.println("PASS exact list/recycler TaskBar ownership, layout rejection, wrapper transitions and fixed title isolation");
    }

    private static void modernLayout() throws Exception {
        ClassLoader loader = TaskBarContainer.class.getClassLoader();
        var legacy = new HomeScrollTitleSuppression.Contract(loader);
        var modern = new HomeScrollTitleSuppression.Contract(loader, true);
        for (int cycle = 0; cycle < 20; cycle++) {
            var bar = new TaskBarContainer();
            var parent = new RelativeLayout();
            parent.fixtureParent(bar);
            var host = new FrameLayout();
            host.fixtureParent(parent);
            var wrapper = new FrameLayout();
            wrapper.fixtureParent(host);
            bar.o = wrapper;
            var title = row(View.VISIBLE);
            title.fixtureParent(wrapper);
            bar.p = title;
            host.setId(0x7f0a047a);
            check(legacy.row(bar) == title && modern.row(bar) == null, "old layout only matches old contract");
            title.setId(0x7f0a163a);
            check(legacy.row(bar) == null && modern.row(bar) == null, "mixed layout is invalid");
            host.setId(0x7f0a046e);
            check(legacy.row(bar) == null && modern.row(bar) == title, "new layout only matches new contract");
            try { HomeScrollTitleSuppression.acquire(title, Owner.PINNED_GROUPS); throw new AssertionError("legacy path accepted new row"); }
            catch (IllegalArgumentException expected) { }
            Lease lease = modern.acquire(title, Owner.SIDE_PANEL);
            lease.ensure();
            title.setVisibility(View.INVISIBLE);
            check(title.getVisibility() == View.GONE && title.nativeCalls == 2, "modern checked row intercepted once");
            var other = row(View.VISIBLE);
            other.setId(title.getId());
            other.setVisibility(View.INVISIBLE);
            check(other.getVisibility() == View.INVISIBLE, "same ID unowned row passes through");
            title.failBefore = 1;
            expect(TitleHooks.BEFORE, lease::close);
            lease.close();
            check(title.getVisibility() == View.INVISIBLE, "modern close retries latest host request");
            clean();
        }
        System.out.println("PASS 20 modern title cycles: mixed layout refusal, unowned rows, retry and last request restoration");
    }

    public static void main(String[] args) throws Exception {
        android.os.Looper.getMainLooper();
        ownership(); wrapperAndNestedCalls(); failures(); capacityAndIdle(); boundaries(); layoutContract(); modernLayout(); clean();
        System.out.println("PASS actual HomeScrollTitleSuppression helper; native interception, pixels and device performance remain unverified");
    }
}
