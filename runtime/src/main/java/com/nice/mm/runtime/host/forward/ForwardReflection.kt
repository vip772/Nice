package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Constructor
import java.lang.reflect.Method

internal object KavaReflector {
    fun staticInstance(type: Class<*>): Any? = declaredFields(type).firstOrNull { isStatic(it) && it.type == type }?.let { readField(it, null) }
    fun isStatic(field: java.lang.reflect.Field) = java.lang.reflect.Modifier.isStatic(field.modifiers)
    fun isStatic(method: Method) = java.lang.reflect.Modifier.isStatic(method.modifiers)
    private fun newInstanceSafe(ctor: Constructor<*>, vararg args: Any?): Any? = runCatching { ctor.apply { isAccessible = true }.newInstance(*args) }.getOrNull()
    fun loadClass(name: String, loader: ClassLoader): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    fun declaredFields(type: Class<*>?): List<java.lang.reflect.Field> =
        runCatching { type?.declaredFields?.onEach { it.isAccessible = true }?.toList().orEmpty() }.getOrDefault(emptyList())
    fun findFieldRecursive(type: Class<*>, name: String): java.lang.reflect.Field? =
        runCatching { HostReflection.findField(type, name) }.getOrNull()
    fun findDeclaredField(type: Class<*>, name: String): java.lang.reflect.Field? =
        runCatching { type.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
    fun readField(field: java.lang.reflect.Field?, receiver: Any?): Any? =
        runCatching { field?.get(receiver) }.getOrNull()
    fun isAbstract(method: Method) = java.lang.reflect.Modifier.isAbstract(method.modifiers)
    fun invokeMethod(receiver: Any, name: String, vararg args: Any?): Any? =
        invoke(findCompatibleMethod(receiver.javaClass, name, *args), receiver, *args)
    fun declaredMethods(type: Class<*>?): List<Method> =
        type?.declaredMethods?.onEach { it.isAccessible = true }?.toList().orEmpty()

    fun declaredConstructors(type: Class<*>): List<Constructor<*>> =
        type.declaredConstructors.onEach { it.isAccessible = true }.toList()

    fun <T : java.lang.reflect.AccessibleObject> accessible(value: T): T =
        value.apply { isAccessible = true }

    fun findMethod(type: Class<*>, name: String, vararg params: Class<*>): Method? =
        runCatching { HostReflection.findMethod(type, name, *params) }.getOrNull()

    fun findMethodRecursive(type: Class<*>, name: String, vararg params: Class<*>) =
        findMethod(type, name, *params)

    fun findDeclaredMethod(type: Class<*>, name: String, vararg params: Class<*>): Method? =
        runCatching { type.getDeclaredMethod(name, *params).apply { isAccessible = true } }
            .getOrNull()

    fun findConstructor(type: Class<*>, vararg params: Class<*>): Constructor<*>? =
        runCatching { type.getDeclaredConstructor(*params).apply { isAccessible = true } }
            .getOrNull()

    fun newInstance(ctor: Constructor<*>?, vararg args: Any?): Any? =
        runCatching { ctor?.newInstance(*args) }.getOrNull()

    fun readField(receiver: Any, name: String): Any? =
        runCatching { HostReflection.findField(receiver.javaClass, name).get(receiver) }.getOrNull()

    fun writeField(field: java.lang.reflect.Field, receiver: Any?, value: Any?): Boolean =
        runCatching { field.set(receiver, value); true }.getOrDefault(false)
    fun writeField(receiver: Any, name: String, value: Any?): Boolean =
        runCatching {
                HostReflection.findField(receiver.javaClass, name).set(receiver, value)
                true
            }
            .getOrDefault(false)

    fun invoke(method: Method?, receiver: Any?, vararg args: Any?): Any? =
        runCatching { if (method == null) null else HostReflection.invoke(method, receiver, *args) }
            .getOrNull()

    fun invokeOrThrow(method: Method, receiver: Any?, vararg args: Any?): Any? =
        HostReflection.invoke(method, receiver, *args)

    fun invokeSuccessfully(method: Method?, receiver: Any?, vararg args: Any?): Boolean =
        runCatching {
                if (method == null) false else { HostReflection.invoke(method, receiver, *args); true }
            }
            .getOrDefault(false)

    fun invokeMethod(receiver: Any, name: String): Any? =
        invoke(findMethod(receiver.javaClass, name), receiver)

    fun findCompatibleMethod(type: Class<*>, name: String, vararg args: Any?): Method? {
        var current: Class<*>? = type
        val boxes =
            mapOf(
                java.lang.Integer.TYPE to Int::class.javaObjectType,
                java.lang.Boolean.TYPE to Boolean::class.javaObjectType,
                java.lang.Long.TYPE to Long::class.javaObjectType,
            )
        while (current != null) {
            declaredMethods(current)
                .firstOrNull { method ->
                    method.name == name &&
                        method.parameterCount == args.size &&
                        method.parameterTypes.indices.all { i ->
                            args[i]?.let {
                                (boxes[method.parameterTypes[i]] ?: method.parameterTypes[i])
                                    .isInstance(it)
                            } ?: !method.parameterTypes[i].isPrimitive
                        }
                }
                ?.let {
                    return it
                }
            current = current.superclass
        }
        return null
    }
}
