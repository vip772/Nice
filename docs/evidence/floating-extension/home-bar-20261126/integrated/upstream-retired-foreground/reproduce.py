from pathlib import Path
import hashlib
import json
import runpy
import subprocess
import sys

sys.dont_write_bytecode = True
ROOT = Path('/root/workspace/Nice')
WORK = Path(__file__).resolve().parent / 'run2'
WORK.mkdir()
BASE = runpy.run_path(str(ROOT / 'scripts/check_monet.py'), run_name='nice_review_import')
FIXTURE = ROOT / 'scripts/fixtures/monet'
DRIVER = WORK.parent / 'MonetRetiredForegroundChecks.java'
RESULTS = []


def hashes(paths):
    return {str(path): hashlib.sha256(path.read_bytes()).hexdigest() for path in sorted(set(paths))}


def run(command, log_path):
    result = subprocess.run(list(map(str, command)), cwd=ROOT, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, timeout=90)
    log_path.write_text('COMMAND: ' + ' '.join(map(str, command)) + '\n'
                        + result.stdout + '\nEXIT: ' + str(result.returncode) + '\n')
    print(log_path.name + ' exit=' + str(result.returncode), flush=True)
    print(result.stdout, end='', flush=True)
    return result.returncode


for label, revision in [('current', None), ('upstream', '0d20f6b')]:
    out = WORK / label
    out.mkdir()
    source_root = BASE['production_root'](out, revision)
    generated = out / 'platform'
    for name, text in BASE['platform'].SOURCES.items():
        path = generated / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    sources = sorted((source_root / BASE['CORE']).rglob('*.java'))
    sources += sorted((source_root / BASE['PRODUCTION'][1]).glob('*.java'))
    sources += [source_root / BASE['PRODUCTION'][2]]
    sources += sorted(FIXTURE.glob('*.java'))
    sources += sorted(generated.rglob('*.java'))
    sources += [ROOT / 'core/src/test/java/com/nice/mm/core/MonetSettingChecks.java', DRIVER]
    before = hashes(sources)
    (out / 'inputs-before.json').write_text(json.dumps(before, indent=2) + '\n')
    args_file = out / 'javac.args'
    args_file.write_text('\n'.join('"' + str(path) + '"' for path in sources) + '\n')
    classes = out / 'classes'
    classes.mkdir()
    compile_exit = run(['javac', '-J-Xmx256m', '--release', '17', '-encoding', 'UTF-8',
                        '-d', classes, '@' + str(args_file)], WORK / (label + '-compile.log'))
    if compile_exit:
        raise RuntimeError(label + ' compilation failed; reproduction not established')
    test_exit = run(['java', '-Xmx192m', '-ea', '-cp', classes,
                     'com.nice.mm.runtime.host.monet.MonetRetiredForegroundChecks'],
                    WORK / (label + '-test.log'))
    after = hashes(sources)
    assert before == after, 'Compilation or test inputs drifted'
    RESULTS.append({'label': label, 'revision': revision or 'working-tree',
                    'compileExit': compile_exit, 'testExit': test_exit,
                    'inputCount': len(before), 'inputsStable': True})

    if label == 'current':
        original = source_root / BASE['PRODUCTION'][1] / 'MonetServices.java'
        text = original.read_text()
        old = 'if (owner == null || !owner.active()) return;\n        owner.writing++;'
        assert text.count(old) == 1, 'Handoff guard changed; review the temporary fix'
        fixed = WORK / 'fixed-source' / 'MonetServices.java'
        fixed.parent.mkdir()
        fixed.write_text(text.replace(old, 'if (owner == null) return;\n        owner.writing++;', 1))
        fixed_classes = WORK / 'fixed-classes'
        fixed_classes.mkdir()
        fix_compile_exit = run(['javac', '-J-Xmx256m', '--release', '17', '-encoding', 'UTF-8',
                                '-cp', classes, '-d', fixed_classes, fixed], WORK / 'fixed-compile.log')
        if fix_compile_exit:
            raise RuntimeError('Temporary minimal-fix compilation failed')
        fix_test_exit = run(['java', '-Xmx192m', '-ea', '-cp', str(fixed_classes) + ':' + str(classes),
                             'com.nice.mm.runtime.host.monet.MonetRetiredForegroundChecks'],
                            WORK / 'fixed-test.log')
        RESULTS.append({'label': 'current-temporary-fix', 'compileExit': fix_compile_exit,
                        'testExit': fix_test_exit,
                        'change': 'releaseForeground permits the TAG owning retired owner to return its original baseline',
                        'sourceSHA256': hashlib.sha256(fixed.read_bytes()).hexdigest()})

(WORK / 'results.json').write_text(json.dumps(RESULTS, indent=2) + '\n')
assert [entry['testExit'] for entry in RESULTS] == [1, 0, 1], RESULTS
print('CONFIRMED: current and upstream fail the same late-handoff assertion; temporary minimal fix passes.')
