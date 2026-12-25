"""Offline rebuild of the panel encoder and packet timer with clang 18 and an NDK r27c sysroot.
Source: https://github.com/YunJavaPro/Silk-Codec-Android (v1.0.6). Only Skype SDK C files.
Arguments: upstream checkout, sysroot, directory containing libclang_rt.builtins-*-android.a, output.
"""
from pathlib import Path
import re
import shutil
import subprocess as sp
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PIN = 'c09fc1f534c7435c7b4c11a84a4632c6d177e1b9'
SDK = 'silk-codec/src/main/jni/silk'
JNI = ROOT / 'runtime/src/main/cpp/panel_silk.c'
FLAGS = ['-O2', '-fPIC', '-fvisibility=hidden', '-ffunction-sections', '-fdata-sections',
         '-fwrapv', '-fno-strict-aliasing', '-DNDEBUG', '-DNO_ASM', '-DEMBEDDED_ARM=0',
         '-Wno-shift-negative-value', '-Wno-tautological-pointer-compare', '-Wno-absolute-value']


def sdk_sources(repo, work):
    # Use exactly the pinned tree, not local edits, generated objects or other codecs.
    archive = work / 'sdk.tar'
    sp.run(['git', '-C', repo, 'archive', '-o', archive, PIN, SDK], check=True)
    sp.run(['tar', '-xf', archive, '-C', work], check=True)
    sdk = work / SDK
    # The panel already filters DC/rumble before equalization. Do not cascade the
    # speech encoder's adaptive 80–150 Hz input filter over that tuned signal.
    header = sdk / 'src/SKP_Silk_define.h'
    content, count = re.subn(r'(?m)^#define HIGH_PASS_INPUT[ 	]+1\b',
                             '#define HIGH_PASS_INPUT 0', header.read_text())
    if count != 1:
        raise RuntimeError('Unexpected SDK high-pass option')
    header.write_text(content)
    return ['-I', sdk / 'interface', '-I', sdk / 'src', *sorted((sdk / 'src').glob('*.c'))]


def build(repo, sysroot, builtins, output):
    linker = shutil.which('ld.lld-18')
    if not linker:
        raise SystemExit('ld.lld-18 required')
    with tempfile.TemporaryDirectory() as temp:
        sources = sdk_sources(repo, Path(temp))
        for abi, arch, triple, target in [
            ('arm64-v8a', 'aarch64', 'aarch64-linux-android', 'aarch64-linux-android27'),
            ('armeabi-v7a', 'arm', 'arm-linux-androideabi', 'armv7a-linux-androideabi27'),
        ]:
            lib = sysroot / 'usr/lib' / triple / '27'
            dest = output / abi / 'libnice_panel_silk.so'
            dest.parent.mkdir(exist_ok=True, parents=True)
            sp.run(['clang-18', '--target=' + target, '--sysroot=' + str(sysroot),
                    '--ld-path=' + linker, '-shared', '-nostdlib', '-fstack-protector-strong',
                    *FLAGS, '-Wl,-z,defs,-z,relro,-z,now,-z,noexecstack,-z,max-page-size=16384',
                    '-Wl,--gc-sections,--strip-all,-soname,' + dest.name, lib / 'crtbegin_so.o',
                    JNI, *sources, builtins / f'libclang_rt.builtins-{arch}-android.a',
                    lib / 'libm.so', lib / 'libc.so', lib / 'crtend_so.o', '-o', dest], check=True)
            print(abi, dest.stat().st_size)


if __name__ == '__main__':
    build(*(Path(a).resolve() for a in sys.argv[1:]))
