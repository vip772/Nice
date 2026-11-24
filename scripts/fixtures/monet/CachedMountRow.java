package fixture;

/** Non-module native-looking row double; count only the production traversal's child probes. */
public final class CachedMountRow extends android.view.ViewGroup {
    public int childCountReads;
    public CachedMountRow(android.content.Context context) { super(context); }
    @Override public int getChildCount() { childCountReads++; return super.getChildCount(); }
}
