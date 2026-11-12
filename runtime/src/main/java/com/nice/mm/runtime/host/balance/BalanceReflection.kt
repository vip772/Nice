package com.nice.mm.runtime.host.balance

import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Field
import java.lang.reflect.Method

/** Nullable reflection semantics of the source project, without a global cache or host references. */
internal object BalanceReflection {
    fun loadClass(name: String, loader: ClassLoader): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    fun declaredMethods(owner: Class<*>?): List<Method> =
        owner?.let { runCatching { it.declaredMethods.onEach { method -> method.isAccessible = true }.toList() }
            .getOrDefault(emptyList()) } ?: emptyList()

    fun declaredFields(owner: Class<*>?): List<Field> =
        owner?.let { runCatching { it.declaredFields.onEach { field -> field.isAccessible = true }.toList() }
            .getOrDefault(emptyList()) } ?: emptyList()

    fun findDeclaredMethod(owner: Class<*>?, name: String, vararg parameters: Class<*>): Method? =
        owner?.let { runCatching { it.getDeclaredMethod(name, *parameters).apply { isAccessible = true } }.getOrNull() }

    fun readField(field: Field?, receiver: Any?): Any? =
        field?.let { runCatching { it.isAccessible = true; it.get(receiver) }.getOrNull() }

    fun invoke(method: Method?, receiver: Any?, vararg arguments: Any?): Any? =
        method?.let { runCatching { HostReflection.invoke(it, receiver, *arguments) }.getOrNull() }
}
