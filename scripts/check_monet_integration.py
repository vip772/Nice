"""Run existing full SDK/immersive/sharing checks with portable dependency paths.

Only local compiler paths are remapped. Production code, assertions and original run bodies
are unchanged. No Gradle, APK, phone or CI operation; native bodies remain JVM doubles.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import sys

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))


def fingerprints(paths):
    return {str(path.resolve()): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in sorted(set(paths))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--deps", type=Path, required=True, help="SDK/API102, kotlin-libs and maven-cache directory")
    parser.add_argument("--work", type=Path, required=True, help="owned temporary output directory")
    options = parser.parse_args()
    deps = options.deps.resolve()
    work = options.work.resolve()
    work.mkdir(parents=True, exist_ok=True)
    mappings = {
        "/tmp/pl-kotlin-libs": str(deps / "kotlin-libs"),
        "/root/.gradle/caches": str(deps / "maven-cache"),
        "/usr/lib/android-sdk/platforms/android-36/android.jar": str(deps / "android-36.jar"),
        "/tmp/nice-stage2/api102.jar": str(deps / "api102.jar"),
        "/tmp/join-json-20240303.jar": str(deps / "json.jar"),
        "/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar": str(deps / "kotlin-libs/kotlin-stdlib-2.4.0.jar"),
    }
    for relative in ("android-36.jar", "api102.jar", "json.jar", "kotlin-libs/kotlin-compiler-embeddable-2.4.0.jar"):
        if not (deps / relative).is_file():
            raise FileNotFoundError(deps / relative)

    class PathsOnly(ast.NodeTransformer):
        def visit_Constant(self, node):
            if isinstance(node.value, str) and node.value in mappings:
                return ast.copy_location(ast.Constant(mappings[node.value]), node)
            return node

    installer = ROOT / "scripts/check_payment_installation_budget.py"
    nodes = []
    for node in ast.parse(installer.read_text()).body:
        if isinstance(node, ast.With):
            break
        nodes.append(node)
    prefix = ast.fix_missing_locations(PathsOnly().visit(ast.Module(nodes, type_ignores=[])))
    namespace = {"__file__": str(installer)}
    exec(compile(prefix, str(installer), "exec"), namespace)

    # Reuse the original assembly and run function. Its compiler calls are not replaced;
    # all core/runtime Java/Kotlin and script-engine inputs compile against the real SDK.
    consumer = ROOT / "scripts/check_immersive_first_chat.py"
    selected = []
    for node in ast.parse(consumer.read_text()).body:
        if isinstance(node, (ast.Import, ast.ImportFrom, ast.FunctionDef)):
            selected.append(node)
        elif (isinstance(node, ast.Expr) and isinstance(node.value, ast.Call)
              and isinstance(node.value.func, ast.Attribute) and isinstance(node.value.func.value, ast.Name)
              and node.value.func.value.id == "fixtures"):
            selected.append(node)
        elif (isinstance(node, ast.Assign) and isinstance(node.value, ast.Call)
              and any(isinstance(target, ast.Name) and target.id == "fixtures" for target in node.targets)):
            selected.append(node)
    exec(compile(ast.Module(selected, type_ignores=[]), str(consumer), "exec"), namespace)

    inputs = list(namespace["java"]) + list(namespace["kotlin"]) + list(namespace["deps"])
    inputs += list((deps / "kotlin-libs").glob("*.jar")) + [deps / "json.jar"]
    inputs += list((ROOT / "scripts").rglob("*.py")) + list((ROOT / "scripts/fixtures").rglob("*.java"))
    inputs += list((ROOT / "runtime/src/test/java").rglob("*.java"))
    inputs += list((ROOT / "docs/evidence").rglob("*3180*.json"))
    before = fingerprints(inputs)
    (work / "integration-inputs.json").write_text(json.dumps(before, indent=2) + "\n")
    os.environ["NICE_TEST_JSON_JAR"] = str(deps / "json.jar")
    namespace["run"](work)

    # Preserve the existing exact-target manager/registry/API102 assertions and required files.
    sharing = ROOT / "scripts/check_monet_tab_sharing.py"
    source = ast.fix_missing_locations(PathsOnly().visit(ast.parse(sharing.read_text())))
    previous_args = sys.argv
    try:
        sys.argv = [str(sharing), "--work", str(work)]
        exec(compile(source, str(sharing), "exec"), {"__file__": str(sharing), "__name__": "__main__"})
    finally:
        sys.argv = previous_args
    after = fingerprints(inputs)
    changed = [path for path in before if before[path] != after[path]]
    if changed:
        raise AssertionError("Integration inputs changed during checks: " + repr(changed))
    result = {"inputCount": len(before), "changedInputs": changed,
              "productionJava": len(namespace["java"]), "productionKotlin": len(namespace["kotlin"]),
              "dependencyPathMappings": mappings,
              "boundaries": ["No Gradle/APK", "No raw host DEX revalidation", "JVM platform/native doubles", "No ART/pixels/device performance acceptance"]}
    (work / "integration-result.json").write_text(json.dumps(result, indent=2) + "\n")
    print("PASS full SDK/API102 types, existing immersive consumers and exact-target sharing; inputs unchanged", flush=True)


if __name__ == "__main__":
    main()
