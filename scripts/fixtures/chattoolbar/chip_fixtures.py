"""Explicit Android/native container bodies; adapted from the source toolbar coordinator test."""
SOURCES = {
    'Package.kt': '''package android.content.pm
class Info {var versionName="8.0.78";var longVersionCode=3180L;val versionCode=3180}
class PackageManager {val info=Info();fun getPackageInfo(n:String,f:Int)=info}
''',
    'Os.kt': '''package android.os
object Build {object VERSION {const val SDK_INT=36}}
''',
    'Context.kt': '''package android.content
class Context {val packageName="com.tencent.mm";val packageManager=android.content.pm.PackageManager()}
''',
    'Resources.kt': '''package android.content.res
class Metrics {var density=1f}
class Resources {val displayMetrics=Metrics();fun getIdentifier(n:String,t:String,p:String)=when(n){"bki"->1;"bm2"->2;"bm4"->3;"ssr"->4;"sup"->5;else->0}}
''',
    'View.kt': '''package android.view
import android.content.Context
import android.content.res.Resources
open class View {
 var parent:View?=null;val context=Context();val resources=Resources();var id=0
 var isShown=true;var height=20;var width=80;var top=0;var left=0
 var failTranslationWrite=false
 var writes=0;var translationY=0f;set(v){if(failTranslationWrite)error("fixture translation write");field=v;writes++}
 var layoutParams:Any=android.widget.FrameLayout.LayoutParams()
 val viewTreeObserver=ViewTreeObserver()
 open fun <T:View> findViewById(id:Int):T?=if(this.id==id)this as T else null
 fun getLocationOnScreen(out:IntArray){out[0]=left;out[1]=kotlin.math.round(top+translationY).toInt()}
}
open class ViewGroup:View(){
 val children=mutableListOf<View>();val childCount get()=children.size
 fun add(v:View){children+=v;v.parent=this}
 override fun <T:View> findViewById(id:Int):T? {
  if(this.id==id)return this as T
  for(v in children){v.findViewById<T>(id)?.let{return it}}
  return null
 }
}
object Gravity {const val BOTTOM=80;const val TOP=48;const val VERTICAL_GRAVITY_MASK=112}
class ViewTreeObserver {
 var isAlive=true;var failRemove=false;val listeners=mutableListOf<OnPreDrawListener>()
 fun interface OnPreDrawListener{fun onPreDraw():Boolean}
 fun addOnPreDrawListener(l:OnPreDrawListener){listeners+=l}
 fun removeOnPreDrawListener(l:OnPreDrawListener){if(failRemove)error("fixture remove listener");listeners-=l}
 fun frame(){listeners.toList().forEach{check(it.onPreDraw())}}
}
''',
    'Frame.kt': '''package android.widget
class FrameLayout {class LayoutParams(var gravity:Int=80,var bottomMargin:Int=24)}
''',
    'Native.kt': '''package com.tencent.mm.pluginsdk.ui.chat
class ChattingUILayout:android.view.ViewGroup()
class ChattingContent:android.view.ViewGroup()
''',
}
