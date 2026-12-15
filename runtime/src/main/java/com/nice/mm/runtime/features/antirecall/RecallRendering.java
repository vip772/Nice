package com.nice.mm.runtime.features.antirecall;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.platform.FeatureUi;
import com.nice.mm.runtime.platform.RecallBadge;
import com.nice.mm.runtime.platform.RecallRecords;
import java.lang.reflect.Field;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.chat.ChatBindingContract;
import static com.nice.mm.runtime.features.antirecall.RecallAccess.*;
/** Observe completed concrete item binds; no database work, dispatch or view-tree scan while scrolling. */
final class RecallRendering {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final RecallBadge badges;
    private final RecallBadge.ContentSelector selector;
    RecallRendering(FeatureContext context, Application application, RecallRecords records) throws Exception {
        this.context = context; ui = FeatureUi.open(context, application);
        badges = new RecallBadge(context, ui, records);
        ClassLoader loader = application.getClassLoader();
        Class<?> holder = Class.forName("com.tencent.mm.ui.chatting.viewitems.h0", false, loader);
        boolean modern = context.hostProfile() == HostProfile.V8080_3220;
        ChatBindingContract contract = modern ? new ChatBindingContract(loader) : null;
        Class<?> message = modern ? contract.message : Class.forName("com.tencent.mm.storage.e9", false, loader);
        RecallContent content = new RecallContent(context, loader);
        selector = content::select;
        Class<?> recyclerHolder = modern ? contract.item.getParameterTypes()[0] : Class.forName("vv5.s0", false, loader);
        Field itemView = modern ? contract.itemView : field(recyclerHolder, "itemView");
        Field model = modern ? contract.model : field(Class.forName("am5.d", false, loader), "d");
        Field wrappedMessage = modern ? contract.wrappedMessage : field(Class.forName("hn5.a", false, loader), "b");
        Field id = field(message, "field_msgId"), server = field(message, "field_msgSvrId");
        Field talker = field(message, "field_talker"), direction = field(message, "field_isSend"), type = field(message, "field_type");
        // Concrete item exit shared by full and payload binds; no adapter indexing.
        context.after(modern ? contract.item : method(Class.forName("xl5.g", false, loader), "h", recyclerHolder,
                Class.forName("vv5.c", false, loader), int.class, int.class, boolean.class, java.util.List.class), call -> {
            try {
                Object value = call.argument(1);
                Object row = itemView.get(call.argument(0));
                if (!(row instanceof View item)) return;
                Object nativeHolder = item.getTag();
                ViewGroup group = rowRoot(item);
                if (group == null) return;
                Object wrapped = model.getDeclaringClass().isInstance(value) ? model.get(value) : null;
                Object nativeMessage = wrapped == null ? null : wrappedMessage.get(wrapped);
                if (nativeMessage == null || !holder.isInstance(nativeHolder) || centered(type.getInt(nativeMessage))) {
                    badges.clear(group); return;
                }
                badges.bind(group, nativeHolder, selector,
                        (String) talker.get(nativeMessage), id.getLong(nativeMessage), server.getLong(nativeMessage),
                        direction.getInt(nativeMessage) == 1);
            } catch (Exception failure) { report(context, failure); }
        });
    }
    private static ViewGroup rowRoot(View item) {
        View current = item;
        for (int i = 0; i < 10; i++) {
            if (!(current.getParent() instanceof ViewGroup parent)) break;
            String name = parent.getClass().getName();
            if (name.contains("RecyclerView") || name.contains("ListView") || name.contains("ScrollView"))
                return current instanceof ViewGroup group ? group : null;
            current = parent;
        }
        return item instanceof ViewGroup group ? group : null;
    }
    private static boolean centered(int type) {
        return switch (type) { case 10000, 10002, 64, 570425393, 603979825, 285222674, 889192497, 922746929 -> true; default -> false; };
    }
    void refresh() { if (context.isActive()) ui.post(badges::refresh); }
}
