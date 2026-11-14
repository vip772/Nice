package com.nice.mm.review

import com.nice.mm.runtime.features.transfer.TransferMessageParser as CurrentTransfer
import com.nice.mm.review.baseline.transfer.TransferMessageParser as BaselineTransfer
import com.nice.mm.runtime.host.payment.RedPacketParser as CurrentPacket
import com.nice.mm.review.baseline.payment.RedPacketParser as BaselinePacket
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Compare the accepted source and optimized parsers, including malformed input semantics. */
fun main() {
    var packetCases = 0
    val tags = listOf("description", "des", "exclusive_recv_username", "fromusername", "headimgurl",
        "memo", "nativeurl", "remark", "scene_id", "sceneid", "sendertitle", "wishing", "wording",
        "custom_tag", "unknown", "x|y", "[", "", "UPPER")
    val contents = mutableListOf<String?>(null, "", "ordinary text", "<broken>")
    for (tag in tags) for (value in listOf("", "hello", "甲&乙", "a\nb", "<![CDATA[hello]]>",
            "<![CDATA[a\nb]]>", "<![CDATA[legacy]>", "  spaced  ")) {
        contents += "<$tag>$value</$tag>"
        contents += "room:\n<$tag>$value</$tag><$tag>later</$tag>"
        contents += "<${tag.uppercase()}>$value</${tag.uppercase()}>"
        contents += "<$tag attr='1'>$value</$tag>"
    }
    for (xml in contents) for (tag in tags + listOf<String?>(null)) {
        check(CurrentPacket.getXmlParamByTag(xml, tag) == BaselinePacket.getXmlParamByTag(xml, tag)) {
            "Redpacket parse mismatch: tag=$tag xml=$xml"
        }
        packetCases++
    }
    for (xml in contents) {
        check(CurrentPacket.redPacketKeywordText(xml) == BaselinePacket.redPacketKeywordText(xml))
        for (words in listOf("hello", "甲|乙", "红包", "", "missing,spaced"))
            check(CurrentPacket.containsKeyword(xml, words) == BaselinePacket.containsKeyword(xml, words))
        for (url in listOf<String?>(null, "wxpay://receive?sceneid=1005", "scene_id=7&other=1", ""))
            check(CurrentPacket.getLuckyMoneySceneId(xml, "room@chatroom", url) ==
                BaselinePacket.getLuckyMoneySceneId(xml, "room@chatroom", url))
    }

    val transferXml = mutableListOf<String?>(null, "", "text", "<wcpayinfo/>", "room:\n<broken>")
    val random = Random(1048L)
    val transactionTags = listOf("transcationid", "transactionid", "transaction_id")
    val transferTags = listOf("transferid", "transfer_id", "trans_id")
    val payerTags = listOf("payer_username", "payerusername", "fromusername")
    val receiverTags = listOf("receiver_username", "receiverusername", "tousername")
    val fees = listOf("", "<total_fee>250</total_fee><feedesc>999元</feedesc>",
        "<feederval>75</feederval>", "<total_fee>bad</total_fee><feederval>123</feederval>",
        "<total_fee>-2147483648</total_fee>", "<total_fee>2147483647</total_fee>",
        "<total_fee>2147483648</total_fee><feedesc>￥2.55</feedesc>",
        "<feedesc><![CDATA[￥12.34]]></feedesc>", "<feedesc>1.2.3元</feedesc>",
        "<feedesc>0.009元</feedesc>", "<feedesc>" + "9".repeat(350) + "</feedesc>")
    fun choose(values: List<String>) = values[random.nextInt(values.size)]
    fun tagged(name: String, value: String) = "<$name>$value</$name>"
    repeat(700) { index ->
        var xml = "<msg><appmsg><wcpayinfo>" +
            tagged(choose(transactionTags), "tx$index") + tagged(choose(transferTags), "id$index") +
            tagged(choose(payerTags), "payer") + tagged(choose(receiverTags), "receiver") +
            tagged(if (index % 2 == 0) "transfer_attach" else "transferattach", "attach") +
            tagged("invalidtime", if (index % 3 == 0) "bad" else "123") +
            tagged("paysubtype", choose(listOf("", "1", "3", "7", "21", "27"))) + choose(fees) +
            "</wcpayinfo></appmsg></msg>"
        when (index % 5) {
            0 -> xml = "sender:\n$xml"
            1 -> xml = xml.uppercase()
            2 -> xml = xml.replace(">payer<", "><![CDATA[payer]]><")
            3 -> xml = xml.replace("<wcpayinfo>", "<wcpayinfo attr='x'>\n")
        }
        transferXml += xml
    }
    for (tag in transactionTags + transferTags + payerTags + receiverTags +
            listOf("invalidtime", "total_fee", "feederval", "feedesc", "paysubtype", "transfer_attach", "transferattach")) {
        transferXml += "<wcpayinfo><transferid>base</transferid>" + tagged(tag, "\n<![CDATA[2.55]]>\n") + "</wcpayinfo>"
    }
    fun sameTransfer(xml: String?) {
        for (fallback in listOf<String?>(null, "fallback")) {
            val current = CurrentTransfer.parse(xml, fallback)
            val baseline = BaselineTransfer.parse(xml, fallback)
            check(current?.toString() == baseline?.toString()) { "Transfer parse mismatch: $xml\n$current\n$baseline" }
            check(current?.pending == baseline?.pending)
            check(CurrentTransfer.isLikelyTransferText(xml) == BaselineTransfer.isLikelyTransferText(xml))
        }
    }
    transferXml.forEach(::sameTransfer)
    val pool = Executors.newFixedThreadPool(4)
    try {
        val futures = (0 until 8).map { worker -> pool.submit(Callable {
            repeat(50) { sameTransfer(transferXml[(worker * 50 + it) % transferXml.size]) }
        }) }
        futures.forEach { it.get() }
    } finally { pool.shutdownNow() }
    println("PASS baseline/current parser equivalence: $packetCases XML/tag pairs, ${transferXml.size * 2} transfer/fallback pairs, keyword/scene cases and 400 concurrent transfer reads; no mutable matcher or message cache")
}
