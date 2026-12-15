package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
import java.lang.reflect.Method
internal data class SnsForwardNativeMediaMethods(val imageManager: Method?, val imageDownload: Method?, val videoService: Method?,
    val videoDownload: Method?, val videoFullPath: Method?, val videoFinishedPath: Method?, val videoThumbPath: Method?)
internal class SnsForwardNativeMediaLocator(private val host: ForwardHost) {
    private val current = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val media = if (current) "gd5/bs4" else "pc5/jp4"
    fun locate(context: FeatureContext, logger: (String, Throwable?) -> Unit) = SnsForwardNativeMediaMethods(
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->${if (current) "jk" else "Gj"}()Lcom/tencent/mm/plugin/sns/model/n0;"),
        host.targets.exact(if (current) "Lcom/tencent/mm/plugin/sns/model/n0;->d(Lgd5/bs4;ILcom/tencent/mm/plugin/sns/data/s0;Lcom/tencent/mm/storage/s7;)Z"
            else "Lcom/tencent/mm/plugin/sns/model/n0;->d(Lpc5/jp4;ILmh4/s0;Lcom/tencent/mm/storage/r7;)Z"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->${if (current) "wk" else "Tj"}()Lcom/tencent/mm/plugin/sns/model/${if (current) "s7" else "t7"};"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/${if (current) "s7" else "t7"};->m(L$media;ILjava/lang/String;ZZILjava/lang/String;)Z"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/j7;->o(Ljava/lang/String;L$media;)Ljava/lang/String;"),
        null,
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/j7;->q(L$media;)Ljava/lang/String;"))
}
