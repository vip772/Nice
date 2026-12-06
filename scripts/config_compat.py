"""Offline conversion for the verified pre-protocol release; never edits live app storage.
Prepare keeps the entire original in a private recovery directory. Restore merges only
historical fields, preserving new fields and the old version's deliberate edits.
"""
from pathlib import Path
import argparse
import io
import json
import os
import re
import shutil
import subprocess
import tarfile
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
TARGET = 'f1cc2623b3c3e22e573d0099d09bf25bac7b0081'
MAX_CONFIG = 1024 * 1024
MAX_FILES = 210
MAX_FILE = 100 * 1024 * 1024
MAX_TOTAL = 1360 * 1024 * 1024


def run(command):
    result = subprocess.run(list(map(str, command)), capture_output=True)
    if result.returncode:
        raise ValueError('Production codec/compiler rejected the operation; source files were retained')


def compile_tools(work):
    archive = subprocess.check_output(['git', '-C', str(ROOT), 'archive', TARGET, 'core/src/main/java'])
    previous = work / 'previous'
    with tarfile.open(fileobj=io.BytesIO(archive)) as source:
        for entry in source.getmembers():
            if entry.isfile() and entry.name.endswith('.java'):
                path = previous / entry.name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(source.extractfile(entry).read())
    outputs = {}
    helpers = ROOT / 'scripts/config_compat'
    for name, sources, extra in [
        ('target', previous.rglob('*.java'), []),
        ('current', (ROOT / 'core/src/main/java').rglob('*.java'), [helpers / 'CurrentTransferTool.java']),
    ]:
        output = work / (name + '-classes')
        output.mkdir()
        run(['javac', '--release', '17', '-d', output, *sorted(sources), helpers / 'TargetCodecTool.java', *extra])
        outputs[name] = output
    return outputs


def java(classes, action, backup, *paths, current=False):
    name = 'com.nice.mm.core.config.CurrentTransferTool' if current else 'TargetCodecTool'
    run(['java', '-cp', classes, name, action, str(backup).lower(), *paths])


def copy_bounded(source, destination, limit):
    total = 0
    while chunk := source.read(8192):
        total += len(chunk)
        if total > limit:
            raise ValueError('Document capacity exceeded')
        destination.write(chunk)
    return total


def document(path, config, replacement=None, output=None):
    """Extract/replace only configuration.bin; keep known archive media byte-for-byte."""
    with path.open('rb') as stream:
        zipped = stream.read(2) == b'PK'
    if not zipped:
        with path.open('rb') as source, config.open('wb') as destination:
            copy_bounded(source, destination, MAX_CONFIG)
        if replacement is not None:
            shutil.copyfile(replacement, output)
        return 'binary'
    with zipfile.ZipFile(path) as source:
        entries = source.infolist()
        names = [entry.filename for entry in entries]
        if len(entries) > MAX_FILES + 1 or len(set(names)) != len(names) or names.count('configuration.bin') != 1:
            raise ValueError('Invalid archive entries')
        total = 0
        for entry in entries:
            if entry.is_dir() or (entry.filename != 'configuration.bin' and
                    not re.fullmatch(r'media/[a-f0-9]{64}(\.[a-z0-9]{1,10})?', entry.filename)):
                raise ValueError('Unsupported archive entry')
            limit = MAX_CONFIG if entry.filename == 'configuration.bin' else min(MAX_FILE, MAX_TOTAL - total)
            with source.open(entry) as stream:
                if entry.filename == 'configuration.bin':
                    with config.open('wb') as dest:
                        copy_bounded(stream, dest, limit)
                else:
                    with open(os.devnull, 'wb') as dest:
                        length = copy_bounded(stream, dest, limit)
                    if length == 0:
                        raise ValueError('Empty attachment')
                    total += length
        if replacement is not None:
            with zipfile.ZipFile(output, 'w', compression=zipfile.ZIP_STORED) as target:
                target.write(replacement, 'configuration.bin')
                for entry in entries:
                    if entry.filename == 'configuration.bin':
                        continue
                    with source.open(entry) as stream, target.open(entry.filename, 'w', force_zip64=True) as dest:
                        copy_bounded(stream, dest, MAX_FILE)
    return 'archive'


def publish(source, output):
    # Exclusive creation: no input, previous output or recovery is ever overwritten.
    with output.open('xb') as dest:
        try:
            with source.open('rb') as stream:
                shutil.copyfileobj(stream, dest)
            dest.flush()
            os.fsync(dest.fileno())
        except BaseException:
            output.unlink()
            raise


def transfer(action, input_path, output, recovery, backup, work, classes):
    if output.exists() or output.is_symlink():
        raise ValueError('Output already exists')
    if recovery.resolve().is_relative_to(ROOT):
        raise ValueError('Recovery directory must be outside the repository')
    metadata = work / 'target.tsv'
    java(classes['target'], 'schema', backup, metadata)
    incoming = work / 'incoming.bin'
    kind = document(input_path, incoming)
    properties = work / 'exchange.properties'
    encoded = work / 'converted.bin'
    if kind == 'archive' and not backup:
        raise ValueError('Archives require --backup')
    if action == 'prepare':
        if recovery.exists() or recovery.is_symlink():
            raise ValueError('Recovery directory already exists')
        java(classes['current'], 'prepare', backup, metadata, incoming, properties, current=True)
        java(classes['target'], 'write', backup, properties, encoded)
        java(classes['target'], 'read', backup, encoded, work / 'verified.properties')
    else:
        manifest = json.loads((recovery / 'manifest.json').read_text())
        if manifest != {'format': 1, 'target': TARGET, 'backup': backup, 'kind': kind}:
            raise ValueError('Recovery target or document mode mismatch')
        original = work / 'original.bin'
        if document(recovery / 'original', original) != kind:
            raise ValueError('Invalid recovery document')
        java(classes['target'], 'read', backup, incoming, properties)
        java(classes['current'], 'restore', backup, metadata, original, properties, encoded, current=True)
        java(classes['current'], 'read', backup, encoded, work / 'verified.properties')
    prepared = work / 'document'
    document(input_path, work / 'checked.bin', encoded, prepared)
    if action == 'prepare':
        recovery.mkdir(mode=0o700)
        publish(input_path, recovery / 'original')
        with (recovery / 'manifest.json').open('x') as stream:
            json.dump({'format': 1, 'target': TARGET, 'backup': backup, 'kind': kind}, stream)
            stream.write('\n')
    publish(prepared, output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['prepare', 'restore'])
    parser.add_argument('--input', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--recovery', required=True, type=Path)
    parser.add_argument('--backup', action='store_true', help='Backup binary or ZIP, excludes credentials and ephemeral settings')
    args = parser.parse_args()
    old_mask = os.umask(0o077)
    try:
        with tempfile.TemporaryDirectory(prefix='nice-config-transfer-') as temporary:
            work = Path(temporary)
            transfer(args.action, args.input, args.output, args.recovery, args.backup, work, compile_tools(work))
        print('PASS offline ' + args.action + '; original retained; verified target ' + TARGET[:8])
    except (OSError, ValueError, zipfile.BadZipFile, subprocess.CalledProcessError):
        parser.exit(1, 'Conversion rejected; original data retained. Check format, target, mode and destination.\n')
    finally:
        os.umask(old_mask)


if __name__ == '__main__':
    main()
