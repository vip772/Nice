package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
import java.lang.reflect.Method
internal data class SnsForwardNativeMediaMethods(val imageManager: Method?, val imageDownload: Method?, val videoService: Method?,
    val videoDownload: Method?, val videoFullPath: Method?, val videoFinishedPath: Method?, val videoThumbPath: Method?)
internal class SnsForwardNativeMediaLocator(private val host: ForwardHost) {
    fun locate(context: FeatureContext, logger: (String, Throwable?) -> Unit) = SnsForwardNativeMediaMethods(
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->Gj()Lcom/tencent/mm/plugin/sns/model/n0;"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/n0;->d(Lpc5/jp4;ILmh4/s0;Lcom/tencent/mm/storage/r7;)Z"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->Tj()Lcom/tencent/mm/plugin/sns/model/t7;"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/t7;->m(Lpc5/jp4;ILjava/lang/String;ZZILjava/lang/String;)Z"),
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/j7;->o(Ljava/lang/String;Lpc5/jp4;)Ljava/lang/String;"),
        null,
        host.targets.exact("Lcom/tencent/mm/plugin/sns/model/j7;->q(Lpc5/jp4;)Ljava/lang/String;"))
}
