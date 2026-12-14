"""Reject host version gates outside formal adapters; no baseline or source suppressions.

This source guard is deliberately bounded, not a Java/Kotlin type checker. SDK levels,
module version display, comments, tests and docs are not host compatibility decisions.
"""
from pathlib import Path
import argparse
import re
import tempfile

ROOT = Path(__file__).resolve().parents[1]
FORMAL = (
    'core/src/main/java/com/nice/mm/core/host/versions/',
    'runtime/src/main/java/com/nice/mm/runtime/host/versions/',
)
TOKEN = re.compile(r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', re.S)
VERSION_VALUE = r'(?:\b\d[\d_]*[Ll]?\b|"\d+\.\d+(?:\.\d+)?")'
HOST_BUILD_VALUE = r'(?:\b[1-9]\d{3,}[Ll]?\b|"\d+\.\d+(?:\.\d+)?")'
HOST_VERSION = r'(?:\b(?:hostVersion(?:Code|Name)?|wechatVersion(?:Code|Name)?|versionCode|versionName|version)\b\s*(?:\(\s*\))?|\bgetLongVersionCode\s*\(\s*\))'
COMPARISON = re.compile(
    rf'(?:{HOST_VERSION})\s*(?:===?|!==?|<=?|>=?)\s*{HOST_BUILD_VALUE}'
    rf'|{HOST_BUILD_VALUE}\s*(?:===?|!==?|<=?|>=?)\s*(?:{HOST_VERSION})'
    rf'|(?:{HOST_VERSION})\s*\.\s*equals\s*\(\s*{HOST_BUILD_VALUE}'
    rf'|{HOST_BUILD_VALUE}\s*\.\s*equals\s*\([^;\n]*?(?:{HOST_VERSION})'
    rf'|(?:{HOST_VERSION})\s+(?:!in|in)\s+(?:setOf|listOf|longArrayOf|arrayOf)\s*\([^)]*{HOST_BUILD_VALUE}',
    re.I)
HOST_LITERAL = re.compile(r'(?<![\w.])3180[Ll]?(?![\w.])|"8\.0\.78"')
PAYMENT_LITERAL = re.compile(r'\b(?:new\s+)?Payment\w*\s*\([^;{}]*?(?<![\w.])3180[Ll]?(?![\w.])', re.S)
LEGACY_APPLY = re.compile(r'\b(?:\w*[Rr]egistry|registry)\s*\.\s*apply\s*\([^;{}]*?,\s*(?:\d+[Ll]?|(?:host\.)?version\s*(?:\(\s*\))?)\s*\)', re.S)


def executable(text):
    """Keep literal contents but blank comments with offsets/newlines intact."""
    return TOKEN.sub(lambda m: m.group() if re.fullmatch(r'"\d+\.\d+(?:\.\d+)?"', m.group())
                     else re.sub(r'[^\n]', ' ', m.group()), text)


def violations(path, text):
    name = path.as_posix()
    if name.startswith(FORMAL) or '/src/main/' not in name:
        return []
    code = executable(text)
    hits = [(m.start(), 'host version comparison') for m in COMPARISON.finditer(code)]
    explicit_version = r'(?:\b(?:hostVersion(?:Code|Name)?|wechatVersion(?:Code|Name)?|versionCode|versionName)\b(?:\s*\(\s*\))?|\b(?:\w+\.)?version\s*\(\s*\)|\bgetLongVersionCode\s*\(\s*\))'
    explicit_gate = re.compile(rf'{explicit_version}\s*(?:===?|!==?|<=?|>=?)\s*{VERSION_VALUE}'
                               rf'|{VERSION_VALUE}\s*(?:===?|!==?|<=?|>=?)\s*{explicit_version}', re.I)
    hits += [(m.start(), 'host version comparison') for m in explicit_gate.finditer(code)]
    hits += [(m.start(), 'hardcoded payment host version') for m in PAYMENT_LITERAL.finditer(code)]
    # Follow only simple local/file assignments. A renamed constant must not hide a
    # literal payment-adapter selection; expressions and cross-file data flow are out of scope.
    aliases = set()
    assignments = re.findall(r'\b(\w+)\s*(?::\s*(?:Long|Int|long|int))?\s*=\s*(3180[Ll]?|[A-Za-z_]\w*)\b', code)
    while True:
        added = {name for name, value in assignments if value in aliases or re.fullmatch(r'3180[Ll]?', value)}
        if added <= aliases:
            break
        aliases |= added
    if aliases:
        payment_alias = re.compile(r'\b(?:new\s+)?Payment\w*\s*\([^;{}]*?\b(?:'
                                   + '|'.join(re.escape(name) for name in sorted(aliases)) + r')\b', re.S)
        hits += [(m.start(), 'hardcoded payment host version alias') for m in payment_alias.finditer(code)]
    hits += [(m.start(), 'legacy numeric registry environment') for m in LEGACY_APPLY.finditer(code)]
    if '/features/' in name:
        hits += [(m.start(), 'host version literal in feature') for m in HOST_LITERAL.finditer(code)]
    return sorted({(code.count('\n', 0, offset) + 1, reason) for offset, reason in hits})


def check(root):
    failures = []
    for module in ('core', 'runtime', 'app', 'script-engine'):
        for path in sorted((root / module / 'src/main').rglob('*')):
            if path.suffix in ('.java', '.kt'):
                relative = path.relative_to(root)
                failures.extend(f'{relative}:{line}: {reason}'
                                for line, reason in violations(relative, path.read_text()))
    return failures


def self_test():
    host = Path('runtime/src/main/java/com/nice/mm/runtime/host/Example.kt')
    feature = Path('runtime/src/main/java/com/nice/mm/runtime/features/example/Example.java')
    bad = (
        'if (host.version() <= 1) return;',
        'if (wechatVersionCode > 0) return;',
        'if (host.version() != 3180L) return;',
        'require(version == 3180L)',
        'if (3181L <= hostVersionCode) return;',
        'if (info.versionName != "8.0.78") return',
        'if (!"8.0.78".equals(info.versionName)) return;',
        'if (versionName.equals("8.0.79")) return;',
        'if (version in setOf(3180L, 3181L)) return',
        'new PaymentTextSender(loader, 3180L);',
        'PaymentVoiceSender(loader, 3180)',
        'private const val HOST_VERSION = 3180L\nPaymentTextSender(feature, HOST_VERSION, loader)',
        'private static final long BUILD = 3180L; new PaymentTextSender(feature, BUILD, loader);',
        'val selected: Long = BUILD\nval BUILD = 3180L\nPaymentImageSender(feature, app, selected, loader)',
        'registry.apply(values, 3180L);',
        'featureRegistry.apply(values, version);',
        'registry.apply(values, host.version());',
    )
    for code in bad:
        assert violations(host, code), code
    for code in (
        '// host.version() == 3180L\ncontext.submit(work);',
        '/* require(version == 3180L) */ context.cache();',
        'if (Build.VERSION.SDK_INT >= 28) info.getLongVersionCode();',
        'String title = "version == 3180L";',
        'registry.apply(values, environment);',
        'val profile = feature.requireHostCapability(HostCapability.LEGACY_CONTRACTS)\nPaymentTextSender(feature, profile.versionCode(), loader)',
        'val width = 3180\nPaymentTextSender(feature, profile.versionCode(), loader)',
        'context.requireHostCapability(HostCapability.GAME_EMOJI_SEND);',
        'String moduleVersionName = BuildConfig.VERSION_NAME;',
        'if (version != 1 && version != 2) throw invalidFormat;',
        'if (version >= 0 && version != row.revision()) return;',
    ):
        assert not violations(host, code), code
    assert violations(feature, 'new PaymentTextSender(loader, 3180L);')
    assert violations(feature, 'long supported = 3180L;')
    assert not violations(Path(FORMAL[1] + 'v8078/Example.java'), bad[0])
    assert not violations(Path('runtime/src/test/java/Example.java'), bad[0])
    assert not violations(Path('docs/Example.md'), bad[0])
    # A newly introduced file must fail the same full-tree check, without updating any baseline.
    with tempfile.TemporaryDirectory(prefix='nice-host-version-guard-') as temporary:
        root = Path(temporary)
        target = root / feature
        target.parent.mkdir(parents=True)
        target.write_text(bad[0])
        assert check(root), 'New feature gate was hidden'
    print('PASS host-version guard positive/negative fixtures and new-file refusal')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--self-test-only', action='store_true')
    args = parser.parse_args()
    self_test()
    if not args.self_test_only:
        failures = check(args.root.resolve())
        if failures:
            print('\n'.join(failures))
            raise SystemExit(1)
        print('PASS production host version boundaries; no baseline')
