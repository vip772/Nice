package com.nice.mm.runtime.features.antirecall;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.platform.FeatureUi;
import com.nice.mm.runtime.platform.RecallBadge;
import com.nice.mm.runtime.platform.RecallRecords;
import java.lang.reflect.Field;
import static com.nice.mm.runtime.features.antirecall.RecallAccess.*;
/** Observe completed adapter binds; no database work, dispatch or view-tree scan while scrolling. */
final class RecallRendering {
    private final FeatureContext context;
    private final FeatureUi ui;
    private final RecallBadge badges;
    RecallRendering(FeatureContext context, Application application, RecallRecords records) throws Exception {
        this.context = context; ui = FeatureUi.open(context, application);
        badges = new RecallBadge(context, ui, records);
        ClassLoader loader = application.getClassLoader();
        Class<?> holder = Class.forName("com.tencent.mm.ui.chatting.viewitems.h0", false, loader);
        Class<?> message = Class.forName("com.tencent.mm.storage.e9", false, loader);
        Field content = field(holder, "clickArea");
        Class<?> adapter = Class.forName("com.tencent.mm.ui.chatting.adapter.k", false, loader);
        Class<?> recyclerHolder = Class.forName("vv5.s0", false, loader);
        Field items = field(adapter, "data"), itemView = field(recyclerHolder, "itemView");
        Field model = field(Class.forName("am5.d", false, loader), "d");
        Field wrappedMessage = field(Class.forName("hn5.a", false, loader), "b");
        Field id = field(message, "field_msgId"), server = field(message, "field_msgSvrId");
        Field talker = field(message, "field_talker"), direction = field(message, "field_isSend");
        context.after(method(Class.forName("com.tencent.mm.view.recyclerview.WxRecyclerAdapter", false, loader), "E0", recyclerHolder, int.class), call -> {
            if (!adapter.isInstance(call.receiver())) return;
            try {
                Object data = items.get(call.receiver());
                int position = ((Number) call.argument(1)).intValue();
                Object value = data instanceof java.util.List<?> list && position >= 0 && position < list.size() ? list.get(position) : null;
                Object row = itemView.get(call.argument(0));
                if (!(row instanceof ViewGroup group)) return;
                Object nativeHolder = group.getTag();
                Object wrapped = model.getDeclaringClass().isInstance(value) ? model.get(value) : null;
                Object nativeMessage = wrapped == null ? null : wrappedMessage.get(wrapped);
                Object target = holder.isInstance(nativeHolder) ? content.get(nativeHolder) : null;
                if (nativeMessage == null) { badges.clear(group); return; }
                badges.bind(group, target instanceof View view ? view : null,
                        (String) talker.get(nativeMessage), id.getLong(nativeMessage), server.getLong(nativeMessage),
                        direction.getInt(nativeMessage) == 1);
            } catch (Exception failure) { report(context, failure); }
        });
    }
    void refresh() { if (context.isActive()) ui.post(badges::refresh); }
}
