package com.nice.mm.ui

import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import com.nice.mm.runtime.config.GroupLeaveMonitorMedia
import org.json.JSONArray
import org.json.JSONObject

object GroupLeaveMonitorEditsChecks {
    private var assertions = 0
    private fun check(ok: Boolean, message: String) {
        assertions++
        if (!ok) throw AssertionError(message)
    }
    private fun defaults(): Map<String, Any> = S.ALL_SETTINGS.associate { it.id() to it.defaultValue() }
    private fun apply(values: Map<String, Any>, changes: Map<SettingKey<*>, Any>): Map<String, Any> =
        values + changes.mapKeys { it.key.id() }
    @JvmStatic fun main(args: Array<String>) {
        val initial = defaults()
        val fresh = newMonitorTemplate("fresh", "模板 1", initial)
        check(fresh.getString("promptType") == "text", "source initial prompt is text")
        check(fresh.getString("joinText") == S.DEFAULT_JOIN_TEXT, "source join text copied")
        check(fresh.getString("leftText") == S.DEFAULT_LEFT_TEXT, "source left text copied")
        check(fresh.getString("joinCardTitle") == S.JOIN_CARD_TITLE.defaultValue(), "source card title copied")
        check(fresh.getString("leftCardDesc") == S.LEFT_CARD_DESC.defaultValue(), "source card description copied")
        check(fresh.getString("mediaMode") == "custom" && fresh.getString("delayMode") == "custom", "source custom modes copied")
        check(fresh.getBoolean("joinEnabled") && fresh.getBoolean("leftEnabled"), "source event defaults copied")
        for ((field, _) in monitorMediaKeys) check(fresh.getJSONArray(field).length() == 0, "nested media remains array: $field")
        for ((field, key) in monitorDelayKeys) check(fresh.getInt(field) == key.defaultValue(), "source delay copied: $field")
        val a = "nice-media:" + "a".repeat(64) + ".png"
        val b = "nice-media:" + "b".repeat(64) + ".png"
        val custom = initial + mapOf(
            S.JOIN_TEXT.id() to "changed global", S.JOIN_IMAGES.id() to JSONArray().put(a).put(a).toString(),
            S.JOIN_REPLY_ENABLE.id() to false, S.IMAGE_DELAY_MS.id() to 321, S.JOIN_FAVORITES.id() to "7|7,2",
        )
        val copied = newMonitorTemplate("copied", "复制", custom)
        check(copied.getString("joinText") == "changed global", "current global content copied")
        check(!copied.getBoolean("joinEnabled"), "current global event option copied")
        check(copied.getInt("imageDelayMs") == 321, "current global stage delay copied")
        check(copied.getJSONArray("joinImages").toString() == JSONArray().put(a).put(a).toString(), "media order/duplicates copied as array")
        check(copied.getString("joinFavorites") == "7|7,2", "favorite text order/duplicates copied")
        check(custom[S.JOIN_IMAGES.id()] is String, "global media stays encoded string")
        check(!copied.has("delaySeconds"), "no template initial delay")

        val group = MonitorReplyTarget("room@chatroom", false)
        val root = JSONObject().put("room@chatroom", JSONObject().put("joinText", "old").put("leftText", "old-left").put("joinImages", JSONArray().put(a)))
            .put("other@chatroom", JSONObject().put("leftText", "other"))
        val original = initial + (S.GROUP_OVERRIDES.id() to root.toString())
        val newer = apply(original, group.patch(original, "leftText", "concurrent-left"))
        val mediaApplied = apply(newer, group.patch(newer, "joinImages", JSONArray().put(b)))
        check(group.read(mediaApplied)!!.getString("leftText") == "concurrent-left", "late media result keeps concurrent text edit")
        check(group.read(mediaApplied)!!.getString("joinText") == "old", "field patch preserves unrelated text")
        check(group.read(mediaApplied)!!.getJSONArray("joinImages").getString(0) == b, "late media targets intended field")
        check(monitorObject(mediaApplied.getValue(S.GROUP_OVERRIDES.id()) as String).getJSONObject("other@chatroom").getString("leftText") == "other", "other group is preserved")
        check(group.read(original)!!.getString("leftText") == "old-left", "input snapshot is not mutated")
        val inherited = apply(mediaApplied, group.patch(mediaApplied, "joinText", null))
        check(!group.read(inherited)!!.has("joinText"), "inherit clears only selected field")
        check(group.read(inherited)!!.getString("leftText") == "concurrent-left", "inherit keeps other overrides")
        val empty = apply(initial, group.patch(initial, "joinText", null))
        check(!monitorObject(empty.getValue(S.GROUP_OVERRIDES.id()) as String).has(group.id), "no empty ghost override on inherit")

        val templateA = fresh.apply { put("id", "A"); put("leftText", "current-A") }
        val templateB = newMonitorTemplate("B", "B", initial)
        val reordered = initial + (S.REPLY_TEMPLATES.id() to JSONArray().put(templateB).put(templateA).toString())
        val targetA = MonitorReplyTarget("A", true)
        val patched = apply(reordered, targetA.patch(reordered, "joinImages", JSONArray().put(b)))
        check(targetA.read(patched)!!.getString("leftText") == "current-A", "template identity patch keeps latest text after reordering")
        check(MonitorReplyTarget("B", true).read(patched)!!.getJSONArray("joinImages").length() == 0, "template patch never edits old array index")
        try { targetA.patch(initial, "joinText", "late"); throw AssertionError("deleted template resurrected") }
        catch (_: IllegalStateException) { assertions++ }

        val shared = original + mapOf(S.JOIN_IMAGES.id() to JSONArray().put(a).toString(), S.REPLY_TEMPLATES.id() to JSONArray().put(templateB.put("leftImages", JSONArray().put(b))).toString())
        val projected = group.withoutMedia(shared, "joinImages")
        check(group.read(projected)!!.getJSONArray("joinImages").length() == 0, "replacement projection clears target field")
        check(GroupLeaveMonitorMedia.referenceIds(projected) == setOf(a.removePrefix("nice-media:"), b.removePrefix("nice-media:")), "references retained in other fields/templates still count")
        check(group.read(shared)!!.getJSONArray("joinImages").length() == 1, "worker projection leaves original configuration intact")

        val bound = reordered + mapOf(
            S.NOTICE_GROUPS.id() to "room@chatroom|other@chatroom", S.LISTEN_GROUPS.id() to "room@chatroom|other@chatroom",
            S.JOIN_DISABLED_GROUPS.id() to "room@chatroom", S.LEFT_DISABLED_GROUPS.id() to "room@chatroom|other@chatroom",
            S.GROUP_OVERRIDES.id() to root.toString(),
            S.REPLY_TEMPLATE_BINDINGS.id() to JSONArray()
                .put(JSONObject().put("groupId", "room@chatroom").put("label", "room").put("templateId", "A"))
                .put(JSONObject().put("groupId", "other@chatroom").put("label", "other").put("templateId", "B")).toString(),
        )
        val deletedTemplate = apply(bound, monitorDeleteTemplate(bound, "A"))
        check(monitorArray(deletedTemplate.getValue(S.REPLY_TEMPLATES.id()) as String).length() == 1, "template deletion removes selected identity")
        val retainedBinding = monitorArray(deletedTemplate.getValue(S.REPLY_TEMPLATE_BINDINGS.id()) as String)
        check(retainedBinding.length() == 1 && retainedBinding.getJSONObject(0).getString("templateId") == "B", "template deletion cleans only its bindings atomically")
        val groupChanges = monitorDeleteGroup(bound, "room@chatroom")
        check(S.NOTICE_GROUPS !in groupChanges, "deleting monitored reply group does not alter notice list")
        val deletedGroup = apply(bound, groupChanges)
        check(deletedGroup[S.NOTICE_GROUPS.id()] == bound[S.NOTICE_GROUPS.id()], "notice list survives listener deletion")
        check(deletedGroup[S.LISTEN_GROUPS.id()] == "other@chatroom", "listener deletion preserves other listeners")
        check(deletedGroup[S.JOIN_DISABLED_GROUPS.id()] == "", "listener deletion clears own join disabled entry")
        check(deletedGroup[S.LEFT_DISABLED_GROUPS.id()] == "other@chatroom", "listener deletion preserves other left disabled entries")
        check(!monitorObject(deletedGroup.getValue(S.GROUP_OVERRIDES.id()) as String).has("room@chatroom"), "listener deletion clears own override")
        check(monitorArray(deletedGroup.getValue(S.REPLY_TEMPLATE_BINDINGS.id()) as String).length() == 1, "listener deletion clears own binding")
        val upsert = monitorArray(monitorBindGroups(bound, linkedMapOf("room@chatroom" to "updated", "new@chatroom" to "new"), "B"))
        check(upsert.length() == 3, "batch bind upserts selected and keeps unselected groups")
        check(upsert.getJSONObject(0).getString("templateId") == "B" && upsert.getJSONObject(0).getString("label") == "updated", "batch binding uses actual selected template identity and label")
        try { monitorBindGroups(initial, mapOf("g" to "g"), "missing"); throw AssertionError("missing template accepted") }
        catch (_: IllegalArgumentException) { assertions++ }

        val ordered = monitorIds(" 7 | 7,2 ")
        check(ordered == listOf("7", "7", "2"), "opening favorite selection preserves order/duplicates while trimming")
        check(monitorToggleFavorite(ordered, "3") == listOf("7", "7", "2", "3"), "new favorite appends without rewriting existing sequence")
        check(monitorToggleFavorite(ordered, "2") == listOf("7", "7"), "explicit toggle removes only intended identity")
        check(monitorToggleFavorite(ordered, "7") == listOf("2"), "explicit untoggle removes selected copies of that identity")
        check(monitorFavoriteChecked(listOf("0007", "7"), "7"), "equivalent positive long IDs display selected")
        check(monitorToggleFavorite(List(64) { "7" }, "2") == null, "65th favorite is rejected whole")
        val pageInput = listOf("outside", "1", "1", "2")
        check(monitorToggleFavoritePage(pageInput, listOf("1", "2")) == listOf("outside"), "cancel page removes every selected page identity but preserves order")
        check(monitorToggleFavoritePage(listOf("outside", "outside"), listOf("1", "2")) == listOf("outside", "outside", "1", "2"), "select page appends missing IDs and preserves outside duplicates")
        val fullInput = List(60) { "outside-$it" }
        check(monitorToggleFavoritePage(fullInput, listOf("1", "2", "3", "4", "5")) == null, "page addition over 64 is rejected atomically")
        check(fullInput.size == 60 && "1" !in fullInput, "overflow refusal leaves selected snapshot untouched")
        check(ordered == listOf("7", "7", "2"), "favorite input is never mutated")
        check(monitorRemoveMedia(JSONArray().put(a).put(b).put(a).toString(), 2, a) == JSONArray().put(a).put(b).toString(), "ordered duplicate media removal uses actual occurrence")
        check(monitorRemoveMedia(JSONArray().put(b).put(a).toString(), 0, a) == JSONArray().put(b).put(a).toString(), "stale remove never deletes another attachment")
        println("PASS $assertions actual UI edit checks: source template cloning; latest field patches by stable identity; replacement projection; atomic template/group cleanup and independent notice list; binding upsert; favorite order/duplicates; stale media removal")
    }
}
