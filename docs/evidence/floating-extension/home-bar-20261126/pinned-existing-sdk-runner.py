#!/usr/bin/env python3
"""Reuse the exact current first-chat SDK, then run original pinned javac/JVM drivers.

Only the two original SDK compilation statements are removed, with fixed AST shape
checks. No Gradle/APK, phone operation, production edit or SDK recompilation.
The runner itself never waits for another process. Its work directory must be fresh
and below /tmp; the first-chat stamp must already exist and match every current
production, dependency and compiler input before the original run() can execute.
"""
from __future__ import annotations

import argparse
import ast
import copy
import hashlib
import json
import os
from pathlib import Path
import sys

sys.dont_write_bytecode = True
REPO = Path('/root/workspace/Nice').resolve()
SOURCE = REPO / 'scripts/check_pinned_groups.py'
TMP = Path('/tmp').resolve()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise RuntimeError(message)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def unique_pairs(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, 'Duplicate SDK stamp key: ' + str(key))
        result[key] = value
    return result


def shape(node: ast.AST) -> str:
    return ast.dump(node, include_attributes=False)


def statement(source: str) -> ast.stmt:
    module = ast.parse(source)
    require(len(module.body) == 1, 'Internal expected-shape template is not one statement')
    return module.body[0]


def current_production() -> set[Path]:
    return {path for folder in ('core', 'runtime', 'script-engine')
            for path in (REPO / folder / 'src/main/java').rglob('*')
            if path.suffix in ('.java', '.kt')}


def read_stamp(path: Path) -> dict[str, str]:
    require(path.is_file(), 'Completed first-chat SDK stamp missing: ' + str(path))
    data = json.loads(path.read_text(), object_pairs_hook=unique_pairs)
    require(isinstance(data, dict) and bool(data), 'SDK stamp must be a nonempty path/hash object')
    for key, value in data.items():
        require(isinstance(key, str) and Path(key).is_absolute(), 'SDK stamp paths must be absolute')
        require(isinstance(value, str) and len(value) == 64
                and all(char in '0123456789abcdef' for char in value), 'Invalid SDK SHA256 for ' + key)
        require(Path(key).is_file(), 'Stamped SDK input missing: ' + key)
        require(sha256(Path(key)) == value, 'SDK input drift: ' + key)
    stamped_production = {Path(key) for key in data
                          if any(Path(key).is_relative_to(REPO / folder / 'src/main/java')
                                 for folder in ('core', 'runtime', 'script-engine'))}
    require(stamped_production == current_production(),
            'SDK stamp production set differs from current tree; added/deleted sources are forbidden')
    return data


