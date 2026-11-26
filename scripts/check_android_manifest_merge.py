"""Run AGP's actual ManifestMerger2 directly; never runs Gradle or builds an APK.

Supply the matching manifest-merger/common/sdk-common/sdklib jars and their JVM
runtime dependencies via --tool-classpath. The dependency lock is emitted by
check_home_bar_ui.py. --baseline-ref proves the original minSdk failure.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path('/tmp/nice-homebar-sdk-deps')
DRIVER = r'''
import com.android.manifmerger.ManifestMerger2;
import com.android.manifmerger.ManifestSystemProperty;
import com.android.manifmerger.MergingReport;
import com.android.utils.StdLogger;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
public final class ManifestMergeCheck {
    public static void main(String[] args) throws Exception {
        var merger = ManifestMerger2.newMerger(new File(args[0]),
            new StdLogger(StdLogger.Level.WARNING), ManifestMerger2.MergeType.APPLICATION)
            .setNamespace("com.nice.mm")
            .setOverride(ManifestSystemProperty.Document.PACKAGE, "com.nice.mm")
            .setOverride(ManifestSystemProperty.UsesSdk.MIN_SDK_VERSION, args[2])
            .setOverride(ManifestSystemProperty.UsesSdk.TARGET_SDK_VERSION, args[3])
            .withFeatures(ManifestMerger2.Invoker.Feature.REMOVE_TOOLS_DECLARATIONS);
        for (int i = 4; i < args.length; i++) merger.addLibraryManifest(new File(args[i]));
        var report = merger.merge();
        System.out.println(report.getReportString());
        System.out.println("MERGE_RESULT=" + report.getResult());
        if (report.getResult().isError()) System.exit(1);
        Files.writeString(Path.of(args[1]),
            report.getMergedDocument(MergingReport.MergedManifestKind.MERGED));
    }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--deps-lock', type=Path, required=True)
    parser.add_argument('--tool-classpath', required=True)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--baseline-ref')
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    main_manifest = ROOT / 'app/src/main/AndroidManifest.xml'
    gradle = (ROOT / 'app/build.gradle.kts').read_text()
    min_sdk = re.search(r'\bminSdk\s*=\s*(\d+)', gradle).group(1)
    target_sdk = re.search(r'\btargetSdk\s*=\s*(\d+)', gradle).group(1)
    libraries = []
    inputs = {str(main_manifest.relative_to(ROOT)): hashlib.sha256(main_manifest.read_bytes()).hexdigest(),
              'app/build.gradle.kts': hashlib.sha256(gradle.encode()).hexdigest()}
    for item in json.loads(args.deps_lock.read_text()):
        archive = CACHE / item['path']
        assert hashlib.sha256(archive.read_bytes()).hexdigest() == item['sha256'], archive
        if archive.suffix != '.aar':
            continue
        path = args.work / (archive.name + '.xml')
        with zipfile.ZipFile(archive) as source:
            path.write_bytes(source.read('AndroidManifest.xml'))
        libraries.append(path)
    runtime = ROOT / 'runtime/src/main/AndroidManifest.xml'
    ET.register_namespace('android', 'http://schemas.android.com/apk/res/android')
    node = ET.parse(runtime).getroot()
    node.set('package', 'com.nice.mm.runtime')
    path = args.work / 'runtime.xml'
    path.write_bytes(ET.tostring(node))
    libraries.insert(0, path)
    inputs[str(runtime.relative_to(ROOT))] = hashlib.sha256(runtime.read_bytes()).hexdigest()
    source = args.work / 'ManifestMergeCheck.java'
    source.write_text(DRIVER)
    compile_result = subprocess.run(['javac', '--release', '17', '-cp', args.tool_classpath,
                                     '-d', str(args.work), str(source)], check=True)
    command = ['java', '-cp', str(args.work) + ':' + args.tool_classpath, 'ManifestMergeCheck']
    results = {}
    for name, manifest in [('baseline', None), ('current', main_manifest)]:
        if name == 'baseline':
            if not args.baseline_ref:
                continue
            manifest = args.work / 'baseline.xml'
            manifest.write_bytes(subprocess.check_output(
                ['git', 'show', args.baseline_ref + ':app/src/main/AndroidManifest.xml'], cwd=ROOT))
        merged = args.work / (name + '-merged.xml')
        invocation = [*command, str(manifest), str(merged), min_sdk, target_sdk, *map(str, libraries)]
        result = subprocess.run(invocation, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (args.work / (name + '.log')).write_text(result.stdout)
        print(name + ': ' + result.stdout, flush=True)
        results[name] = {'returncode': result.returncode, 'command': invocation}
        if name == 'baseline':
            assert result.returncode == 1 and 'minSdkVersion 27' in result.stdout and 'version 33' in result.stdout, result.stdout
        else:
            assert result.returncode == 0, result.stdout
            merged_node = ET.parse(merged).getroot()
            assert merged_node.find('uses-sdk').get('{http://schemas.android.com/apk/res/android}minSdkVersion') == min_sdk
    assert all(hashlib.sha256((ROOT / p).read_bytes()).hexdigest() == checksum for p, checksum in inputs.items())
    results.update({'inputs': inputs, 'library_manifests': len(libraries), 'gradle': False, 'apk': False,
                    'compile_returncode': compile_result.returncode,
                    'tools': {p: hashlib.sha256(Path(p).read_bytes()).hexdigest() for p in args.tool_classpath.split(':')}})
    (args.work / 'result.json').write_text(json.dumps(results, indent=2) + '\n')
    print('PASS real AGP manifest merger, original minSdk failure and current API27 merge; no APK')


if __name__ == '__main__':
    main()
