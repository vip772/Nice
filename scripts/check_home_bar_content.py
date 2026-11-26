"""Check actual compiled renderer calls for ComposeView.Content self-recursion.

No platform doubles or simulated recursion: javap reads the SDK/Compose compiler output.
This is a call-target check, not ART, pixel, touch or performance acceptance.
"""
from pathlib import Path
import argparse
import re
import subprocess


ROOT = Path(__file__).resolve().parents[1]


def check_source() -> None:
    source = (ROOT / 'app/src/main/java/com/nice/mm/host/homebar/ComposeHomeBar.kt').read_text()
    assert 'this@ComposeHomeBar.HomeBarContent()' in source, 'Qualify the renderer content receiver'
    assert 'private fun HomeBarContent()' in source, 'Use a renderer-specific content name'
    assert not re.search(r'private\s+fun\s+Content\s*\(', source), 'Avoid shadowing ComposeView.Content'
    print('PASS renderer-specific source content name and explicit receiver')


def check(classes: Path) -> str:
    package = classes / 'com/nice/mm/host/homebar'
    paths = sorted(package.glob('ComposeHomeBar*.class'))
    if not paths:
        raise AssertionError('Missing freshly compiled ComposeHomeBar classes')
    names = [str(path.relative_to(classes).with_suffix('')).replace('/', '.') for path in paths]
    result = subprocess.run(['javap', '-p', '-c', '-classpath', str(classes), *names],
                            capture_output=True, text=True, check=True)
    calls = [line.strip() for line in result.stdout.splitlines()
             if re.search(r'\binvoke\w*\s', line)]
    recursive = [line for line in calls if re.search(
        r'(?:androidx/compose/ui/platform/)?(?:AbstractComposeView|ComposeView)\.Content:', line)]
    if recursive:
        raise AssertionError('Renderer setContent invokes ComposeView.Content and re-enters itself: '
                             + '; '.join(recursive))
    content_calls = [line for line in calls if re.search(r'(?:\.|\s)HomeBarContent:', line)]
    if not content_calls:
        raise AssertionError('Renderer does not invoke its own HomeBarContent composable')
    print('PASS compiled renderer calls its own HomeBarContent; zero ComposeView.Content calls')
    return '\n'.join(content_calls) + '\n'


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--classes', type=Path)
    parser.add_argument('--source-only', action='store_true')
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    if args.source_only:
        check_source()
    else:
        if args.classes is None:
            parser.error('--classes is required unless --source-only is used')
        report = check(args.classes)
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(report)
