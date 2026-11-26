package com.nice.mm.runtime.host.homebar

import android.app.Activity
import android.animation.Animator
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayList
import java.util.HashMap

/** Resolve the reviewed 8.0.78/3180 contract once on the installation worker. */
internal class HomeBarTargets(context: FeatureContext, private val loader: ClassLoader) {
    private val dex = context.capability(HostDomains.DEX).get()
    private fun type(name: String): Class<*> = Class.forName(name, false, loader)

    private fun checkedMethod(
        owner: Class<*>,
        name: String,
        returns: Class<*>,
        parameters: Array<out Class<*>>,
    ): Method = owner.getDeclaredMethod(name, *parameters).apply {
        check(returnType == returns)
        check(!Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
        isAccessible = true
    }

    private fun method(
        owner: Class<*>,
        name: String,
        returns: Class<*>,
        vararg parameters: Class<*>,
    ): Method {
        var current: Class<*>? = owner
        while (current != null) {
            try {
                return checkedMethod(current, name, returns, parameters)
            } catch (_: NoSuchMethodException) {
                current = current.superclass
            }
        }
        throw NoSuchMethodException("Home bar native declaration absent: ${owner.name}.$name")
    }

    private fun anchoredMethod(
        id: String,
        owner: Class<*>,
        name: String,
        returns: Class<*>,
        parameters: List<Class<*>>,
        anchors: List<String>,
    ): Method {
        try {
            return checkedMethod(owner, name, returns, parameters.toTypedArray())
        } catch (missing: NoSuchMethodException) {
            val descriptor = dex.locate(
                DexQuery(
                    "floating_home_bar.$id",
                    1,
                    anchors,
                    owner.name,
                    returns.name,
                    parameters.map { it.name },
                    0,
                ),
                null,
            )
            check(descriptor.declaringClass === owner && descriptor.name == name)
            check(descriptor.returnType == returns && descriptor.parameterTypes.contentEquals(parameters.toTypedArray()))
            check(!Modifier.isStatic(descriptor.modifiers) && !Modifier.isAbstract(descriptor.modifiers))
            return descriptor.apply { isAccessible = true }
        }
    }

    private fun field(owner: Class<*>, name: String, expected: Class<*>): Field =
        owner.getDeclaredField(name).apply {
            check(!Modifier.isStatic(modifiers))
            check(type == expected)
            isAccessible = true
        }

    private fun assignableField(owner: Class<*>, name: String, expectedSuper: Class<*>): Field =
        owner.getDeclaredField(name).apply {
            check(!Modifier.isStatic(modifiers))
            check(expectedSuper.isAssignableFrom(type))
            isAccessible = true
        }

    val mainTabType = type("com.tencent.mm.ui.MainTabUI")
    val adapterType = type("com.tencent.mm.ui.MainTabUI\$TabsAdapter")
    val pagerType = type("com.tencent.mm.ui.mogic.WxViewPager")
    private val fragmentStatePagerAdapterType = type("androidx.fragment.app.e2")
    private val pagerAdapterType = type("androidx.viewpager.widget.a")
    private val fragmentType = type("androidx.fragment.app.Fragment")
    val bottomType = type("com.tencent.mm.ui.LauncherUIBottomTabView")
    val launcherType = type("com.tencent.mm.ui.LauncherUI")
    private val homeType = type("com.tencent.mm.ui.HomeUI")

    init {
        check(adapterType.superclass === fragmentStatePagerAdapterType)
    }

    val mainTabPager = assignableField(mainTabType, "mViewPager", pagerType)
    val mainTabAdapter = field(mainTabType, "mTabsAdapter", adapterType)
    val mainTabFragments = field(mainTabType, "o", HashMap::class.java)
    val mainTabActivity = mainTabType.declaredFields.single {
        Activity::class.java.isAssignableFrom(it.type) && !Modifier.isStatic(it.modifiers)
    }.apply { isAccessible = true }
    val adapterMainTab = field(adapterType, "this\$0", mainTabType)
    val bottomClick = bottomType.declaredFields.single {
        it.type == View.OnClickListener::class.java && !Modifier.isStatic(it.modifiers)
    }.apply { isAccessible = true }

    val launcherHome = method(launcherType, "getHomeUI", homeType)
    val homeMainTab = method(homeType, "getMainTabUI", mainTabType)
    val pagerCurrent = method(pagerType, "getCurrentItem", Integer.TYPE)
    val pagerSet = method(pagerType, "setCurrentItem", Void.TYPE, Integer.TYPE, java.lang.Boolean.TYPE)
    val pagerSetNotify = method(pagerType, "setCurrentItemNotify", Void.TYPE, Integer.TYPE, java.lang.Boolean.TYPE)
    val pagerAdapter = method(pagerType, "getAdapter", pagerAdapterType)
    val pagerSetAdapter = method(pagerType, "setAdapter", Void.TYPE, pagerAdapterType)

    val adapterFragments = field(fragmentStatePagerAdapterType, "mFragments", ArrayList::class.java)
    val adapterSavedState = field(fragmentStatePagerAdapterType, "mSavedState", ArrayList::class.java)
    val adapterPrimaryItem = field(fragmentStatePagerAdapterType, "mCurrentPrimaryItem", fragmentType)

    val adapterCount = method(adapterType, "getCount", Integer.TYPE)
    val adapterItem = method(adapterType, "getItem", fragmentType, Integer.TYPE)
    val pageScrolled = method(adapterType, "onPageScrolled", Void.TYPE, Integer.TYPE, java.lang.Float.TYPE, Integer.TYPE)
    val pageSelected = method(adapterType, "onPageSelected", Void.TYPE, Integer.TYPE)
    val tabClick = method(adapterType, "onTabClick", Void.TYPE, Integer.TYPE)
    val create = anchoredMethod(
        "create",
        mainTabType,
        "d",
        Void.TYPE,
        emptyList(),
        listOf("MicroMsg.LauncherUI.MainTabUI", "doOnCreate"),
    )
    val change = anchoredMethod(
        "change",
        mainTabType,
        "a",
        Void.TYPE,
        listOf(Integer.TYPE),
        listOf("change tab to %d, cur tab %d, has init tab %B, tab cache size %d"),
    )

    // These methods are the exact LauncherUIBottomTabView callbacks used by 3180.
    val unread = method(bottomType, "k", Void.TYPE, Integer.TYPE)
    val finderUnread = method(bottomType, "j", Void.TYPE, Integer.TYPE)
    val finderDot = method(bottomType, "f", Void.TYPE, java.lang.Boolean.TYPE)
    val contactUnread = method(bottomType, "i", Void.TYPE, Integer.TYPE)
    val initialUnread = method(bottomType, "getMainTabUnread", Integer.TYPE)
    val initialContactUnread = method(bottomType, "getContactTabUnread", Integer.TYPE)
    val initialFinderUnread = method(bottomType, "getFriendTabUnread", Integer.TYPE)
    val initialFinderDot = method(bottomType, "getShowFriendPoint", java.lang.Boolean.TYPE)

    private val taskBarHideListener = type("com.tencent.mm.plugin.taskbar.ui.l0")
    private val taskBarCloseController = type("com.tencent.mm.plugin.taskbar.ui.b0")
    val recentHide = method(taskBarHideListener, "onAnimationStart", Void.TYPE, Animator::class.java)
    val recentClose = method(taskBarCloseController, "n", Void.TYPE, java.lang.Boolean.TYPE)

    private val frostType = type("com.tencent.mm.ui.FrostedContentView")
    val frost = method(frostType, "a", Void.TYPE, java.lang.Boolean.TYPE, Integer.TYPE, java.lang.Float.TYPE)
    val frostEnabledField = field(frostType, "f", java.lang.Boolean.TYPE)
    val frostRadiusField = field(frostType, "g", Integer.TYPE)
    val frostColorField = field(frostType, "h", Integer.TYPE)
    val frostTopHeightField = field(frostType, "i", Integer.TYPE)
    val frostBottomHeightField = field(frostType, "m", Integer.TYPE)
    val frostEnabledGetter = method(frostType, "getFrostedEnabled", java.lang.Boolean.TYPE)
    val frostEnabledSetter = method(frostType, "setFrostedEnabled", Void.TYPE, java.lang.Boolean.TYPE)
    val frostRadiusGetter = method(frostType, "getBlurRadius", Integer.TYPE)
    val frostRadiusSetter = method(frostType, "setBlurRadius", Void.TYPE, Integer.TYPE)
    val frostColorGetter = method(frostType, "getFrostedColor", Integer.TYPE)
    val frostColorSetter = method(frostType, "setFrostedColor", Void.TYPE, Integer.TYPE)
    val frostTopHeightGetter = method(frostType, "getTopBlurAreaHeight", Integer.TYPE)
    val frostTopHeightSetter = method(frostType, "setTopBlurAreaHeight", Void.TYPE, Integer.TYPE)
    val frostBottomHeightGetter = method(frostType, "getBottomBlurAreaHeight", Integer.TYPE)
    val frostBottomHeightSetter = method(frostType, "setBottomBlurAreaHeight", Void.TYPE, Integer.TYPE)

    private val listType = type("com.tencent.mm.ui.conversation.ConversationListView")
    val listScroll = method(listType, "onScroll", Void.TYPE, AbsListView::class.java, Integer.TYPE, Integer.TYPE, Integer.TYPE)
    val listState = method(listType, "onScrollStateChanged", Void.TYPE, AbsListView::class.java, Integer.TYPE)

    private val recyclerType = type("androidx.recyclerview.widget.RecyclerView")
    private val recyclerScrollListener = type("po5.y")
    private val conversationRecyclerType = type("com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView")
    val recyclerScroll = method(
        recyclerScrollListener,
        "onScrolled",
        Void.TYPE,
        recyclerType,
        Integer.TYPE,
        Integer.TYPE,
    )
    val recyclerState = method(recyclerScrollListener, "onScrollStateChanged", Void.TYPE, recyclerType, Integer.TYPE)
    val recyclerFirst = method(conversationRecyclerType, "getFirstVisiblePosition", Integer.TYPE)

    fun mainTab(activity: Activity): Any? = if (launcherType.isInstance(activity))
        launcherHome.invoke(activity)?.let { homeMainTab.invoke(it) } else null

    fun pager(mainTab: Any): ViewGroup = mainTabPager.get(mainTab) as ViewGroup
}
