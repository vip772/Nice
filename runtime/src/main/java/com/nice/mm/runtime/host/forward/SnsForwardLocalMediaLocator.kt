package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
import java.lang.reflect.Method
internal data class SnsForwardLocalMediaMethods(val snsRoot: Method?, val mediaDirectory: Method?, val bigImageName: Method?, val videoPath: Method?)
internal class SnsForwardLocalMediaLocator(private val host: ForwardHost) {
    private val current = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    fun locate(context: FeatureContext, logger: (String, Throwable?) -> Unit) = SnsForwardLocalMediaMethods(
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->${if (current) "Hj" else "ej"}()Ljava/lang/String;"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/j6;->d(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"),
        host.targets.exact(if (current) "Lcom/tencent/mm/plugin/sns/data/a1;->J(Lgd5/bs4;)Ljava/lang/String;"
            else "Lmh4/z0;->J(Lpc5/jp4;)Ljava/lang/String;"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/j7;->p(L${if (current) "gd5/bs4" else "pc5/jp4"};)Ljava/lang/String;"))
}
