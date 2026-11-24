"""Explicit deferred window detachment doubles: callbacks precede AttachInfo removal.

WindowManager.removeView success alone does not imply doDie/dispatchDetached completed.
No timers or platform scheduling are inferred; tests explicitly finish the detach.
"""


def upgrade(sources):
    view = "android/view/View.java"
    old = "void setWindowToken(android.os.IBinder token){windowToken=token;}"
    assert old in sources[view]
    sources[view] = sources[view].replace(old, """
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View view);
        void onViewDetachedFromWindow(View view);
    }
    private final java.util.List<OnAttachStateChangeListener> attachListeners = new java.util.ArrayList<>();
    public boolean fixtureFailAttachWatchRemove;
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener) { attachListeners.add(listener); }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener listener) {
        if (fixtureFailAttachWatchRemove) throw new IllegalStateException("attach listener removal fixture failure");
        attachListeners.remove(listener);
    }
    public int fixtureAttachWatches() { return attachListeners.size(); }
    public void fixtureDetach() {
        // AOSP dispatchDetachedFromWindow notifies listeners before mAttachInfo = null.
        if (windowToken != null) {
            for (var listener : java.util.List.copyOf(attachListeners)) listener.onViewDetachedFromWindow(this);
            windowToken = null;
        }
        WindowManagerGlobal.getInstance().fixtureRemove(this);
    }
    void setWindowToken(android.os.IBinder token) {
        boolean attached = windowToken != null;
        windowToken = token;
        if (!attached && token != null)
            for (var listener : java.util.List.copyOf(attachListeners)) listener.onViewAttachedToWindow(this);
    }
    """)
    window = "android/view/Window.java"
    sources[window] = sources[window].replace(
        "public void detachDecor(){decor.setWindowToken(null);}",
        "public void detachDecor(){decor.fixtureDetach();}",
    )
    manager = "android/view/WindowManagerImpl.java"
    sources[manager] = sources[manager].replace(
        "private final Window mParentWindow;public boolean fixtureDeferAttach;",
        "private final Window mParentWindow;public boolean fixtureDeferAttach, fixtureDeferDetach; public void fixtureDetach(View view){view.fixtureDetach();}",
    ).replace(
        "((View)a[0]).setWindowToken(null);WindowManagerGlobal.getInstance().fixtureRemove((View)a[0]);",
        "if (!fixtureDeferDetach) ((View)a[0]).fixtureDetach();",
    )
