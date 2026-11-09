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
/** One shared native binding observation, no database work or view-tree scan while scrolling. */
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
        Field root = field(holder, "convertView"), content = field(holder, "clickArea");
        Field id = field(message, "field_msgId"), server = field(message, "field_msgSvrId");
        Field talker = field(message, "field_talker"), direction = field(message, "field_isSend");
        context.after(method(Class.forName("com.tencent.mm.ui.chatting.viewitems.b0", false, loader), "o", holder,
                Class.forName("gk5.d", false, loader), String.class, message), call -> {
            try {
                Object row = root.get(call.argument(0)), target = content.get(call.argument(0)), nativeMessage = call.argument(3);
                if (row instanceof ViewGroup group) badges.bind(group, target instanceof View view ? view : null,
                        (String) talker.get(nativeMessage), id.getLong(nativeMessage), server.getLong(nativeMessage),
                        direction.getInt(nativeMessage) == 1);
            } catch (Exception failure) { report(context, failure); }
        });
    }
    void refresh() { if (context.isActive()) ui.post(badges::refresh); }
}
