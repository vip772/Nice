package com.nice.mm.runtime.host.monet;

import android.view.View;
import java.util.concurrent.atomic.AtomicInteger;

/** Test bridge deliberately colocated with the package-private Monet owner contract. */
public final class MonetHandoffBatchChecks {
    private MonetHandoffBatchChecks() { }

    public static final class Owner implements MonetSurfaceHandoff.Owner {
        private final AtomicInteger refreshes = new AtomicInteger();
        @Override public void releaseBackground(View view) { }
        @Override public void releaseBars(android.app.Activity activity) { }
        @Override public void refresh(View view) { refreshes.incrementAndGet(); }
        public int refreshCount() { return refreshes.get(); }
    }

    public static void bind(View view, Owner owner) { MonetSurfaceHandoff.bind(view, owner); }
}
