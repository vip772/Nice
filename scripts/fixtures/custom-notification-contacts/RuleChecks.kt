// Appended to unchanged production draft/member helper declarations by the local runner.
fun runNotificationRuleChecks() {
    var assertions = 0
    fun expect(value: Boolean, message: String) { check(value) { message }; assertions++ }
    val original = S.newRule("room@chatroom", "群聊", true, false)
    val group = NotificationDraft.from(original).withFlag("enabled", false)
        .withFlag("blockAtAll", true).withFlag("blockAtMe", true).copy(
            ringtone = "nice-media:" + "a".repeat(64) + ".ogg",
            onlyMembers = "member0000", blockMembers = "member0001",
            muteStart = "22:01:02", muteEnd = "06:02:03",
        ).rule()
    val batch = NotificationDraft.batch()
    expect(batch.flag("enabled"), "source batch enable defaults to true")
    expect(batch.applyTo(group, emptyList()) == group, "no applied fields leaves whole rule intact")
    val enabled = batch.applyTo(group, listOf("enabled"))
    expect(enabled.enabled() && NotificationDraft.from(enabled).withFlag("enabled", false).rule() == group,
        "enable-only batch preserves all unrelated fields, ringtone and member lists")
    for (field in notificationFlags) {
        val before = NotificationDraft.from(group)
        val changed = before.withFlag(field.id, !before.flag(field.id)).applyTo(group, listOf(field.id))
        expect(NotificationDraft.from(changed).withFlag(field.id, before.flag(field.id)).rule() == group,
            "single-field batch ${field.id} preserves all unselected fields")
    }
    val privateRule = S.newRule("friend", "好友", false, false)
    val officialRule = S.newRule("gh_public", "公众号", false, true)
    val at = batch.withFlag("blockAtAll", true).withFlag("blockAtMe", true)
    for (rule in listOf(privateRule, officialRule)) {
        expect(at.applyTo(rule, listOf("blockAtAll", "blockAtMe")) == rule, "group @ flags never alter private or official rules")
    }
    val muted = batch.withFlag("muteEnable", true).copy(muteStart = "01:02", muteEnd = "03:04")
        .applyTo(group, listOf("muteEnable"))
    expect(muted.muteEnable() && muted.muteStart() == "01:02:00" && muted.muteEnd() == "03:04:00", "batch mute applies normalized times together")
    expect(batch.copy(muteStart = "01:02", muteEnd = "03:04").applyTo(group, listOf("sound")).muteStart() == group.muteStart(),
        "unapplied mute times remain untouched")
    val toggled = NotificationDraft.from(group).withFlag("enabled", true).rule()
    expect(toggled.enabled() && NotificationDraft.from(toggled).withFlag("enabled", false).rule() == group,
        "immediate list switch changes only enabled state")

    val member = NotificationMember("member0000", "同名成员", emptyList())
    val selected = notificationMemberRules(emptyList(), member, true)
    expect(selected == member.id, "picker saves raw source member identity")
    expect(S.memberRuleMatches(selected, member.id, member.name, ""), "selected member still matches runtime rules")
    expect(!S.memberRuleMatches(selected, "member0999", member.name, ""), "same nickname does not select another member")
    expect(S.memberRuleMatches("${member.id}:${member.name}", "member0999", member.name, ""),
        "pre-fix id:name entry reproduces same-nickname overmatch")
    val manual = "手动昵称"
    val entries = listOf(manual, "member0001", "${member.id}:${member.name}")
    expect(notificationMemberChosen(entries, member), "old id:name draft remains selected")
    expect(notificationMemberRules(entries, member, true) == "$manual,member0001,${member.id}", "updating old choice canonicalizes only that member")
    expect(notificationMemberRules(entries, member, false) == "$manual,member0001", "deselecting old choice preserves manual and other rules")
    expect(!notificationMemberChosen(listOf(member.name), member), "manual nickname rule stays opaque rather than impersonating an ID selection")
    for (id in listOf("member,other", "member，other", "member；other", "member;other", "member\nother")) {
        expect(!MemberProtocol.validMember(id), "member ID containing a rule separator is rejected")
        expect(runCatching { notificationMemberRules(emptyList(), member.copy(id = id), true) }.isFailure,
            "unrepresentable member ID never becomes multiple rules")
    }
    val thousand = (0 until S.MAX_MEMBERS).map { "member%04d".format(it) }
    expect(notificationMemberRules(thousand.dropLast(1), member.copy(id = thousand.last()), true).split(',').size == S.MAX_MEMBERS,
        "full source 1000-member selection remains supported")
    expect(runCatching { notificationMemberRules(thousand, member.copy(id = "new-member"), true) }.isFailure,
        "over-capacity member selection refuses atomically")
    println("rule drafts: $assertions assertions; source batch defaults, selected-field preservation, group-only flags, raw member IDs, legacy/manual compatibility and capacity passed")
}
