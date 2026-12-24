"""Explicit Android/3180 and 3220 declarations for JVM tests, not native/ART behavior."""
FIXTURES = {
 'android/app/Application.java': 'package android.app; public class Application { public ClassLoader getClassLoader(){return getClass().getClassLoader();} }',
 'android/os/Looper.java': 'package android.os; public class Looper { private static final Looper MAIN=new Looper(); public static Looper myLooper(){return null;} public static Looper getMainLooper(){return MAIN;} }',
 'android/view/View.java': 'package android.view; public class View { private Object tag; public Object getTag(){return tag;} public void setTag(Object value){tag=value;} }',
 'android/view/ContextMenu.java': 'package android.view; public interface ContextMenu { interface ContextMenuInfo {} }',
 'android/view/MenuItem.java': 'package android.view; public interface MenuItem {}',
 'kj5/i4.java': 'package kj5; public class i4 {}',
 'ak5/h4.java': 'package ak5; public class h4 {}',
 'im/c8.java': 'package im; public class c8 { public String G; public int field_type,field_isSend; public String field_content; }',
 'com/tencent/mm/storage/c9.java': 'package com.tencent.mm.storage; public class c9 {}',
 'com/tencent/mm/storage/e9.java': 'package com.tencent.mm.storage; public class e9 extends im.c8 { public c9 s2; public void r3(String v){G=v;s2=null;} }',
 'com/tencent/mm/storage/f9.java': 'package com.tencent.mm.storage; public class f9 extends lm.d8 { public d9 t2; public z8 s2; public void r3(String value){G=value;r=true;t2=null;} public long Bb(e9 m,boolean notify){return 1;} }',
 'vu1/d1.java': 'package vu1; public class d1 { public String a(com.tencent.mm.storage.e9 m){return m.G;} }',
 'b41/ma.java': 'package b41; public class ma { public static boolean C(com.tencent.mm.storage.e9 m){return true;} }',
 'com/tencent/mm/ui/chatting/viewitems/ps.java': 'package com.tencent.mm.ui.chatting.viewitems; public class ps { public com.tencent.mm.storage.e9 message; public com.tencent.mm.storage.e9 c(){return message;} }',
 'com/tencent/mm/ui/chatting/viewitems/o0.java': 'package com.tencent.mm.ui.chatting.viewitems; public class o0 { public void a(kj5.i4 menu,android.view.View v,android.view.ContextMenu.ContextMenuInfo i){} public void a(ak5.h4 menu,android.view.View v,android.view.ContextMenu.ContextMenuInfo i){} }',
 'oa0/d.java': 'package oa0; public class d { public ba0.a f=new ba0.a(); public Object invokeSuspend(Object value){return value;} }',
 'ba0/a.java': 'package ba0; public class a { public w90.i0 d=new w90.i0(); }',
 'w90/i0.java': 'package w90; public class i0 { public String f; }',
 'zc6/f.java': 'package zc6; public class f {}',
 'com/tencent/mm/protobuf/f.java': 'package com.tencent.mm.protobuf; public class f {}',
 'com/tencent/mm/protobuf/e.java': 'package com.tencent.mm.protobuf; public class e { public String source; public String getString(int n){if(n!=9)throw new AssertionError();return source;} public void set(int n,Object value){if(n!=9)throw new AssertionError();source=(String)value;} public int computeSize(){return 0;} public void writeFields(zc6.f out){} public void writeFields(me6.f out){} }',
 'pc5/v27.java': 'package pc5; public class v27 extends com.tencent.mm.protobuf.e {}',
 's61/v2.java': 'package s61; public class v2 {}',
 'qi0/o3.java': 'package qi0; public class o3 { public static String a(s61.v2 info){return "<msgsource/>";} }',
 's61/q1.java': 'package s61; public class q1 { public String I(v2 info){return "<msgsource/>";} }',
 'com/tencent/mm/modelbase/o.java': 'package com.tencent.mm.modelbase; public class o { public m a=new m(); }',
 'com/tencent/mm/modelbase/m.java': 'package com.tencent.mm.modelbase; public class m { public com.tencent.mm.protobuf.f a; }',
 'com/tencent/mm/modelbase/u0.java': 'package com.tencent.mm.modelbase; public interface u0 {}',
 'com/tencent/mm/network/s.java': 'package com.tencent.mm.network; public interface s {}',
 'pc5/h27.java': 'package pc5; public class h27 extends com.tencent.mm.protobuf.f { public java.util.LinkedList<kk0> e=new java.util.LinkedList<>(); }',
 'c72/y.java': 'package c72; public class y { public com.tencent.mm.modelbase.o d=new com.tencent.mm.modelbase.o(); public int doScene(com.tencent.mm.network.s s,com.tencent.mm.modelbase.u0 u){return 1;} }',
}
for owner, field in [('ot','i'),('h37','t'),('q76','p'),('kk0','p')]:
 FIXTURES[f'pc5/{owner}.java'] = f'package pc5; public class {owner} {{ public String {field}; public int op(int operation,Object[] args){{return 0;}} }}'

# The same class name (storage.f9) has different roles in the two profiles.
FIXTURES.update({
 'lm/d8.java': 'package lm; public class d8 { public String G,field_content; public int field_type,field_isSend; public boolean r; }',
 'com/tencent/mm/storage/g9.java': 'package com.tencent.mm.storage; public class g9 { public long a(f9 m,boolean n,boolean u){return 1;} }',
 'aw1/d1.java': 'package aw1; public class d1 { public String a(com.tencent.mm.storage.f9 m){return m.G;} }',
 'eb0/d.java': 'package eb0; public class d { public final ra0.a f=new ra0.a(); public Object invokeSuspend(Object x){return x;} }',
 'ra0/a.java': 'package ra0; public class a { public final ma0.i0 d=new ma0.i0(); }',
 'ma0/i0.java': 'package ma0; public class i0 { public String f; }',
 'me6/f.java': 'package me6; public class f {}',
 'gd5/o37.java': 'package gd5; public class o37 extends com.tencent.mm.protobuf.e {}',
 'n71/u1.java': 'package n71; public class u1 {}',
 'fj0/s3.java': 'package fj0; public class s3 { public static String a(n71.u1 info){return null;} }',
})
for owner, field in [('ut','i'), ('a47','t'), ('el0','p')]:
 FIXTURES[f'gd5/{owner}.java'] = f'package gd5; public class {owner} {{ public String {field}; public int op(int code,Object... args){{return 0;}} }}'

FIXTURES.update({
 'com/tencent/mm/storage/d9.java': 'package com.tencent.mm.storage; public class d9 {}',
 'com/tencent/mm/storage/z8.java': 'package com.tencent.mm.storage; public class z8 {}',
 'com/tencent/mm/ui/chatting/viewitems/ws.java': 'package com.tencent.mm.ui.chatting.viewitems; public class ws { public com.tencent.mm.storage.f9 message; public com.tencent.mm.storage.f9 c(){return message;} }',
 'w41/oa.java': 'package w41; public class oa { public static boolean C(com.tencent.mm.storage.f9 message){return true;} }',
 'gd5/c37.java': 'package gd5; public class c37 extends com.tencent.mm.protobuf.f { public java.util.LinkedList<el0> e=new java.util.LinkedList<>(); }',
 'j82/y.java': 'package j82; public class y { public com.tencent.mm.modelbase.o d=new com.tencent.mm.modelbase.o(); public int doScene(com.tencent.mm.network.s s,com.tencent.mm.modelbase.u0 u){return 1;} }',
})
