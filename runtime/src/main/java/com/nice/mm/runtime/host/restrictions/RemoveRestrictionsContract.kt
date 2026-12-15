package com.nice.mm.runtime.host.restrictions

import com.nice.mm.core.host.HostProfile

/** Exact declarations; selecting a build never parses another build's obfuscated classes. */
internal data class RemoveRestrictionsContract(
    val typing: String,
    val occupancyOwner: String,
    val quoteGuard: String,
    val eventResult: String,
    val forwardLimit: String,
    val forwardConfiguration: String,
    val componentIntent: String,
) {
    companion object {
        fun forProfile(profile: HostProfile): RemoveRestrictionsContract = when (profile) {
            HostProfile.V8078_3180 -> RemoveRestrictionsContract(
                "Lcom/tencent/mm/ui/chatting/component/cn;->u0(I)V",
                "pq/b",
                "Lcom/tencent/mm/ui/chatting/viewitems/nq;->g(Lgk5/d;Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/plugin/msgquote/model/MsgQuoteItem;)Z",
                "fm.g10",
                "Lcom/tencent/mm/ui/transmit/SelectConversationUI;->s8(Z)Z",
                "Lsr5/d5;->F7()Lof5/a;",
                "Lao5/o;->getIntent()Landroid/content/Intent;",
            )
            HostProfile.V8080_3220 -> RemoveRestrictionsContract(
                "Lcom/tencent/mm/ui/chatting/component/nn;->u0(I)V",
                "sq/b",
                "Lcom/tencent/mm/ui/chatting/viewitems/sq;->g(Lwk5/d;Lcom/tencent/mm/storage/f9;Lcom/tencent/mm/plugin/msgquote/model/MsgQuoteItem;)Z",
                "im.b10",
                "Lcom/tencent/mm/ui/transmit/SelectConversationUI;->M8(Z)Z",
                "Lls5/h5;->J7()Leg5/a;",
                "Lro5/o;->getIntent()Landroid/content/Intent;",
            )
            else -> error("Unsupported remove restrictions host profile")
        }
    }
}
