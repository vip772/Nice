#!/usr/bin/env python3
"""Compile the current production drag consumer and exercise it with real coroutines/manual frames.
Static integration assertions do not substitute for device input, animations or frame measurements.
"""
from pathlib import Path
import hashlib
import json
import subprocess
import tempfile
from check_home_bar_ui import resolve

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / 'app/src/main/java/com/nice/mm/host/homebar/animation/DragTargetUpdates.kt'
fixture = ROOT / 'scripts/fixtures/home_bar/DragTargetChecks.kt'
animation = ROOT / 'app/src/main/java/com/nice/mm/host/homebar/animation/DampedDragAnimation.kt'
bar = ROOT / 'app/src/main/java/com/nice/mm/host/homebar/FloatingBottomBar.kt'
s = animation.read_text()
assert s.index('beginDrag()\n                    press()') < s.index('onDragStarted(down.position)')
assert 'requestedValue by mutableFloatStateOf' in s
update = s.split('    fun updateValue(', 1)[1].split('    fun finishDrag(', 1)[0]
assert 'dragUpdates.offer(requestedValue)' in update and 'launch' not in update
assert 'if (!dragging || closed) return' in update
assert 'dragUpdates.stop()' in s.split('    fun animateToValue(', 1)[1]
assert 'dragUpdates.close()' in s.split('    fun close()', 1)[1].split('    fun press()', 1)[0]
b = bar.read_text()
move = b.split('            onDrag = {', 1)[1].split('            onTap = {', 1)[0]
assert 'launch' not in move and 'dragOffset += dragAmount.x' in move
assert b.count('finishDrag(') == 2
# The live offset feeds placement before coordinate-dependent glass drawing and the local press light.
shader = ROOT / 'app/src/main/java/com/nice/mm/host/homebar/animation/InteractiveHighlight.kt'
assert 'nextFrame = { withFrameNanos {} }' in s and 'kotlinx.coroutines.android.awaitFrame' not in s
assert 'fun indicatorOffset() = homeBarIndicatorOffset(dampedDragAnimation.value, tabWidthPx, isLtr)' in b
pill = b.split('if (tabWidthPx > 0f)', 1)[1].split('.drawHomeBarBackdrop(', 1)[0]
assert '.absoluteOffset { IntOffset(indicatorOffset() + panelOffset.fastRoundToInt(), 0) }' in pill
assert 'Offset(center + indicatorOffset(), size.height / 2f)' in b
assert 'pointerInput' not in shader.read_text() and 'gestureModifier' not in b
colors = ROOT / 'app/src/main/java/com/nice/mm/host/homebar/HomeBarColorPolicy.kt'
color_fixture = ROOT / 'scripts/fixtures/home_bar/HomeBarColorChecks.kt'
renderer = ROOT / 'app/src/main/java/com/nice/mm/host/homebar/ComposeHomeBar.kt'
r = renderer.read_text()
assert 'selectedIndex = { state.targetIndex() }' in r
assert r.index('val palette = homeBarColors(') < r.index('if (!configuration.floating())')
assert 'containerColor = container' in r and 'FloatingBottomBarDefaults.colors(container, active, inactive, active)' in r
assert 'ColorFilter.tint(tint)' in r and r.count('palette.tintNativeActive') == 2
assert 'surfaces = monetColors?.surfaces() == true' in r
assert 'NativeIconBitmaps(resources).use' in r
files, _ = resolve()
libs = [p for p in files if p.suffix == '.jar' and any(n in p.name for n in
        ('kotlin-compiler-embeddable-', 'kotlin-stdlib-', 'kotlin-reflect-', 'kotlin-script-runtime-',
         'kotlin-daemon-embeddable-', 'kotlinx-coroutines-core-jvm-', 'annotations-'))]
snapshot = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
            for p in (source, fixture, animation, bar, shader, colors, color_fixture, renderer, Path(__file__))}
with tempfile.TemporaryDirectory(prefix='nice-homebar-drag-') as temp:
    cp = ':'.join(map(str, libs))
    subprocess.run(['java', '-Xmx512m', '-cp', cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', cp,
                    '-d', temp, str(source), str(fixture), str(colors), str(color_fixture)], check=True)
    subprocess.run(['java', '-cp', temp + ':' + cp,
                    'com.nice.mm.host.homebar.animation.DragTargetChecksKt'], check=True)
    subprocess.run(['java', '-cp', temp + ':' + cp,
                    'com.nice.mm.host.homebar.HomeBarColorChecksKt'], check=True)
for name, digest in snapshot.items():
    assert hashlib.sha256((ROOT / name).read_bytes()).hexdigest() == digest, name
print('PASS gesture integration assertions and unchanged current-tree inputs')
print(json.dumps(snapshot, sort_keys=True))
