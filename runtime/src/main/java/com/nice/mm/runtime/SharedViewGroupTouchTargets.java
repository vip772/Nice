package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Exact platform target inherited by the verified 3180 contacts list. Message details runs before
 * immersive; both repair only their own views and proceed with the original event and result. One
 * physical handle serves both subscriptions. Unknown owners and overridden methods stay exclusive.
 */
final class SharedViewGroupTouchTargets {
  private SharedViewGroupTouchTargets() {}

  static boolean accepts(Executable target, String feature) {
    if (!feature.equals("message_details") && !feature.equals("four_page_immersive")) return false;
    if (!(target instanceof Method method)
        || Modifier.isStatic(method.getModifiers())
        || method.getReturnType() != boolean.class
        || !method.getDeclaringClass().getName().equals("android.view.ViewGroup")
        || !method.getName().equals("dispatchTouchEvent")) return false;
    Class<?>[] arguments = method.getParameterTypes();
    return arguments.length == 1 && arguments[0].getName().equals("android.view.MotionEvent");
  }
}
