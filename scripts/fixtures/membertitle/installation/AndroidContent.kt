package android.content

import android.os.Bundle

open class Context {
    open val classLoader: ClassLoader get() = javaClass.classLoader
    val contentResolver = Resolver()
}
open class ContextWrapper(val baseContext: Context) : Context()
class ContentValues
class Resolver {
    var callHandler: ((String, Bundle) -> Bundle)? = null
    fun call(uri: Any, method: String, arg: String?, extras: Bundle): Bundle? = callHandler?.invoke(method, extras)
}