def patched_module(text: str) -> ast.Module:
    original = ast.parse(text, filename=str(SOURCE))
    runs = [node for node in original.body if isinstance(node, ast.FunctionDef) and node.name == 'run']
    require(len(runs) == 1, 'Expected exactly one original run()')
    run = runs[0]
    require([arg.arg for arg in run.args.args] == ['work'] and not run.args.defaults
            and run.args.vararg is None and run.args.kwarg is None, 'Original run signature changed')
    expected_setup = [statement("sdk = work / 'sdk'"),
                      statement('sdk.mkdir(exist_ok=True)'),
                      statement("cp = ':'.join(map(str, [sdk, *deps]))")]
    require(len(run.body) > 5 and all(shape(run.body[index]) == shape(expected)
            for index, expected in enumerate(expected_setup)), 'Original SDK setup shape changed')
    expected_kotlin = statement("""subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
        '-classpath', cp, '-d', str(sdk), *map(str, kotlin + java)], check=True)""")
    expected_java = statement("""subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk),
        *map(str, java)], check=True)""")
    require(shape(run.body[3]) == shape(expected_kotlin)
            and shape(run.body[4]) == shape(expected_java),
            'Refuse to skip anything except the two exact original SDK compiler statements')
    calls = [node for node in ast.walk(run) if isinstance(node, ast.Call)
             and isinstance(node.func, ast.Attribute) and isinstance(node.func.value, ast.Name)
             and node.func.value.id == 'subprocess' and node.func.attr == 'run']
    require(len(calls) == 6, 'Original pinned subprocess graph changed; expected six call sites')
    suite_loops = [node for node in ast.walk(run) if isinstance(node, ast.For)
                   and isinstance(node.target, ast.Name) and node.target.id == 'suite']
    require(len(suite_loops) == 1 and ast.literal_eval(suite_loops[0].iter)
            == ('PinnedGroupSharingChecks', 'PinnedGroupModelChecks', 'RuntimeHookChecks'),
            'Original direct-consumer suite list changed')
    require(any(isinstance(node, ast.Constant)
                and node.value == 'com.nice.mm.runtime.PinnedGroupInstallChecks' for node in ast.walk(run)),
            'Original real pinned installer driver is absent')
    require(isinstance(original.body[-1], ast.If)
            and shape(original.body[-1].test)
            == shape(ast.parse("os.environ.get('NICE_PINNED_WORK')", mode='eval').body),
            'Expected original top-level work/run dispatch as the final statement')
    top_calls = [node for node in ast.walk(original.body[-1]) if isinstance(node, ast.Call)
                 and isinstance(node.func, ast.Name) and node.func.id == 'run']
    require(len(top_calls) == 2, 'Original top-level runner shape changed')
    # Do not execute the original auto-run branch. Preserve its imports and definitions.
    patched = copy.deepcopy(original)
    patched.body.pop()
    modified_run = next(node for node in patched.body
                        if isinstance(node, ast.FunctionDef) and node.name == 'run')
    del modified_run.body[3:5]
    # The retained run body is byte-for-byte equivalent in AST shape to the original
    # except these two statements: every javac/JVM driver and all assertions remain.
    expected_remaining = run.body[:3] + run.body[5:]
    require([shape(node) for node in modified_run.body] == [shape(node) for node in expected_remaining],
            'Unexpected alteration of retained pinned run body')
    return ast.fix_missing_locations(patched)


