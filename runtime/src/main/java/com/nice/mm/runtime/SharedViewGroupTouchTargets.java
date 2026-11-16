package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Exact platform target inherited by the verified 3180 contacts list. Message details encloses
 * pinned groups, then immersive. Each owner touches only its own views and retains the native event
 * and result. Unknown owners and overridden methods stay exclusive.
 */
final class SharedViewGroupTouchTargets {
  private SharedViewGroupTouchTargets() {}

  static boolean accepts(Executable target, String feature) {
    if (!feature.equals("message_details") && !feature.equals("pinned_groups")
        && !feature.equals("four_page_immersive")) return false;
    if (!(target instanceof Method method)
        || Modifier.isStatic(method.getModifiers())
        || method.getReturnType() != boolean.class
        || !method.getName().equals("dispatchTouchEvent")) return false;
    String owner = method.getDeclaringClass().getName();
    boolean platform = owner.equals("android.view.ViewGroup");
    boolean conversation = owner.equals("com.tencent.mm.ui.conversation.ConversationListView")
        || owner.equals("com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView");
    if (!platform && !(conversation && !feature.equals("message_details"))) return false;
    Class<?>[] arguments = method.getParameterTypes();
    return arguments.length == 1 && arguments[0].getName().equals("android.view.MotionEvent");
  }
}
