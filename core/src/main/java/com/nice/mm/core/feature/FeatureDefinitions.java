package com.nice.mm.core.feature;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Register real feature metadata here once; runtime binds installers by the same ID. */
public final class FeatureDefinitions {
    private static final List<FeatureDefinition> ALL = List.of(new FeatureDefinition(FeatureCategory.CHAT,
            HalfScreenAlbumSettings.ID, HalfScreenAlbumSettings.TITLE,
            "聊天功能 半屏相册 加号 相册 图片 视频 原图 预览 发送",
            HalfScreenAlbumSettings.ROUTE, HalfScreenAlbumSettings.ENABLED, HalfScreenAlbumSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 5,
            // Entry, native selection, two launch overloads and dialog height; no retained UI or cache.
            new FeatureBudget(5, 5, 0, 0, 0, 0, 0, 0, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            MessageMenuGridSettings.ID, MessageMenuGridSettings.TITLE,
            "聊天功能 消息菜单扩展 长按消息 菜单布局 横向图标数量 竖向最多排数 菜单列数 滚动菜单",
            MessageMenuGridSettings.ROUTE, MessageMenuGridSettings.ENABLED, MessageMenuGridSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 8,
            // Three exclusive targets plus one shared menu-create subscription and one runtime owner.
            // One main-thread cleanup slot; no worker. Four 64 KiB reservations retain active frames
            // and restoration debt through deferred cleanup.
            new FeatureBudget(3, 5, 1, 0, 1, 4, 256 * 1024, 0, 0, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            MeEntryVisibilitySettings.ID, MeEntryVisibilitySettings.TITLE,
            "美化功能 隐藏条目 我页面 收藏 朋友圈 作品 小店与卡包 表情 主页电脑登录 电脑登录状态 输入框语音图标 麦克风",
            MeEntryVisibilitySettings.ROUTE, MeEntryVisibilitySettings.FAVORITE, MeEntryVisibilitySettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 12, MeEntryVisibilitySettings.SWITCHES,
            // Ten modifying subscriptions: six exclusive, three shared lifecycle targets and one shared footer attach.
            // One deferred owner and one 128 KiB reservation cover bounded weak state through cleanup.
            new FeatureBudget(6, 11, 1, 0, 0, 1, MeEntryVisibilitySettings.STATE_BYTES, 0, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            CustomNotificationSettings.ID, CustomNotificationSettings.TITLE,
            "聊天功能 自定义通知 会话规则 默认规则 公众号 铃声 震动 静默 免打扰 已读 快捷回复 群成员过滤",
            CustomNotificationSettings.ROUTE, CustomNotificationSettings.ENABLED, CustomNotificationSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 24,
            // Five exclusive + five shared modifications, two after subscriptions, nine owners/leases.
            // Six current jobs plus two shared-worker exit tails; weak bitmap debt survives eviction/close.
            new FeatureBudget(5, 21, 9, 0, 8, CustomNotificationSettings.CACHE_ENTRIES,
                    CustomNotificationSettings.CACHE_BYTES, 2, 2, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            InputHintSettings.ID, InputHintSettings.TITLE, "聊天功能 输入框提示 今日发送统计 模板 变量 渐变",
            InputHintSettings.ROUTE, InputHintSettings.ENABLED, InputHintSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 18,
            new FeatureBudget(0, 14, 3, 0, 2, 1, InputHintSettings.STATE_BYTES, 1, 11, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            EditMessageSettings.ID, EditMessageSettings.TITLE, "聊天功能 修改聊天记录 文本 引用 转账 本地 恢复原文",
            EditMessageSettings.ROUTE, EditMessageSettings.ENABLED, EditMessageSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 12,
            new FeatureBudget(2, 4, 2, 0, 2, 1, EditMessageSettings.STATE_BYTES, 1, 0, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            RoundAvatarSettings.ID, RoundAvatarSettings.TITLE,
            "美化功能 头像扩展 圆形头像 圆角头像 全局头像 头像弧度 通知头像",
            RoundAvatarSettings.ROUTE, RoundAvatarSettings.ENABLED, RoundAvatarSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 12,
            // Seven callbacks; one bitmap owner, one shape lease, one cache reservation, optional DEX lease.
            new FeatureBudget(7, 11, 3, 0, 0, 1, RoundAvatarSettings.STATE_BYTES, 1, 0, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            CustomFriendAvatarSettings.ID, CustomFriendAvatarSettings.TITLE,
            "美化功能 头像扩展 自定义头像 好友 群聊 图片 会话 通讯录 资料页 朋友圈 通知 桌面快捷方式",
            CustomFriendAvatarSettings.ROUTE, CustomFriendAvatarSettings.ENABLED, CustomFriendAvatarSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 26,
            // 11 exact modifications + dismiss observer, owned lifecycle/leases and two deferred ledgers.
            new FeatureBudget(11, 24, 8, 0, 2, 2, 52L * 1024 * 1024, 2, 1, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            MessageBubbleSettings.ID, MessageBubbleSettings.TITLE,
            "聊天功能 文本颜色与气泡 消息气泡 普通 红包 转账 系统 九宫格 深色 浅色 图片",
            MessageBubbleSettings.ROUTE, MessageBubbleSettings.ENABLED, MessageBubbleSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 8,
            new FeatureBudget(1, 6, 5, 0, 0, 2, 128L * 1024 * 1024, 1, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            HomeTextColorSettings.ID, HomeTextColorSettings.TITLE,
            "聊天功能 文本颜色 首页文字颜色 标题 副标题 会话 通讯录 发现 我 渐变",
            HomeTextColorSettings.ROUTE, HomeTextColorSettings.ENABLED, HomeTextColorSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 12,
            new FeatureBudget(5, 11, 2, 0, 0, 1, HomeTextColorSettings.STATE_BYTES, 0, 2, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            MessageTextColorSettings.ID, MessageTextColorSettings.TITLE,
            "聊天功能 文本颜色 消息文本颜色 左侧 右侧 浅色 深色 渐变 链接 取色器",
            MessageTextColorSettings.ROUTE, MessageTextColorSettings.ENABLED, MessageTextColorSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 5,
            new FeatureBudget(0, 4, 3, 0, 0, 1, MessageTextColorSettings.STATE_BYTES, 1, 1, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            FloatingHomeBarSettings.ID, FloatingHomeBarSettings.TITLE,
            "美化功能 悬浮扩展 首页悬浮底栏 底部导航 固定页面 液态玻璃 未读角标 滚动隐藏 自定义图标 PNG 标签",
            FloatingHomeBarSettings.ROUTE, FloatingHomeBarSettings.ENABLED, FloatingHomeBarSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 23,
            // 7 modifying + 10 success observations; read-only callbacks never claim exclusivity.
            new FeatureBudget(8, 23, 3, 0, 1, 34, 136 * 1024 * 1024, 2, 10, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            ChatTimeStyleSettings.ID, ChatTimeStyleSettings.TITLE, "聊天功能 系统时间样式 会话时间样式 聊天时间 自定义时间 隐藏时间 时间格式",
            ChatTimeStyleSettings.ROUTE, ChatTimeStyleSettings.ENABLED, ChatTimeStyleSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 6,
            new FeatureBudget(0, 3, 2, 0, 0, 1, 1024 * 1024, 1, 1, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            MonetSettings.ID, MonetSettings.TITLE, "美化功能 莫奈取色 动态配色 系统壁纸 自定义主题色 微信控件",
            MonetSettings.ROUTE, MonetSettings.ENABLED, MonetSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 62,
            new FeatureBudget(31, 60, 3, 0, 1, 20480, 4 * 1024 * 1024, 0, 26, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            FloatingGroupStatisticsSettings.ID, FloatingGroupStatisticsSettings.TITLE,
            "美化功能 悬浮扩展 悬浮群聊统计 群员性别好友统计 男 女 未知 好友人数 群名称",
            FloatingGroupStatisticsSettings.ROUTE, FloatingGroupStatisticsSettings.ENABLED,
            FloatingGroupStatisticsSettings.ALL_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 14,
            // Two shared mutations, two success subscriptions, owner/directory and one read plus exit tail.
            new FeatureBudget(0, 10, 4, 0, 2, 2, FloatingGroupStatisticsSettings.STATE_BYTES, 1, 2, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            FloatingGroupStatisticsSettings.FRIEND_DIRECT_ID, FloatingGroupStatisticsSettings.FRIEND_DIRECT_TITLE,
            "好友直达 群内好友 群聊好友 私聊 头像 昵称 备注 快捷回复 文字 表情 相册 图片 视频",
            FloatingGroupStatisticsSettings.FRIEND_DIRECT_ROUTE, FloatingGroupStatisticsSettings.FRIEND_DIRECT_ENABLED,
            FloatingGroupStatisticsSettings.FRIEND_DIRECT_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 7,
            // Directory/runtime plus reply sender, video owner and its managed main queue; one worker/cache.
            new FeatureBudget(0, 5, 5, 0, 1, 2, FloatingGroupStatisticsSettings.FRIEND_DIRECT_STATE_BYTES, 1, 0, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            FloatingChatHeaderSettings.ID, FloatingChatHeaderSettings.TITLE,
            "美化功能 悬浮扩展 悬浮标题栏 聊天 标题栏 置顶消息 卡片 圆角 阴影 一体式 分体式",
            FloatingChatHeaderSettings.ROUTE, FloatingChatHeaderSettings.ENABLED,
            FloatingChatHeaderSettings.ALL_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 13,
            new FeatureBudget(8, 13, 2, 0, 0, 0, 0, 1, 0, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            FloatingChatFooterSettings.ID, FloatingChatFooterSettings.TITLE,
            "美化功能 悬浮扩展 悬浮输入框 聊天 输入区 表情 工具菜单 圆角 阴影",
            FloatingChatFooterSettings.ROUTE, FloatingChatFooterSettings.ENABLED,
            FloatingChatFooterSettings.ALL_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 16,
            new FeatureBudget(11, 16, 3, 0, 0, 0, 0, 1, 0, 0)), new FeatureDefinition(FeatureCategory.MOMENTS,
            SnsAntiRecallSettings.ID, SnsAntiRecallSettings.TITLE, "朋友圈 动态 评论 防撤回 已删除 自定义提示 旧版个人主页",
            SnsAntiRecallSettings.ROUTE, SnsAntiRecallSettings.ENABLED, SnsAntiRecallSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 32, SnsAntiRecallSettings.ACTIVATION_SWITCHES,
            // Improve row binding replaces one lazy-reader observer: same physical/handle envelope.
            new FeatureBudget(11, 31, 2, 0, 2, 128, 32768, 0, 3, 0)), new FeatureDefinition(FeatureCategory.MOMENTS,
            SnsFakeSettings.LIKE_ID, SnsFakeSettings.LIKE_TITLE,
            "朋友圈 伪集赞 点赞 虚拟点赞 随机点赞 好友 排除名单 长按菜单",
            SnsFakeSettings.LIKE_ROUTE, SnsFakeSettings.LIKE_ENABLED, SnsFakeSettings.LIKE_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 64,
            new FeatureBudget(2, 32, 16, 0, 4, 64, 1024 * 1024, 1, 4, 0)), new FeatureDefinition(FeatureCategory.MOMENTS,
            SnsFakeSettings.COMMENT_ID, SnsFakeSettings.COMMENT_TITLE,
            "朋友圈 伪评论 评论池 随机评论 好友 评论时间 长按菜单",
            SnsFakeSettings.COMMENT_ROUTE, SnsFakeSettings.COMMENT_ENABLED, SnsFakeSettings.COMMENT_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 64,
            new FeatureBudget(5, 36, 16, 0, 4, 64, 1024 * 1024, 1, 4, 0)), new FeatureDefinition(FeatureCategory.MOMENTS,
            SnsFakeSettings.FORWARD_ID, SnsFakeSettings.FORWARD_TITLE,
            "朋友圈 伪转发 本地朋友圈 正文 日期 时间 重复转发 长按菜单",
            SnsFakeSettings.FORWARD_ROUTE, SnsFakeSettings.FORWARD_ENABLED, SnsFakeSettings.FORWARD_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 64,
            new FeatureBudget(4, 36, 16, 0, 4, 64, 1024 * 1024, 1, 4, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            PinnedGroupSettings.ID, PinnedGroupSettings.TITLE, "聊天功能 置顶分组 分组横栏 顶部聊天分组 固定分组 自定义分组 标准分组 悬浮分组",
            PinnedGroupSettings.ROUTE, PinnedGroupSettings.ENABLED, PinnedGroupSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 80,
            new FeatureBudget(49, 81, 8, 0, 4, 65, 4 * 1024 * 1024, 1, 20, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            HomeSidePanelSettings.ID, HomeSidePanelSettings.TITLE, "美化功能 首页侧屏 首页侧边栏 头像 电弧 天气 图片 快捷入口",
            HomeSidePanelSettings.ROUTE, HomeSidePanelSettings.ENABLE, HomeSidePanelSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 32,
            new FeatureBudget(1, 32, 12, 0, 0, 64, 8 * 1024 * 1024, 3, 7, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            ImmersiveSettings.ID, ImmersiveSettings.TITLE, "美化功能 四页沉浸 主题 背景 透明度 微信 通讯录 发现 我 聊天",
            ImmersiveSettings.ROUTE, ImmersiveSettings.ENABLE, ImmersiveSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 160,
            // Native 3180 installs more than 64 success observers before dynamic row bindings.
            new FeatureBudget(64, 160, 8, 0, 0, 8, 40 * 1024 * 1024, 1, 96, 0)), new FeatureDefinition(FeatureCategory.APPEARANCE,
            HomeExtensionSettings.ID, HomeExtensionSettings.TITLE, "美化功能 首页扩展 日历 动态特效 快捷联系人 天气 照片 视频 音乐",
            HomeExtensionSettings.ROUTE, HomeExtensionSettings.ENABLED, HomeExtensionSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 24,
            new FeatureBudget(2, 24, 10, 0, 0, 64, 8 * 1024 * 1024, 1, 3, 0)), new FeatureDefinition(FeatureCategory.ADVANCED,
            QuickTerminateSettings.ID, QuickTerminateSettings.TITLE, "黑科技 一键强停 快捷终止 结束微信 加号菜单",
            QuickTerminateSettings.ROUTE, QuickTerminateSettings.ENABLED, QuickTerminateSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 4,
            new FeatureBudget(0, 4, 1, 0, 0, 0, 0, 0, 1, 0)), new FeatureDefinition(FeatureCategory.ADVANCED,
            QuickSettingsSettings.ID, QuickSettingsSettings.TITLE, "黑科技 快捷设置 Nice 设置入口 加号菜单",
            QuickSettingsSettings.ROUTE, QuickSettingsSettings.ENABLED, QuickSettingsSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 4,
            new FeatureBudget(0, 4, 1, 0, 0, 0, 0, 0, 1, 0)), new FeatureDefinition(FeatureCategory.ADVANCED,
            GameEmojiSettings.ID, "筛子猜拳", "黑科技 筛子 骰子 猜拳 点数 剪刀 石头 布 固定结果 发送时选择",
            GameEmojiSettings.ROUTE, GameEmojiSettings.FIXED_RESULT, GameEmojiSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 8, GameEmojiSettings.ACTIVATION_SWITCHES,
            new FeatureBudget(1, 8, 4, 0, 0, 0, 0, 1, 1, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            MessageForwardSettings.ID, "N转发", "聊天功能 N转发 消息 多选 收藏 朋友圈 分享 群发助手 标签 实况图片",
            MessageForwardSettings.ROUTE, MessageForwardSettings.CHAT_ENABLED, MessageForwardSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 64, MessageForwardSettings.ACTIVATION_SWITCHES,
            new FeatureBudget(24, 64, 24, 0, 4, 16, 4 * 1024 * 1024, 2, 4, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            SwipeQuoteSettings.ID, "快捷引用复读", "聊天功能 滑动手势 左划引用 左滑引用 右划复读 右滑复读 指纹",
            SwipeQuoteSettings.ROUTE, SwipeQuoteSettings.QUOTE_ENABLED, SwipeQuoteSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 24, SwipeQuoteSettings.ACTIVATION_SWITCHES,
            new FeatureBudget(8, 24, 8, 0, 2, 8, 4 * 1024 * 1024, 2, 4, 0)), new FeatureDefinition(FeatureCategory.ADVANCED,
            MentionExtensionSettings.ID, "艾特扩展", "黑科技 艾特全体 隐藏艾特 表情艾特 艾特高亮 艾特提醒 头像提醒 @我 @所有人",
            MentionExtensionSettings.ROUTE, MentionExtensionSettings.ENABLED, MentionExtensionSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 32, new FeatureBudget(16, 32, 32, 8, 4, 64, 1024 * 1024, 4, 4, 2)), new FeatureDefinition(FeatureCategory.ADVANCED,
            AntiRecallSettings.ID, "无视撤回", "黑科技 防撤回 撤回消息 保留消息 图片 视频 语音",
            AntiRecallSettings.ROUTE, AntiRecallSettings.ENABLED, AntiRecallSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 32, new FeatureBudget(16, 32, 32, 8, 4, 64, 1024 * 1024, 4, 3, 2)), new FeatureDefinition(FeatureCategory.TRANSFER,
            AutoRedPacketSettings.ID, "自动抢红包", "红包转账 自动领取 静默 红包规则 规则模板 默认规则 指定聊天规则 白名单 黑名单 自动回复 通知",
            AutoRedPacketSettings.ROUTE, AutoRedPacketSettings.ENABLED, AutoRedPacketSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 96, new FeatureBudget(32, 32, 64, 8, 4, 64, 1024 * 1024, 4, 0, 0)), new FeatureDefinition(FeatureCategory.TRANSFER,
            AutoTransferSettings.ID, "自动收款", "红包转账 转账 领取 退回 收款账户 零钱 零钱通 经营账户 规则模板 指定聊天 白名单 黑名单 自动回复 通知",
            AutoTransferSettings.ROUTE, AutoTransferSettings.ENABLED, AutoTransferSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 64, new FeatureBudget(8, 32, 64, 8, 4, 64, 1024 * 1024, 4, 3, 0)), new FeatureDefinition(FeatureCategory.TRANSFER,
            CustomBalanceSettings.ID, "自定义余额", "红包转账 零钱 余额 钱包 零钱通 经营账户 固定金额 增加金额 减少金额",
            CustomBalanceSettings.ROUTE, CustomBalanceSettings.BALANCE_ENABLED, CustomBalanceSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 32, CustomBalanceSettings.ACTIVATION_SWITCHES,
            new FeatureBudget(24, 32, 32, 0, 0, 64, 1024 * 1024, 1, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            QuickReadSettings.ID, QuickReadSettings.TITLE, "聊天功能 拖拽已读 一键已读 未读角标",
            QuickReadSettings.ROUTE, QuickReadSettings.ENABLED, List.of(QuickReadSettings.ENABLED),
            Set.of("com.tencent.mm"), Set.of(3180L), 12,
            new FeatureBudget(1, 5, 4, 0, 1, 0, 0, 1, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            RemoveRestrictionsSettings.ID, RemoveRestrictionsSettings.TITLE,
            "聊天功能 拦截正在输入上报 屏蔽正在输入 移除通话媒体限制 移除转发限制",
            RemoveRestrictionsSettings.ROUTE, RemoveRestrictionsSettings.TYPING,
            List.copyOf(RemoveRestrictionsSettings.SWITCHES), Set.of("com.tencent.mm"), Set.of(3180L), 20,
            RemoveRestrictionsSettings.SWITCHES, new FeatureBudget(14, 15, 0, 0, 0, 0, 0, 0, 1, 0)), new FeatureDefinition(FeatureCategory.GROUP,
            GroupMemberHistorySettings.ID, GroupMemberHistorySettings.TITLE,
            "群聊功能 历史发言记录 群成员历史发言 群成员资料 消息历史",
            GroupMemberHistorySettings.ROUTE, GroupMemberHistorySettings.ENABLED, GroupMemberHistorySettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 6,
            // Two profile modifiers + two shared chat observers, one deferred owner and cache.
            new FeatureBudget(2, 5, 1, 0, 0, 1, GroupMemberHistorySettings.STATE_BYTES, 0, 2, 0)), new FeatureDefinition(FeatureCategory.GROUP,
            MemberTitleSettings.ID, MemberTitleSettings.TITLE,
            "群聊功能 群员头衔 群成员头衔 群主 管理员 群员 自定义头衔 头衔颜色 渐变",
            MemberTitleSettings.ROUTE, MemberTitleSettings.ENABLED, MemberTitleSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 20,
            new FeatureBudget(2, 20, 3, 0, 3, 5, 4 * 1024 * 1024, 1, 9, 0)), new FeatureDefinition(FeatureCategory.GROUP,
            GroupRenameMonitorSettings.ID, GroupRenameMonitorSettings.TITLE,
            "群聊功能 改名监控 群昵称 群内昵称 改名提醒 改名卡片 改名模板 批量套用 改名系统消息",
            GroupRenameMonitorSettings.ROUTE, GroupRenameMonitorSettings.NOTICE_ENABLE,
            GroupRenameMonitorSettings.ALL_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 16,
            GroupRenameMonitorSettings.ACTIVATION_SWITCHES,
            // Shared URI click + 6 DB success subscriptions; owner and directory lease. Native clock is untouched.
            // A dedicated bounded serial lane and 256 delayed notices retain their quota until actual exit.
            new FeatureBudget(0, 9, 2, 0, 0, 1, GroupRenameMonitorSettings.STATE_BYTES, 1, 6, 0)), new FeatureDefinition(FeatureCategory.GROUP,
            GroupRealNameTailSettings.ID, GroupRealNameTailSettings.TITLE,
            "群聊功能 实名尾字 实名后缀 群成员实名 前缀 性别 地区 尾字颜色 粗细",
            GroupRealNameTailSettings.ROUTE, GroupRealNameTailSettings.ENABLED, GroupRealNameTailSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 12, GroupRealNameTailSettings.ACTIVATION_SWITCHES,
            // Four shared-adapter subscriptions (chat-name x2, before-transfer, AddMsg); Pat is an independent modification.
            // The separate Pat target is exclusive. Dedicated serial work and
            // bounded callbacks use their own ledgers; they do not consume RuntimeServices taskSlots.
            new FeatureBudget(5, 9, 4, 0, 0, 1, 6 * 1024 * 1024, 2, 0, 0)), new FeatureDefinition(FeatureCategory.GROUP,
            GroupLeaveMonitorSettings.ID, GroupLeaveMonitorSettings.TITLE,
            "群聊功能 进退群监控 进群 退群 邀请详情 自动回复 群成员 群聊提醒 文本 卡片 模板",
            GroupLeaveMonitorSettings.ROUTE, GroupLeaveMonitorSettings.ENABLED, GroupLeaveMonitorSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 27, GroupLeaveMonitorSettings.ACTIVATION_SWITCHES,
            // Compat peak: 1 private text target + 1 shared URI + 8 shared database + 1 shared AddMsg;
            // 9 owned handles + 11 modifications + 2 scoped subscriptions = 22 handles.
            // 27 scope slots also include four caches and one TaskOwner. 65 task slots cover
            // coordinator(1) and reply chains(64), handed off only after actual exit.
            // Entries: 512 snapshots + 64 chains + config(2) + notice(1) + coordinator(1).
            // Byte components and parsing workspace are derived in GroupLeaveMonitorSettings.
            new FeatureBudget(1, 22, 9, 0, 65, 580, GroupLeaveMonitorSettings.STATE_BYTES, 2, 0, 2)), new FeatureDefinition(FeatureCategory.GROUP,
            ConversationAnalysisSettings.ID, ConversationAnalysisSettings.TITLE,
            "群聊功能 群聊分析 活跃发言排行 群聊统计 AI总结 群聊日报",
            ConversationAnalysisSettings.ROUTE, ConversationAnalysisSettings.ENABLED,
            ConversationAnalysisSettings.ALL_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 16,
            new FeatureBudget(0, 4, 3, 0, 6, 10, 512 * 1024, 1, 0, 0)), new FeatureDefinition(FeatureCategory.PLUGINS,
            ScriptPluginSettings.ID, "脚本插件", "插件 BeanShell 脚本 启动加载", ScriptPluginSettings.ROUTE,
            ScriptPluginSettings.ENABLED, ScriptPluginSettings.ALL_SETTINGS, Set.of("com.tencent.mm"), Set.of(3180L), 80,
            new FeatureBudget(36, 80, 4, 0, 2, 0, 0, 0, 2, 0)), new FeatureDefinition(FeatureCategory.ADVANCED,
            ProfileExtensionSettings.ID, "资料页扩展", "黑科技 资料页显示 微信ID 添加时间 实名尾字 进群时间 邀请人",
            ProfileExtensionSettings.ROUTE, ProfileExtensionSettings.SHOW_ID, ProfileExtensionSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 64, ProfileExtensionSettings.ACTIVATION_SWITCHES,
            new FeatureBudget(8, 48, 24, 0, 2, 385, 4 * 1024 * 1024, 2, 4, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            MessageDetailsSettings.ID, "消息详情", "聊天功能 消息显示时间 时间 消息类型 消息内容 XML 编辑 搜索 替换",
            MessageDetailsSettings.ROUTE, MessageDetailsSettings.ENABLED, MessageDetailsSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 32,
            new FeatureBudget(8, 32, 8, 0, 2, 8, 6 * 1024 * 1024, 1, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            AutoCacheSettings.ID, "自动缓存", "聊天功能 自动类扩展 图片 视频 文件 PDF 文档 下载 缓存 适用聊天",
            AutoCacheSettings.ROUTE, AutoCacheSettings.ENABLED, AutoCacheSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 8,
            new FeatureBudget(0, 8, 2, 0, 1, 0, 0, 1, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            AutoOriginalImageSettings.ID, "自动勾选原图", "聊天功能 自动类扩展 相册 图片 原图 发送 高清",
            AutoOriginalImageSettings.ROUTE, AutoOriginalImageSettings.ENABLED, AutoOriginalImageSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 2,
            new FeatureBudget(2, 2, 0, 0, 0, 0, 0, 0, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            AutoMergeSettings.ID, "自动勾选合并", "聊天功能 自动类扩展 相册 合并 发送 图片 视频",
            AutoMergeSettings.ROUTE, AutoMergeSettings.ENABLED, AutoMergeSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 2,
            new FeatureBudget(2, 2, 0, 0, 0, 0, 0, 0, 0, 0)), new FeatureDefinition(FeatureCategory.CHAT,
            AutoViewOriginalSettings.ID, "自动查看原图", "聊天功能 自动类扩展 查看 原图 图片 视频 下载 高清",
            AutoViewOriginalSettings.ROUTE, AutoViewOriginalSettings.ENABLED, AutoViewOriginalSettings.ALL_SETTINGS,
            Set.of("com.tencent.mm"), Set.of(3180L), 8,
            new FeatureBudget(2, 8, 2, 0, 0, 1, 64 * 1024, 0, 0, 0)));
    private FeatureDefinitions() { }
    static { new FeatureResourcePlan(ALL); }
    public static List<FeatureDefinition> all() { return ALL; }
    public static ConfigSchema schema(Collection<FeatureDefinition> definitions) {
        List<SettingKey<?>> settings = new ArrayList<>();
        settings.add(ConfigSchema.LOGGING_ENABLED);
        Set<String> ids = new HashSet<>();
        Set<String> routes = new HashSet<>();
        for (FeatureDefinition definition : definitions) {
            if (!ids.add(definition.id()) || !routes.add(definition.route()))
                throw new IllegalArgumentException("Duplicate feature or route");
            settings.addAll(definition.settings());
        }
        return new ConfigSchema(settings);
    }
}
