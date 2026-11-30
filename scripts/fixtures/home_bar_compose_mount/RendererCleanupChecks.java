package com.nice.mm.host.homebar;

import androidx.compose.runtime.Composition;
import androidx.compose.ui.platform.AbstractComposeView;
import androidx.compose.ui.platform.ComposeView;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelStore;
import android.view.ViewGroup;
import com.nice.mm.runtime.host.homebar.HomeBarUi;
import java.lang.reflect.Proxy;
import sun.misc.Unsafe;

/** Execute the freshly compiled production renderer's close contract without native drawing. */
public final class RendererCleanupChecks {
    private static void set(Object target, String name, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    public static final class TrackedViewModel extends ViewModel {
        boolean cleared;
        @Override protected void onCleared() { cleared = true; }
    }

    public static final class Session {
        public final ComposeHomeBar renderer;
        public final ComposeView composeView;
        public final ViewGroup parent;
        public final HomeBarHostView hostView;
        public final TrackedViewModel viewModel;
        private final ViewModelStore viewModelStore;
        private int outstanding;
        private int compositionDisposals;
        private int destroyedEvents;

        Session(HomeBarCompositionEngine engine) throws Exception {
            var unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            var unsafe = (Unsafe) unsafeField.get(null);
            // Initialization/rendering is checked separately. Only bypass native view construction.
            renderer = (ComposeHomeBar) unsafe.allocateInstance(ComposeHomeBar.class);
            composeView = (ComposeView) unsafe.allocateInstance(ComposeView.class);
            // Unsafe bypasses ViewGroup field initializers; real Compose disposal still traverses
            // ComposeView's children even when no Android drawing or attachment is performed.
            set(composeView, "children", new java.util.ArrayList<android.view.View>());
            if (composeView.getChildCount() != 0 || composeView.getChildAt(0) != null)
                throw new AssertionError("Unconstructed ComposeView platform child lookup does not match Android");
            parent = new ViewGroup();
            hostView = new HomeBarHostView(new android.content.Context(),
                    new HomeBarDrawGuard(() -> true, failure -> kotlin.Unit.INSTANCE));
            hostView.attachView(composeView);
            parent.attachView(hostView);
            var disposed = new boolean[1];
            var composition = (Composition) Proxy.newProxyInstance(
                    Composition.class.getClassLoader(), new Class<?>[] {Composition.class},
                    (self, method, args) -> switch (method.getName()) {
                        case "dispose" -> { compositionDisposals++; disposed[0] = true; yield null; }
                        case "isDisposed" -> disposed[0];
                        case "getHasInvalidations" -> false;
                        default -> null;
                    });
            set(composeView, "composition", composition);

            var callbacks = (HomeBarUi.Callbacks) Proxy.newProxyInstance(
                    HomeBarUi.class.getClassLoader(), new Class<?>[] {HomeBarUi.Callbacks.class},
                    (self, method, args) -> switch (method.getName()) {
                        case "active" -> true;
                        case "reserve" -> {
                            outstanding++;
                            yield new AutoCloseable() {
                                boolean closed;
                                public void close() { if (!closed) { closed = true; outstanding--; } }
                            };
                        }
                        case "longPress" -> false;
                        default -> null;
                    });
            var resources = new RenderResources(callbacks);
            resources.bitmap(2, 2); // Actual production allocation/permit bookkeeping; Bitmap body is a double.
            var lifecycle = LifecycleRegistry.createUnsafe(renderer);
            set(renderer, "registry", lifecycle);
            lifecycle.addObserver((LifecycleEventObserver) (owner, event) -> {
                if (event == Lifecycle.Event.ON_DESTROY) destroyedEvents++;
            });
            lifecycle.setCurrentState(Lifecycle.State.CREATED);
            viewModelStore = new ViewModelStore();
            viewModel = new TrackedViewModel();
            viewModelStore.put("home-bar", viewModel);
            set(renderer, "viewModelStore", viewModelStore);
            set(renderer, "composeView", composeView);
            set(renderer, "hostView", hostView);
            if (renderer.view() != hostView) throw new AssertionError("Runtime mount is not the guarded outer host");
            set(renderer, "resources", resources);
            set(renderer, "compositionEngine", engine);
            set(renderer, "callbacks", callbacks);
            set(renderer, "pendingIconDisposals", new java.util.ArrayList<HomeBarUi.IconBitmap>());
            set(renderer, "pendingIconGroups", new java.util.IdentityHashMap<java.util.Map<String, HomeBarUi.IconBitmap>, kotlin.Unit>());
            set(renderer, "customIcons$delegate", androidx.compose.runtime.SnapshotStateKt.mutableStateOf(
                    java.util.Map.<String, HomeBarUi.IconBitmap>of(),
                    androidx.compose.runtime.SnapshotStateKt.structuralEqualityPolicy()));
            // CREATED/paused compositions may receive consecutive results without an apply.
            // Exercise the production update path: replacement must release the unapplied group.
            var first = new HomeBarUi.IconBitmap(android.graphics.Bitmap.createBitmap(2, 2,
                    android.graphics.Bitmap.Config.ARGB_8888), callbacks.reserve(16));
            var second = new HomeBarUi.IconBitmap(android.graphics.Bitmap.createBitmap(2, 2,
                    android.graphics.Bitmap.Config.ARGB_8888), callbacks.reserve(16));
            renderer.updateIcons(java.util.Map.of("first", first));
            renderer.updateIcons(java.util.Map.of("second", second));
            if (!first.bitmap().isRecycled() || second.bitmap().isRecycled() || outstanding != 2)
                throw new AssertionError("Consecutive PNG delivery retained an unapplied group");
            renderer.updateIcons(java.util.Map.of());
            if (!second.bitmap().isRecycled() || outstanding != 1)
                throw new AssertionError("Clearing unapplied PNGs did not restore the graphics baseline");
        }

        private void assertPlatformCleanup(String phase, int expectedChildren) {
            if (renderer.getLifecycle().getCurrentState() != Lifecycle.State.DESTROYED || destroyedEvents != 1)
                throw new AssertionError(phase + ": production lifecycle was not destroyed exactly once");
            if (!viewModel.cleared || !viewModelStore.keys().isEmpty())
                throw new AssertionError(phase + ": production ViewModelStore was not cleared");
            if (compositionDisposals != 1 || composeView.getHasComposition())
                throw new AssertionError(phase + ": disposeComposition count=" + compositionDisposals
                        + ", hasComposition=" + composeView.getHasComposition());
            if (parent.getChildCount() != expectedChildren || hostView.getParent() != (expectedChildren == 0 ? null : parent)
                    || renderer.view() != hostView || composeView.getParent() != hostView || hostView.getChildCount() != 1)
                throw new AssertionError(phase + ": guarded outer host removal/identity state is incorrect");
        }

        public void closeWithParentFailure() {
            parent.failRemoveOnce = true;
            try {
                renderer.close();
                throw new AssertionError("Production renderer hid a parent-removal failure");
            } catch (IllegalStateException expected) {
                // The failed remove is retryable; graphics and engine remain owned below.
            }
            assertPlatformCleanup("failed close", 1);
            if (renderer.cleanupComplete() || outstanding != 1)
                throw new AssertionError("Production renderer released graphics after failed parent removal");
        }

        public void pending() {
            renderer.close();
            assertPlatformCleanup("pending close", 0);
            if (renderer.cleanupComplete() || outstanding != 1)
                throw new AssertionError("Production renderer released graphics before actual engine termination");
        }

        public void complete() {
            renderer.close();
            assertPlatformCleanup("completed close", 0);
            if (!renderer.cleanupComplete() || outstanding != 0)
                throw new AssertionError("Production renderer did not release after actual engine termination");
            renderer.close();
            if (outstanding != 0 || compositionDisposals != 1 || parent.getChildCount() != 0)
                throw new AssertionError("Repeated renderer close double-released or remounted resources");
        }
    }
    public static Session create(HomeBarCompositionEngine engine) throws Exception { return new Session(engine); }
    private RendererCleanupChecks() { }
}