def fingerprints(paths) -> dict[str, str]:
    return {str(path): sha256(path) for path in sorted(set(paths))}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk-work', type=Path, required=True,
                        help='Completed check_immersive_first_chat work containing sdk/ and sdk-input-sha256.json')
    parser.add_argument('--work', type=Path, required=True, help='Fresh output directory below /tmp')
    options = parser.parse_args()
    sdk_work = options.sdk_work.resolve(strict=True)
    sdk_target = (sdk_work / 'sdk').resolve(strict=True)
    stamp_path = sdk_work / 'sdk-input-sha256.json'
    work = options.work.resolve()
    require(sdk_work.is_dir() and sdk_target.is_dir(), 'Completed SDK work and sdk directory required')
    require(work != TMP and work.is_relative_to(TMP), 'Output is restricted to a fresh /tmp child directory')
    require(not work.is_relative_to(sdk_work) and not sdk_work.is_relative_to(work),
            'Output work directory must not overlap the reused SDK work')
    require(not work.exists() or work.is_dir() and not any(work.iterdir()), 'Use a fresh empty --work')
    stamp = read_stamp(stamp_path)
    stamp_digest = sha256(stamp_path)
    for relative in ('com/nice/mm/runtime/RuntimeServices.class',
                     'com/nice/mm/runtime/SharedHomeBarTargets.class',
                     'com/nice/mm/runtime/host/NativeFrostHandoff.class',
                     'com/nice/mm/runtime/host/groupbar/GroupBarRuntime.class'):
        require((sdk_target / relative).is_file(), 'Completed affected production class missing: ' + relative)
    source_text = SOURCE.read_text()
    module = patched_module(source_text)
    source_digest = sha256(SOURCE)
    sys.path.insert(0, str(REPO / 'scripts'))
    namespace = {'__file__': str(SOURCE), '__name__': 'nice_pinned_reuse_original'}
    # Only original imports, fixture-free SDK input construction and definitions run
    # here; patched_module already removed the final top-level auto-run branch.
    exec(compile(module, str(SOURCE), 'exec'), namespace)
    require(Path(namespace['root']).resolve() == REPO, 'Original runner resolved a different repository')
    inputs = set(namespace['java']) | set(namespace['kotlin']) | set(namespace['deps'])
    inputs.update(namespace['libs'].glob('*.jar'))
    require(fingerprints(inputs) == stamp,
            'Pinned dependency/compiler/source input set differs from completed first-chat SDK stamp')
    fixture_inputs = list((REPO / 'scripts').rglob('*.py'))
    fixture_inputs += list((REPO / 'scripts/fixtures').rglob('*.java'))
    fixture_inputs += list((REPO / 'scripts/fixtures').rglob('*.kt'))
    fixture_inputs += list((REPO / 'runtime/src/test/java').rglob('*.java'))
    fixture_inputs += [Path(__file__).resolve()]
    fixture_snapshot = fingerprints(fixture_inputs)
    sdk_snapshot = fingerprints(sdk_target.rglob('*.class'))
    work.mkdir(parents=True, exist_ok=True)
    sdk_link = work / 'sdk'
    require(not os.path.lexists(sdk_link), 'Output sdk path already exists; never replace or move it')
    require(sdk_target.is_absolute(), 'SDK symlink target must be verified absolute')
    sdk_link.symlink_to(str(sdk_target), target_is_directory=True)
    require(sdk_link.is_symlink() and os.readlink(sdk_link) == str(sdk_target)
            and sdk_link.resolve(strict=True) == sdk_target,
            'Absolute SDK symlink target verification failed')
    receipt = {'source': str(SOURCE), 'source_sha256': source_digest,
               'sdk_work': str(sdk_work), 'sdk_target': str(sdk_target),
               'sdk_stamp': str(stamp_path), 'sdk_stamp_sha256': stamp_digest,
               'sdk_input_count': len(stamp), 'production_source_count': len(current_production()),
               'sdk_class_count': len(sdk_snapshot), 'fixture_input_count': len(fixture_snapshot),
               'removed_call_sites': ['exact original K2JVMCompiler SDK compilation',
                                      'exact original javac SDK compilation'],
               'preserved_suites': ['PinnedGroupSharingChecks', 'PinnedGroupModelChecks',
                                    'RuntimeHookChecks', 'PinnedGroupInstallChecks'],
               'gradle': False, 'apk': False, 'sdk_recompiled': False, 'status': 'started'}
    (work / 'reuse-inputs.json').write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + '\n')
    print('REUSE verified completed first-chat SDK; skipping exactly two original SDK compiler calls.', flush=True)
    print('Original pinned suite PASS text below inherits the verified SDK result; no SDK recompile occurs.', flush=True)
    namespace['run'](work)
    require(sha256(SOURCE) == source_digest, 'Original pinned runner changed during checks')
    require(sha256(stamp_path) == stamp_digest and read_stamp(stamp_path) == stamp,
            'Completed SDK stamp/input changed during checks')
    require(fingerprints(inputs) == stamp, 'Source/dependency/compiler inputs drifted during checks')
    require(fingerprints(sdk_target.rglob('*.class')) == sdk_snapshot, 'Reused SDK classes changed during checks')
    require(fingerprints(fixture_inputs) == fixture_snapshot, 'Regression fixture inputs changed during checks')
    require(sdk_link.is_symlink() and os.readlink(sdk_link) == str(sdk_target)
            and sdk_link.resolve(strict=True) == sdk_target, 'SDK symlink target changed during checks')
    receipt['status'] = 'passed'
    receipt['returncode'] = 0
    (work / 'reuse-result.json').write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + '\n')
    (work / 'regression-input-sha256.json').write_text(json.dumps(fixture_snapshot, indent=2) + '\n')
    print('PASS original pinned javac/JVM drivers; exact current stamped SDK reused; all inputs and SDK classes unchanged.', flush=True)


if __name__ == '__main__':
    main()
