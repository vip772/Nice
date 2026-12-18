"""Run real Monet/core lifecycle code against explicit JVM Android/host doubles; no Gradle/APK."""
from pathlib import Path
import argparse
import importlib.util
import io
import re
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = ROOT / "scripts/fixtures/monet"
CORE = Path("core/src/main/java")
RUNTIME = Path("runtime/src/main/java/com/nice/mm/runtime")
PRODUCTION = (CORE, RUNTIME / "host/monet", RUNTIME / "features/monet/MonetFeature.java",
              RUNTIME / "SharedHomeSurfaceTargets.java")
spec = importlib.util.spec_from_file_location("nice_monet_platform", FIXTURE / "platform.py")
platform = importlib.util.module_from_spec(spec)
spec.loader.exec_module(platform)


def production_root(output, revision):
    if revision is None:
        print("Production sources: working tree", flush=True)
        return ROOT
    commit = subprocess.check_output(
        ["git", "rev-parse", "--verify", "--end-of-options", revision + "^{commit}"],
        cwd=ROOT, text=True,
    ).strip()
    archive = subprocess.check_output(
        ["git", "archive", "--format=zip", commit, "--", *map(str, PRODUCTION)], cwd=ROOT,
    )
    snapshot = output / "production"
    with zipfile.ZipFile(io.BytesIO(archive)) as source:
        for member in source.infolist():
            path = Path(member.filename)
            if path.suffix != ".java" or member.is_dir():
                continue
            if path.is_absolute() or ".." in path.parts:
                raise ValueError(f"Invalid production archive entry: {path}")
            target = snapshot / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(source.read(member))
    print(f"Production sources: Git {commit} (archived core/runtime; current JVM fixtures)", flush=True)
    return snapshot


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--production-revision", help="compile actual production code from this Git commit")
    parser.add_argument("--profile", choices=("8078", "8080"), default="8078")
    parser.add_argument("--candidate", action="store_true", help="8080 only: isolated MONET_COLORS before publication")
    suites = parser.add_mutually_exclusive_group()
    suites.add_argument("--scene-boundary", choices=("all", "stale", "draw", "windows", "controls"), help="record JVM display-list inputs after native pre-draw/on-draw, not pixels")
    suites.add_argument("--module-theme", action="store_true", help="run module theme source and intent transport checks")
    suites.add_argument("--gallery", action="store_true", help="verify native3180 gallery composition boundary and independent dialogs")
    suites.add_argument("--edit-menu", action="store_true", help="verify the 3180 bon/boo text-selection menu contrast and restoration")
    suites.add_argument("--window-only", action="store_true", help="run only the window ownership regressions")
    suites.add_argument("--coverage-only", action="store_true", help="run only the native coverage and resource regressions")
    suites.add_argument("--stability", choices=("all", "first-draw", "rebind", "retire", "clipped"), help="run timing and recycling regressions independently")
    suites.add_argument("--missed-surface", choices=("me", "chat"), help="run a single verified host surface regression")
    suites.add_argument("--chat-presentation", choices=("me", "layout", "cards", "layout-batch", "layout-offscreen", "layout-quota"), help="run a single chat presentation regression")
    suites.add_argument("--performance", choices=("all", "cold-window", "neutral", "retire", "queue", "clips", "image", "setter", "attach", "bars", "partial", "hidden-scroll",
        "mixed-clips", "held-list", "emoji-children", "plus-children", "split-clips", "repeat-reveal"), help="run bounded-work and cold-window regressions; not device frame measurements")
    suites.add_argument("--first-visible", choices=("all", "late", "hidden", "quota", "boundaries", "panels", "plus-panel", "emoji-panel", "panel-boundaries"), help="sample draw colors after the entire native pre-draw dispatch")
    suites.add_argument("--translated-entry", choices=("all", "animation", "reuse", "quota"), help="record attached chat rows before native off-window translation reveal")
    suites.add_argument("--profile-bands", action="store_true", help="verify exact ContactInfoUI two-band backgrounds and paired foregrounds")
    suites.add_argument("--footer-palette", nargs="?", const="all", choices=("all", "pair", "alpha", "unknown", "quota", "first-frame"), help="verify exact native voice/input fill pairing, first recording, Paint alpha, scope and cleanup")
    suites.add_argument("--transition-lifecycle", nargs="?", const="all", choices=("all", "unrelated-stopped", "own-window-config", "attached-exit", "resume-recording"), help="verify stopped/visible/configuration/exit/resumed recording boundaries without fabricated lifecycle callbacks")
    suites.add_argument("--resource-reuse", nargs="?", const="all", choices=("all", "backgrounds", "cards", "bounds", "presentation", "conflicts"), help="verify previously proven native resource identity reuse after template replacement")
    suites.add_argument("--deferred-detach", nargs="?", const="all", choices=("all", "remove", "destroy", "finishing", "close", "reattach", "capacity", "bars", "ordinary-stop", "weak-owner", "removed-child", "view-limit"), help="verify native detach, old-window restoration and bounded journal admission")
    suites.add_argument("--cached-mount", nargs="?", const="all", choices=("all", "launcher", "standalone", "quota", "boundaries", "traversal", "work"), help="verify cached post-layout chat mounts prepare before off-window display-list recording")
    suites.add_argument("--background-ownership", nargs="?", const="all", choices=("all", "native-first", "native-later", "tint-cleared", "selector-clear", "boundaries", "cached-detach", "null-generated"), help="verify actual Paint filters, selector leaves, native tint reset and compare-only restoration")
    suites.add_argument("--bubble-source", nargs="?", const="all", choices=("all", "xml", "transition", "bounds", "templates", "theme-key", "theme-publish"), help="verify device-evidenced XML background sources and cached patch reuse using JVM doubles")
    suites.add_argument("--editor-palette", action="store_true", help="verify 3180 native photo-editor swatches and surrounding theme isolation")
    options = parser.parse_args()
    if options.candidate and options.profile != "8080":
        parser.error("--candidate applies to the 8080 suite only")
    with tempfile.TemporaryDirectory(prefix="nice-monet-jvm-") as temporary:
        output = Path(temporary)
        generated = output / "stubs"
        fixtures = dict(platform.SOURCES)
        production = production_root(output, options.production_revision)
        sources = sorted((production / CORE).rglob("*.java"))
        module_theme_source = production / PRODUCTION[1] / "MonetUiTheme.java"
        module_theme = module_theme_source.is_file()
        if options.module_theme and not module_theme:
            parser.error("selected revision has no module theme implementation")
        if options.module_theme:
            sources += [module_theme_source, production / PRODUCTION[1] / "MonetColorPolicy.java"]
            checks = [FIXTURE / "MonetUiThemeChecks.java"]
        else:
            sources += sorted((production / PRODUCTION[1]).glob("*.java"))
            sources += [production / PRODUCTION[2]]
            shared = production / PRODUCTION[3]
            if shared.is_file():
                sources.append(shared)
            checks = sorted(path for path in FIXTURE.glob("*.java")
                            if path.name != "MonetProfileChecks.java"
                            and (path.name != "MonetUiThemeChecks.java" or module_theme))
        published = not options.candidate and not options.production_revision
        if published:
            sources += [ROOT / RUNTIME / 'host/versions/HostCapabilityManifest.java']
            if not options.module_theme:
                sources += [FIXTURE / 'MonetProfileChecks.java']
        if options.profile == "8080":
            from monet_8080_fixtures import modern
            fixtures.update({'checks/' + path.name: path.read_text() for path in checks})
            fixtures = modern(fixtures, options.candidate)
            if options.production_revision and not options.candidate:
                parser.error("use --candidate for an archived revision without a published capability")
            print("8080:", "isolated MONET_COLORS candidate" if options.candidate else "production manifest", flush=True)
        elif published:
            env = ('com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment('
                   'com.nice.mm.core.host.HostProfile.V8078_3180)')
            for path in checks:
                fixtures['checks/' + path.name] = re.sub(r'(registry\.apply\((?:c\.)?configuration,\s*)3180\)',
                                                          r'\1' + env + ')', path.read_text())
            print('8078: production manifest', flush=True)
        else:
            sources += checks
        for name, source in fixtures.items():
            path = generated / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
        sources += sorted(generated.rglob("*.java"))
        sources += [ROOT / "core/src/test/java/com/nice/mm/core/MonetSettingChecks.java"]
        arguments = output / "javac.args"
        arguments.write_text("\n".join('"' + str(path) + '"' for path in sources), encoding="utf-8")
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(output),
                        "@" + str(arguments)], check=True)
        java = ["java", "-ea", "-cp", str(output)]
        if options.editor_palette:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetEditorPaletteChecks"]).returncode
        if options.gallery:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetGalleryChecks"]).returncode
        if options.edit_menu:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetEditMenuChecks"]).returncode
        if not options.window_only:
            subprocess.run(java + ["com.nice.mm.core.MonetSettingChecks", "--registered"], check=True)
        if module_theme and (options.module_theme or not any((options.window_only, options.coverage_only,
                options.stability, options.missed_surface, options.chat_presentation,
                options.performance, options.first_visible, options.scene_boundary, options.translated_entry, options.profile_bands, options.bubble_source, options.resource_reuse, options.transition_lifecycle, options.footer_palette, options.cached_mount, options.background_ownership, options.deferred_detach))):
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetUiThemeChecks"], check=True)
        if options.module_theme:
            return 0
        if not any((options.window_only, options.coverage_only, options.stability,
                    options.missed_surface, options.chat_presentation, options.performance,
                    options.first_visible, options.scene_boundary, options.translated_entry,
                    options.profile_bands, options.bubble_source, options.resource_reuse,
                    options.transition_lifecycle, options.footer_palette, options.cached_mount,
                    options.background_ownership, options.deferred_detach)):
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetTextColorHandoffChecks"], check=True)
        if options.deferred_detach:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetDeferredDetachChecks", options.deferred_detach]).returncode
        if options.cached_mount:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetCachedMountChecks", options.cached_mount]).returncode
        if options.background_ownership:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetBackgroundOwnershipChecks"] + ([] if options.background_ownership == "all" else [options.background_ownership])).returncode
        if options.footer_palette:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetFooterPaletteChecks"] + ([] if options.footer_palette == "all" else [options.footer_palette])).returncode
        if options.transition_lifecycle:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetTransitionLifecycleChecks"] + ([] if options.transition_lifecycle == "all" else [options.transition_lifecycle])).returncode
        if options.resource_reuse:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetResourceReuseChecks"] + ([] if options.resource_reuse == "all" else [options.resource_reuse])).returncode
        if options.bubble_source:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetBubbleSourceChecks"] + ([] if options.bubble_source == "all" else [options.bubble_source])).returncode
        if options.profile_bands:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetProfileBandChecks"]).returncode
        if options.translated_entry:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetTranslatedEntryChecks", options.translated_entry]).returncode
        if options.scene_boundary:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetSceneBoundaryChecks", options.scene_boundary]).returncode
        if options.chat_presentation:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetChatPresentationChecks", options.chat_presentation]).returncode
        if options.performance:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetPerformanceChecks", options.performance]).returncode
        if options.first_visible:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetFirstVisibleChecks", options.first_visible]).returncode
        if options.missed_surface:
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetMissedSurfaceChecks", options.missed_surface]).returncode
        if options.coverage_only:
            result = subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetCoverageChecks"])
            if result.returncode:
                return result.returncode
            print("PASS Monet coverage/resource checks against production code; Android/ART/rendering/performance remain unverified")
            return 0
        if options.stability:
            arguments = [] if options.stability == "all" else [options.stability]
            return subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetStabilityChecks", *arguments]).returncode
        window_args = ["--window-only"] if options.window_only else []
        if published and not options.window_only:
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetProfileChecks",
                                   "V8080_3220" if options.profile == "8080" else "V8078_3180"], check=True)
        result = subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetRuntimeChecks", *window_args])
        if result.returncode:
            return result.returncode
        if not options.window_only:
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetEditorPaletteChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetGalleryChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetEditMenuChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetPerformanceChecks", "all"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetFirstVisibleChecks", "all"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetSceneBoundaryChecks", "all"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetTranslatedEntryChecks", "all"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetProfileBandChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetBubbleSourceChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetResourceReuseChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetTransitionLifecycleChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetFooterPaletteChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetCachedMountChecks", "all"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetBackgroundOwnershipChecks"], check=True)
            subprocess.run(java + ["com.nice.mm.runtime.host.monet.MonetDeferredDetachChecks", "all"], check=True)
    print("PASS Monet JVM checks against production code; Android/ART/rendering/performance remain unverified")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
