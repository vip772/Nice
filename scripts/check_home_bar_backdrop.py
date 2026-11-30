#!/usr/bin/env python3
"""Native backdrop draw-command regression with bounded Android JVM doubles, not pixels/ART.
Real Android/Compose signatures are covered separately by check_home_bar_ui.py.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/nice/mm/host/homebar'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--source-only', action='store_true')
args = parser.parse_args()
source = (APP / 'ViewBackdrop.kt').read_text()
capture = source.split('fun captureBeforeDraw()', 1)[1].split('override fun', 1)[0]
draw = source.split('override fun DrawScope.drawBackdrop(', 2)[-1]
assert 'nativeSource.refresh(view)' in capture and 'bumpGeneration()' in capture
assert 'nativeSource.draw(nativeCanvas, view)' in source.split('private fun recordSource', 1)[1]
assert 'nativeSource.refresh' not in draw and 'nativeSource.draw' not in draw
assert 'private val surfaces = Array(32)' in (APP / 'NativeBackdropSource.kt').read_text()
print('PASS integration: ancestor background changes enter existing pre-draw capture; Compose draw only reads layer')
if args.source_only:
    raise SystemExit(0)
from check_home_bar_ui import resolve
files, _ = resolve()
libs = [p for p in files if p.suffix == '.jar' and any(n in p.name for n in
        ('kotlin-compiler-embeddable-', 'kotlin-stdlib-', 'kotlin-reflect-', 'kotlin-script-runtime-',
         'kotlin-daemon-embeddable-', 'kotlinx-coroutines-core-jvm-', 'annotations-'))]
fixtures = {
'Graphics.kt': '''package android.graphics
class Rect(var left:Int=0,var top:Int=0,var right:Int=0,var bottom:Int=0) {
    fun set(other:Rect) { left=other.left;top=other.top;right=other.right;bottom=other.bottom }
}
class Canvas {
    data class State(var x:Float=0f,var y:Float=0f,var l:Float=-10000f,var t:Float=-10000f,var r:Float=10000f,var b:Float=10000f)
    data class Draw(val label:String,val x:Float,val y:Float,val l:Float,val t:Float,val r:Float,val b:Float)
    var state=State(); val stack=mutableListOf<State>(); val draws=mutableListOf<Draw>()
    fun save():Int { val checkpoint=stack.size;stack.add(state.copy());return checkpoint }
    fun restoreToCount(checkpoint:Int) { state=stack[checkpoint];while(stack.size>checkpoint)stack.removeAt(stack.lastIndex) }
    fun translate(x:Float,y:Float) { state.x+=x;state.y+=y }
    fun clipRect(l:Int,t:Int,r:Int,b:Int):Boolean {
        state.l=maxOf(state.l,l+state.x);state.t=maxOf(state.t,t+state.y)
        state.r=minOf(state.r,r+state.x);state.b=minOf(state.b,b+state.y);return state.r>state.l&&state.b>state.t
    }
    fun mark(label:String) { draws.add(Draw(label,state.x,state.y,state.l,state.t,state.r,state.b)) }
}
''',
'Drawable.kt': '''package android.graphics.drawable
import android.graphics.Canvas
import android.graphics.Rect
open class Drawable(val label:String) {
    var bounds=Rect();var fail=false
    fun copyBounds(out:Rect) { out.set(bounds) }
    fun setBounds(l:Int,t:Int,r:Int,b:Int) { bounds=Rect(l,t,r,b) }
    open fun draw(canvas:Canvas) { canvas.mark(label);if(fail)throw IllegalStateException("fixture draw failure") }
}
''',
'View.kt': '''package android.view
import android.graphics.Canvas
import android.graphics.drawable.Drawable
open class View(val label:String) {
    var parent:Any?=null;var background:Drawable?=null
    var width=400;var height=800;var x=0;var y=0;var scrollX=0;var scrollY=0
    fun getLocationInWindow(out:IntArray) { out[0]=x;out[1]=y }
    open fun draw(canvas:Canvas) { canvas.mark(label) }
}
open class ViewGroup(label:String):View(label) {
    var clipChildren=true;var clipToPadding=true
    var paddingLeft=0;var paddingRight=0;var paddingTop=0;var paddingBottom=0
    override fun draw(canvas:Canvas) { error("Ancestor View tree must never be drawn") }
}
''',
'Checks.kt': '''package com.nice.mm.host.homebar
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
fun main() {
    val decor=ViewGroup("decor").apply { width=500;height=1000;background=Drawable("wallpaper") }
    val parent=ViewGroup("parent").apply { this.parent=decor;width=440;height=850;x=10;y=50;background=Drawable("panel") }
    val pager=View("pager").apply { this.parent=parent;width=400;height=700;x=30;y=120 }
    val sampler=NativeBackdropSource()
    check(sampler.refresh(pager));check(!sampler.refresh(pager))
    repeat(4) { tab ->
        pager.scrollX=400*tab
        val canvas=Canvas();sampler.draw(canvas,pager)
        check(canvas.draws.map { it.label }==listOf("wallpaper","panel","pager"))
        val wall=canvas.draws[0];check(wall.x == -30f && wall.y == -120f)
        val panel=canvas.draws[1];check(panel.x == -20f && panel.y == -70f)
        val native=canvas.draws.last();check(native.x == -400f*tab && native.y == 0f)
        check(native.l==0f && native.t==0f && native.r==400f && native.b==700f)
        check(canvas.stack.isEmpty() && canvas.state==Canvas.State())
    }
    // Background-only changes are observable even when pager.isDirty would remain false.
    repeat(20) { cycle ->
        decor.background=if(cycle%2==0) Drawable("new-wallpaper") else null
        check(sampler.refresh(pager));check(!sampler.refresh(pager))
        val c=Canvas();sampler.draw(c,pager)
        check(c.draws.any { it.label=="new-wallpaper" } == (cycle%2==0))
    }
    decor.background=Drawable("restored-wallpaper");check(sampler.refresh(pager))
    val background=parent.background!!;background.bounds=Rect(2,3,8,9)
    sampler.draw(Canvas(),pager);check(background.bounds.left==2 && background.bounds.bottom==9)
    background.fail=true
    val failureCanvas=Canvas()
    check(runCatching { sampler.draw(failureCanvas,pager) }.exceptionOrNull()?.message=="fixture draw failure")
    check(failureCanvas.stack.isEmpty() && failureCanvas.state==Canvas.State())
    check(background.bounds.left==2 && background.bounds.bottom==9);background.fail=false
    parent.paddingLeft=50;parent.paddingTop=100;check(sampler.refresh(pager));check(!sampler.refresh(pager))
    val clipped=Canvas();sampler.draw(clipped,pager)
    check(clipped.draws.last().l==30f && clipped.draws.last().t==30f)
    pager.y=125;check(sampler.refresh(pager));check(!sampler.refresh(pager))
    pager.parent=null;check(sampler.refresh(pager));check(!sampler.refresh(pager))
    val detached=Canvas();sampler.draw(detached,pager);check(detached.draws.map{it.label}==listOf("pager"))
    var chain:View?=null
    repeat(32) { chain=ViewGroup("ancestor").apply { this.parent=chain } }
    pager.parent=chain;check(sampler.refresh(pager));sampler.draw(Canvas(),pager)
    pager.parent=ViewGroup("overflow").apply { this.parent=chain }
    check(runCatching { sampler.refresh(pager) }.exceptionOrNull()?.message=="Home bar backdrop ancestor capacity exceeded")
    pager.parent=null;sampler.refresh(pager)
    println("PASS native backdrop command contracts: four tabs/scroll, source-local ancestor order, wallpaper-only changes x20, clipping, bounds+canvas restore on failure, reparent/detach and 32/33 capacity; JVM doubles, not pixels/ART")
}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-backdrop-source-') as temporary:
    work=Path(temporary)
    inputs=[]
    for name, text in fixtures.items():
        path=work/name
        path.write_text(text)
        inputs.append(path)
    cp=':'.join(map(str,libs))
    output=work/'classes'
    subprocess.run(['java','-Xmx512m','-cp',cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(output),
                    str(APP/'NativeBackdropSource.kt'),*map(str,inputs)],check=True)
    subprocess.run(['java','-cp',str(output)+':'+cp,'com.nice.mm.host.homebar.ChecksKt'],check=True)
