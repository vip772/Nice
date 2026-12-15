package com.nice.mm.runtime.host.media;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.reflect.Method;

public final class AutoOriginalImageRuntime {
    private AutoOriginalImageRuntime() { }
    public static void install(FeatureContext context, Application application) throws Exception {
        MediaBindings.requireHost(context, com.nice.mm.core.host.HostCapability.AUTO_ORIGINAL_IMAGE);
        ClassLoader loader = application.getClassLoader();
        Method album = MediaBindings.method(MediaBindings.type(loader,
                "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI"), "onCreate", void.class, Bundle.class);
        Method preview = MediaBindings.method(MediaBindings.type(loader,
                "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI"), "onCreate", void.class, Bundle.class);
        for (Method target : new Method[]{album, preview}) context.modify(target, call -> {
            if (call.receiver() instanceof Activity activity && MediaBindings.chatSend(activity, 3) && context.isActive()) {
                activity.getIntent().putExtra("key_send_raw_image", true);
                activity.getIntent().putExtra("send_raw_img", true);
            }
            return call.proceed();
        });
    }
}
