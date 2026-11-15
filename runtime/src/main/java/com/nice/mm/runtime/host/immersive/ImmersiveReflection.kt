package com.nice.mm.runtime.host.immersive

import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Constructor
import java.lang.reflect.Method

internal object ImmersiveReflection {
    fun declaredFields(type: Class<*>?) =
        type?.declaredFields?.onEach { it.isAccessible = true }?.toList().orEmpty()

    fun findDeclaredField(type: Class<*>?, name: String) =
        runCatching { type?.getDeclaredField(name)?.apply { isAccessible = true } }.getOrNull()

    fun readField(field: java.lang.reflect.Field?, receiver: Any?): Any? =
        runCatching { field?.get(receiver) }.getOrNull()

    fun writeField(field: java.lang.reflect.Field?, receiver: Any?, value: Any?) =
        runCatching {
                field?.set(receiver, value)
                field != null
            }
            .getOrDefault(false)

    fun isStatic(field: java.lang.reflect.Field) =
        java.lang.reflect.Modifier.isStatic(field.modifiers)

    fun isStatic(method: java.lang.reflect.Method) =
        java.lang.reflect.Modifier.isStatic(method.modifiers)

    fun loadClass(name: String, loader: ClassLoader): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    fun declaredMethods(type: Class<*>?): List<Method> =
        type?.declaredMethods?.onEach { it.isAccessible = true }?.toList().orEmpty()

    fun declaredConstructors(type: Class<*>?): List<Constructor<*>> =
        type?.declaredConstructors?.onEach { it.isAccessible = true }?.toList().orEmpty()

    fun <T : java.lang.reflect.AccessibleObject> accessible(value: T): T =
        value.apply { isAccessible = true }

    fun findMethod(type: Class<*>?, name: String, vararg params: Class<*>): Method? =
        runCatching { HostReflection.findMethod(requireNotNull(type), name, *params) }.getOrNull()

    fun findMethodRecursive(type: Class<*>?, name: String, vararg params: Class<*>) =
        findMethod(type, name, *params)

    fun findDeclaredMethod(type: Class<*>?, name: String, vararg params: Class<*>): Method? =
        runCatching { type?.getDeclaredMethod(name, *params)?.apply { isAccessible = true } }
            .getOrNull()

    fun findConstructor(type: Class<*>, vararg params: Class<*>): Constructor<*>? =
        runCatching { type.getDeclaredConstructor(*params).apply { isAccessible = true } }
            .getOrNull()

    fun newInstance(ctor: Constructor<*>?, vararg args: Any?): Any? =
        runCatching { ctor?.newInstance(*args) }.getOrNull()

    fun readField(receiver: Any, name: String): Any? =
        runCatching { HostReflection.findField(receiver.javaClass, name).get(receiver) }.getOrNull()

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

    fun invokeSuccessfully(method: Method, receiver: Any?, vararg args: Any?): Boolean =
        runCatching {
                HostReflection.invoke(method, receiver, *args)
                true
            }
            .getOrDefault(false)

    fun invokeMethod(receiver: Any, name: String): Any? =
        invoke(findMethod(receiver.javaClass, name), receiver)

    fun findCompatibleMethod(type: Class<*>?, name: String, vararg args: Any?): Method? {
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
