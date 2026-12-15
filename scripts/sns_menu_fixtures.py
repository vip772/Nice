"""Shared isolated Android and SNS menu ABI doubles."""


def extend(base, modern):
    values = dict(base)
    values['android/media/MediaMetadataRetriever.java'] = values['android/media/MediaMetadataRetriever.java'].replace(
        'public static final int METADATA_KEY_DURATION=9;',
        'public static final int METADATA_KEY_DURATION=9,METADATA_KEY_VIDEO_WIDTH=18,METADATA_KEY_VIDEO_HEIGHT=19,OPTION_CLOSEST_SYNC=2;public android.graphics.Bitmap getScaledFrameAtTime(long t,int o,int w,int h){return null;}')
    if modern:
        renames = [('pc5.jp4', 'gd5.bs4'), ('pc5.da0', 'gd5.na0'), ('mh4.s0', 'com.tencent.mm.plugin.sns.data.s0'),
                   ('mh4.z0', 'com.tencent.mm.plugin.sns.data.a1'), ('com.tencent.mm.storage.r7', 'com.tencent.mm.storage.s7')]
        for old, new in renames:
            text = values.pop(old.replace('.', '/') + '.java')
            oldpkg, oldname = old.rsplit('.', 1)
            newpkg, newname = new.rsplit('.', 1)
            text = text.replace('package ' + oldpkg + ';', 'package ' + newpkg + ';')
            text = text.replace(oldname, newname) if oldname != 's0' else text
            values[new.replace('.', '/') + '.java'] = text
        for key, text in list(values.items()):
            for old, new in renames:
                text = text.replace(old, new)
            values[key] = text
        values['gd5/na0.java'] = 'package gd5;public class na0 {public int e;public java.util.LinkedList<bs4> h=new java.util.LinkedList<>();}'
        for old, new in [('gk4/c', 'zk4/c'), ('gk4/d', 'zk4/d'), ('gk4/n0', 'zk4/n0')]:
            values[new + '.java'] = values.pop(old + '.java').replace('package gk4;', 'package zk4;')
        values['com/tencent/mm/plugin/sns/model/p4.java'] = values['com/tencent/mm/plugin/sns/model/p4.java'].replace(' ej()', ' Hj()').replace(' Gj()', ' jk()').replace(' Tj()', ' wk()').replace('t7', 's7').replace(' Jj()', ' mk()')
        values['com/tencent/mm/plugin/sns/model/s7.java'] = values.pop('com/tencent/mm/plugin/sns/model/t7.java').replace('class t7', 'class s7')
        values['com/tencent/mm/plugin/sns/storage/f2.java'] = values['com/tencent/mm/plugin/sns/storage/f2.java'].replace(' L1(', ' V1(')
        values['cl4/p.java'] = 'package cl4;public class p {public gd5.ek6 j1(){return new gd5.ek6();}}'
        values['gd5/ek6.java'] = 'package gd5;public class ek6 {public java.util.List<Long> d=java.util.List.of();}'
        values['yk4/w0.java'] = 'package yk4;public class w0 {public android.widget.TextView d;public cl4.p g;public Object invokeSuspend(Object value){return value;}}'
        values['w41/z1.java'] = 'package w41;public class z1 {public static String u(){return "fixture-account";}}'
    values['im/t6.java'] = 'package im;public class t6 {public byte[] p0(){return null;}}'
    values['lm/t6.java'] = 'package lm;public class t6 {public byte[] p0(){return null;}}'
    return values
