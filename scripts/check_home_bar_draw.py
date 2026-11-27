#!/usr/bin/env python3
"""Check current homebar draw isolation and native-capture phase; not an ART drawing test."""
from pathlib import Path
import argparse
import hashlib
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument('--source-only', action='store_true')
parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[1])
args = parser.parse_args()
root = args.root
app = root / 'app/src/main/java/com/nice/mm/host/homebar'
runtime = root / 'runtime/src/main/java/com/nice/mm/runtime/host/homebar'
source = app / 'ViewBackdrop.kt'
s = source.read_text()
draw = s.split('class ViewBackdrop(', 1)[1].split('    override fun DrawScope.drawBackdrop(', 1)[1]
assert 'recordSource(' not in draw and 'view.draw(' not in draw, 'Native View.draw still runs inside Compose draw'
assert 'backdrop.captureBeforeDraw()' in s.split('private val preDraw =', 1)[1].split('private val layout =', 1)[0]
assert 'private fun recordSource(key:' in s
assert 'view.windowToken !== key.window.value' in s
assert 'if (!captureInProgress || !resources.active()' in s
replay = s.split('if (!captureInProgress || !resources.active()', 1)[1].split('drawIntoCanvas', 1)[0]
assert 'captureState.invalidate()' in replay and 'return@record' in replay
assert 'captureState.decide(key)' in s.split('fun captureBeforeDraw()', 1)[1].split('override fun', 1)[0]
boundary = app / 'HomeBarHostView.kt'
b = boundary.read_text()
assert 'guard.draw { drawChildren(canvas) }' in b and 'canvas.restoreToCount(checkpoint)' in b.split('finally', 1)[1]
renderer = app / 'ComposeHomeBar.kt'
assert 'HomeBarHostView(activity, drawGuard)' in renderer.read_text()
assert 'host.addView(view, FrameLayout.LayoutParams(-1, -2))' in renderer.read_text()
assert 'val mount = hostView ?: view' in renderer.read_text()
owner = runtime / 'HomeBarOwner.kt'
o = owner.read_text().split('override fun failure(failure: Throwable)', 1)[1].split('fun scrollState', 1)[0]
assert 'retiring = true' in o and 'retirementPending = true' in o and 'queueCleanup()' in o
assert 'requestReinstallation' not in o and 'failed(failure)' not in o
entry = s.split('fun rememberViewBackdrop(', 1)[1].split('val graphicsLayer = rememberGraphicsLayer()', 1)[0]
assert 'if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return EmptyViewBackdrop' in entry
assert 'enabled = configuration.backdrop()' in renderer.read_text()
assert 'private object EmptyViewBackdrop : Backdrop' in s
print('PASS source integration: native capture precedes Compose draw; native Compose host guarded; deferred per-window retirement')
before = {}
if not args.source_only:
    from check_home_bar_ui import resolve
    files, _ = resolve()
    libs = [p for p in files if p.suffix == '.jar' and any(n in p.name for n in
            ('kotlin-compiler-embeddable-', 'kotlin-stdlib-', 'kotlin-reflect-', 'kotlin-script-runtime-',
             'kotlin-daemon-embeddable-', 'kotlinx-coroutines-core-jvm-', 'annotations-'))]
    fixture = root / 'scripts/fixtures/home_bar/HomeBarDrawChecks.kt'
    inputs = [source, boundary, renderer, owner, app / 'HomeBarDrawGuard.kt',
              app / 'ViewBackdropCaptureState.kt', fixture, Path(__file__)]
    before = {p: hashlib.sha256(p.read_bytes()).hexdigest() for p in inputs}
    cp = ':'.join(map(str, libs))
    with tempfile.TemporaryDirectory(prefix='nice-homebar-draw-') as work:
        subprocess.run(['java', '-Xmx512m', '-cp', cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                        '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', cp, '-d', work,
                        str(app / 'HomeBarDrawGuard.kt'), str(app / 'ViewBackdropCaptureState.kt'), str(fixture)], check=True)
        subprocess.run(['java', '-cp', work + ':' + cp, 'com.nice.mm.host.homebar.HomeBarDrawChecksKt'], check=True)
    assert all(hashlib.sha256(p.read_bytes()).hexdigest() == digest for p, digest in before.items())
    print('PASS current-tree inputs unchanged; device cause and pixel correctness require separate evidence')