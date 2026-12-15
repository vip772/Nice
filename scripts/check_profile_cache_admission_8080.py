"""Published auto-cache registry refusal checks using the real feature definition and manifest."""
from pathlib import Path
import ast
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
node = next(
    node for node in ast.parse((ROOT / "scripts/check_group_admission_8080.py").read_text()).body
    if isinstance(node, ast.Assign)
    and any(isinstance(target, ast.Name) and target.id == "CODE" for target in node.targets)
)
code = ast.literal_eval(node.value)
start = code.index("Map<String,String> targets=Map.of(")
end = code.index("for(var target:", start)
code = code[:start] + '''Map<String,String> targets=Map.of(
    "auto_cache","com.nice.mm.runtime.features.media.AutoCacheFeature");
   ''' + code[end:]
code = code.replace(
    "var full=HostCapabilityManifest.environment(profile);",
    """var full=HostCapabilityManifest.environment(profile);
     var required=def.requirements().contracts().stream().filter(CapabilityRequirement::required)
       .map(CapabilityRequirement::capability).collect(java.util.stream.Collectors.toSet());
     check(full.capabilities().containsAll(required),"published manifest has all cache requirements "+profile);
     if(profile==HostProfile.V8080_3220)check(!full.capabilities().contains(HostCapability.LEGACY_CONTRACTS),"8080 cache does not rely on legacy");""",
)
code = code.replace(
    "new FeatureEnvironment(HostProfile.UNKNOWN,full.capabilities())",
    "new FeatureEnvironment(HostProfile.UNKNOWN,Set.of(HostCapability.values()))",
)
code = code.replace(
    'if(missing!=null)check(registry.featureStatuses().get(def.id()).missingRequired().contains(missing),"precise missing capability");',
    '''var status=registry.featureStatuses().get(def.id());
    check(status.installationRequested(),"enabled request is retained");
    if(missing!=null)check(status.missingRequired().equals(Set.of(missing)),"precise missing capability");
    else check(status.missingRequired().equals(def.requirements().contracts().stream()
      .filter(CapabilityRequirement::required).map(CapabilityRequirement::capability)
      .collect(java.util.stream.Collectors.toSet())),"UNKNOWN rejects every required capability despite all grants");''',
)
code = code.replace("PASS group published admission:", "PASS auto-cache published registry admission:")
sdk = Path(os.environ.get("NICE_GROUP_SDK", "/tmp/nice-wechat8080-sdk-final/runtime"))
with tempfile.TemporaryDirectory(prefix="nice-auto-cache-admission-") as temp:
    out = Path(temp)
    source = out / "GroupAdmissionChecks.java"
    source.write_text(code)
    app = out / "android/app/Application.java"
    app.parent.mkdir(parents=True)
    app.write_text(
        "package android.app; public class Application "
        "{public ClassLoader getClassLoader(){return getClass().getClassLoader();}}"
    )
    xml = next(Path("/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0").glob("*/*.jar"))
    runtime = ROOT / "runtime/src/main/java/com/nice/mm/runtime"
    production = list((ROOT / "core/src/main/java").rglob("*.java")) + [
        runtime / "host/versions/HostCapabilityManifest.java", source, app,
    ]
    production += [
        runtime / "host/media" / name
        for name in ("AutoCacheRuntime.java", "CacheStore.java", "CacheMessage.java", "NativeMediaCache.java", "MediaBindings.java")
    ]
    production += [
        runtime / "features/media/AutoCacheFeature.java",
        runtime / "host/payment/PaymentMessagePayload.java",
    ]
    cp = ":".join(map(str, [out, sdk, Path("/usr/lib/android-sdk/platforms/android-36/android.jar"),
                              Path("/tmp/pl-kotlin-libs/kotlin-stdlib-2.4.0.jar"), xml]))
    subprocess.run(["javac", "--release", "17", "-cp", cp, "-d", temp, *map(str, production)], check=True)
    subprocess.run(["java", "-cp", cp, "com.nice.mm.core.GroupAdmissionChecks"], check=True)
