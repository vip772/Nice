package com.nice.mm.ui

/** Tokens and random suggestions are copied from pl/dev without changing their semantics. */
internal data class MonitorVariable(val token: String, val label: String)

internal val monitorReplyVariables = listOf(
    MonitorVariable("%userName%", "微信昵称"),
    MonitorVariable("%groupNickname%", "群内昵称"),
    MonitorVariable("%userWxid%", "Wxid"),
    MonitorVariable("%realNameTail%", "实名尾字"),
    MonitorVariable("%gender%", "性别"),
    MonitorVariable("%region%", "地区"),
    MonitorVariable("%groupName%", "群名"),
    MonitorVariable("%time%", "时间"),
    MonitorVariable("[AtWx=%userWxid%]", "@成员"),
    MonitorVariable("[AtWx=]", "@其他人")
)

internal val monitorLeaveVariables = listOf(
    MonitorVariable("%displayName%", "完整显示名"),
    MonitorVariable("%groupNickname%", "群内昵称"),
    MonitorVariable("%userName%", "微信昵称"),
    MonitorVariable("%remarkName%", "备注"),
    MonitorVariable("%userWxid%", "可点击Wxid"),
    MonitorVariable("%groupName%", "群名"),
    MonitorVariable("%time%", "时间")
)

internal val monitorInviteVariables = listOf(
    MonitorVariable("%inviterName%", "邀请者名称"),
    MonitorVariable("%inviterGroupNickname%", "邀请者群昵称"),
    MonitorVariable("%inviterWxid%", "邀请者可点击Wxid"),
    MonitorVariable("%inviteeName%", "被邀请者名称"),
    MonitorVariable("%inviteeGroupNickname%", "被邀请者群昵称"),
    MonitorVariable("%inviteeWxid%", "被邀请者可点击Wxid"),
    MonitorVariable("%inviteCount%", "累计邀请次数"),
    MonitorVariable("%groupName%", "群名"),
    MonitorVariable("%time%", "时间")
)

internal val groupRandomJoinTexts = listOf(
    "[AtWx=%userWxid%] 欢迎 %userName% 加入 %groupName%",
    "欢迎新朋友 %userName% 加入，大家请多关照",
    "欢迎 %userName%，记得看群公告",
    "新成员 %userName% 已加入群聊",
    "欢迎 %userName%，愿在 %groupName% 玩得开心"
)

internal val groupRandomLeftTexts = listOf(
    "有缘再会，祝 %userName% 一切顺利",
    "%userName% 已离开群聊，愿一切安好",
    "青山不改，绿水长流，后会有期",
    "我们会想念你的，%userName%",
    "%userName% 已退群，感谢曾经同行"
)

internal val groupRandomJoinCardTitles = listOf(
    "欢迎：%userName%",
    "群聊因你而精彩",
    "新成员到来：%userName%"
)

internal val groupRandomJoinCardDescs = listOf(
    "常来聊天",
    "群名称：%groupName%\n名片：%groupNickname%\n进群时间：%time%",
    "快来和大家一起玩\nID：%userWxid%"
)

internal val groupRandomLeftCardTitles = listOf(
    "成员离群通知",
    "%userName% 已离开",
    "祝你一切顺利"
)

internal val groupRandomLeftCardDescs = listOf(
    "我们有缘再见",
    "群名称：%groupName%\n名片：%groupNickname%\n离群时间：%time%",
    "相逢是缘，祝君安好"
)
