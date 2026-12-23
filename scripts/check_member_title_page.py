"""Check the member-title route using production Kotlin source and AndroidX measurement.

--source-only checks route wiring, scroll ownership and callback contracts with Python.
The full mode additionally runs Foundation ScrollNode with bounded viewport and synthetic
content sizes. No Android window, composition, UI rendering or touch driver is involved.
"""
from argparse import ArgumentParser
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
UI = Path("app/src/main/java/com/nice/mm/ui")
CORE = Path("core/src/main/java")
FIXTURE = ROOT / "scripts/fixtures/membertitle/page"
KOTLIN = Path("/tmp/pl-kotlin-libs")
AARS = Path("/tmp/nice-compose-deps")
ENTRIES = ("category", "search", "enabled", "direct")


def require(condition, context):
    if not condition:
        raise AssertionError(context)


def witness(source, pattern, context):
    match = re.search(pattern, source, flags=re.DOTALL)
    require(match is not None, context)
    return match


def read_sources(revision):
    def source(path):
        if revision is not None:
            return subprocess.check_output(["git", "show", f"{revision}:{path}"], cwd=ROOT, text=True)
        return (ROOT / path).read_text(encoding="utf-8")

    sources = {name: source(UI / (name + ".kt")) for name in (
        "MemberTitlePage", "FeaturesPage", "FeatureScreens", "Components", "GradientEditor", "NiceApp", "EnabledFeaturesPage")}
    # --production-revision can refer to a release predating the shared dialog.
    if revision is None or "NiceAlertDialog(" in sources["GradientEditor"]:
        sources["NiceDialog"] = source(UI / "NiceDialog.kt")
    for name in ("MainActivity", "SettingsModel"):
        sources[name] = source(UI.parent / (name + ".kt"))
    return sources


def scroll_chain(source, start, expected_prefix, padding=True):
    # Require the complete chain up to the Column's arrangement argument. If a bounding
    # modifier or a new layout is added this test must explicitly model its constraints.
    modifier = witness(source, start + r"\s*Column\(\s*((?:Modifier|modifier)\b.*?)\s*,\s*verticalArrangement\s*=",
                       "the target Column must expose its actual leading modifier chain").group(1)
    chain = re.sub(r"\s+", "", modifier)
    layout = re.escape(expected_prefix) + r"(?P<scroll>\.verticalScroll\(rememberScrollState\(\)\))?"
    if padding:
        layout += r"\.padding\((?:vertical=)?\d+\.dp\)"
    return bool(witness(chain, r"^" + layout + r"$", f"unmodeled modifier chain {chain}").group("scroll"))


def route_contract(sources):
    features, screens, app, enabled, activity, model = (sources[name] for name in (
        "FeaturesPage", "FeatureScreens", "NiceApp", "EnabledFeaturesPage", "MainActivity", "SettingsModel"))
    witness(features, r'GROUP\("群聊功能", "category-group", com\.nice\.mm\.core\.feature\.FeatureCategory\.GROUP\)', "group category route")
    witness(features, r"val category = visibleCategories\[index\]\s+OutlinedButton\(\s*onClick = \{ navigate\(category.route\) \}",
            "category grid must dispatch its own route")
    witness(screens, r"category == Categories.GROUP\) \{\s*FeatureNavigationCard\(onClick = \{ navigate\(MemberTitleSettings.ROUTE\) \}",
            "group card must select the member-title route")
    witness(features, r"FeatureCatalog.search\(normalizedQuery\).forEach \{ feature ->\s*OutlinedButton\(onClick = \{ navigate\(feature.route\(\)\) \}",
            "search uses the registered feature route")
    witness(features, r"onClick = \{ navigate\(ENABLED_FEATURES_ROUTE\) \}", "features can open the enabled catalog")
    witness(model, r"enabledFeatures = FeatureCatalog.enabled\(ConfigStore.SCHEMA, configuration\)", "enabled catalog comes from settings")
    witness(enabled, r"rowFeatures.forEach \{ feature ->\s*OutlinedButton\(\s*onClick = \{ navigate\(feature.route\(\)\) \}",
            "enabled catalog dispatches the registered feature route")
    witness(app, r"EnabledFeaturesPage\(model.enabledFeatures, Modifier.padding\(padding\)\) \{\s*showEnabledFeatures = false\s*featureRoute = it\s*\}",
            "enabled click leaves the list and navigates to a feature")
    witness(app, r"FeaturesPage\(model, model.enabledFeatureCount, featureRoute, \{\s*if \(it == ENABLED_FEATURES_ROUTE\) showEnabledFeatures = true\s*else featureRoute = it",
            "category, search and enabled entry converge on FeaturesPage")
    witness(activity, r'requestedRoute = intent\?\.getStringExtra\("com.nice.mm.ROUTE"\).*?NiceApp\(model, requestedRoute\)',
            "direct Activity route must reach NiceApp")
    witness(app, r"var featureRoute by rememberSaveable \{ mutableStateOf<String\?>\(initialRoute\) \}", "direct route initializes feature state")
    witness(app, r"LaunchedEffect\(initialRoute\)\s*\{\s*if\s*\(initialRoute\s*!=\s*null\)\s*\{\s*selected\s*=\s*Destination.FEATURES\s*;\s*featureRoute\s*=\s*initialRoute",
            "direct route selects Features")
    witness(app, r"featureRoute == MemberTitleSettings.ROUTE \|\|[^\n]*\n.*?-> Categories.GROUP.route", "back from title returns to group")
    witness(features, r"Page\(modifier\) \{\s*OutlinedTextField\(value = query.*?if \(route != null\) \{\s*FeatureScreens.Content\(route, model, navigate\)\s*return@Page",
            "feature content belongs to the outer Page")
    witness(screens, r"if \(route == MemberTitleSettings.ROUTE\) \{\s*MemberTitlePage\(model\)\s*return\s*\}",
            "title content is inserted directly without an intervening constraint")


def page_contract(sources):
    page, dialog, components = (sources[name] for name in ("MemberTitlePage", "GradientEditor", "Components"))
    outer = scroll_chain(components, r"internal fun Page\([^\n]*\) \{", "modifier.fillMaxSize()")
    inner = scroll_chain(page, r"var customTextColor by remember\(savedCustomTextColor\) \{ mutableStateOf\(savedCustomTextColor\) \}",
                         "Modifier.fillMaxWidth()")
    if "NiceDialog" in sources:
        shell = sources["NiceDialog"]
        witness(dialog, r"NiceAlertDialog\(purpose = DialogPurpose.Color, onDismissRequest = \{ open = false \}, "
                r"title = \{ Text\(title\) \},\s*text = \{\s*Column\(verticalArrangement =",
                "gradient editor must use a finite, non-scrolling content column")
        require(".verticalScroll(" not in dialog, "the editor must not add a second unbounded viewport")
        witness(shell, r"fun NiceDialogFrame\(.*?\{\s*Dialog\(onDismissRequest = onDismissRequest,.*?"
                r"BoxWithConstraints \{\s*NiceDialogSurface\(Modifier.sizeIn\(.*?maxHeight = maxHeight \* \.95f\)",
                "the shared frame must own a separate, bounded Android window")
        # Only one scroll owner: the whole short window, otherwise the weighted body.
        witness(shell, r"fun NiceDialogFrame\(.*?val compact = maxHeight .*?LocalDensity.current.fontScale\s*"
                r"val scroll = rememberScrollState\(\)\s*Column\(if \(compact\) Modifier.verticalScroll\(scroll\) else Modifier\)"
                r".*?val body = if \(compact\) Modifier else Modifier.weight\(1f, fill = false\).verticalScroll\(scroll\)"
                r"\s*content\(body\).*?fun NiceAlertDialog\(.*?NiceDialogFrame\(onDismissRequest\) \{ body ->"
                r".*?Box\(body.fillMaxWidth\(\).*?NiceDialogSection \{.*?ProvideTextStyle\(MaterialTheme.typography.bodyMedium, text\)",
                "compact and regular dialogs must each give the color editor a scroll owner")
        viewport = shell.count(".verticalScroll(") == 2
    else:
        viewport = scroll_chain(dialog, r"AlertDialog\(onDismissRequest = \{ open = false \}, title = \{ Text\(title\) \},\s*text = \{", "Modifier", padding=False)
    require(outer and viewport, "the outer page and separate color dialog each need vertical scroll")
    require(page.count(".verticalScroll(") == int(inner), "unexpected additional vertical scroll in the member-title page")
    return inner


def callbacks(sources):
    page, dialog = sources["MemberTitlePage"], sources["GradientEditor"]
    result = {}
    drafts = witness(page, r"internal fun MemberTitlePage\(model: SettingsModel\) \{(.*?)\n\s*Column\(", "page draft initializers").group(1)
    result["DRAFTS"] = re.sub(r"remember\((saved\w+)\) \{ mutableStateOf\(\1\) \}", r"\1", drafts).replace(" by saved", " = saved")
    require(result["DRAFTS"].count(" by ") == 0 and result["DRAFTS"].count("var ") == 11,
            "eleven draft fields must initialize from the actual saved-value remember keys")
    for setting in ("ENABLED", "SHOW_MEMBER"):
        if setting == "ENABLED":
            pattern = r'FeatureSwitchCard\([\s\S]*?model\.value\(S\.ENABLED\)[\s\S]*?\)\s*\{\s*(model\.update\(S\.ENABLED, it\))'
        else:
            pattern = r'PaymentSwitchRow\("[^"\n]+", model.value\(S\.SHOW_MEMBER\), !model.busy\) \{\s*(model.update\(S\.SHOW_MEMBER, it\))\s*\}'
        result[setting] = witness(page, pattern, f"{setting} uses its actual enabled gate and direct setting callback").group(1)
    for role in ("owner", "admin", "member"):
        result[role.upper() + "_EDIT"] = witness(page, r'TitleDraftField\("[^"\n]+", ' + role
                            + r'Title, !model.busy\) \{ (' + role + r'Title = MemberTitleModel.cleanTitle\(it\)) \}',
                            f"{role} title edit must only update its draft").group(1)
    editors = re.findall(r"GradientEditor\(value = (\w+), defaultValue = S\.(\w+)\.defaultValue\(\), title = \"([^\"\n]+)\", "
                         r"colorStops = 2, enabled = !model.busy, collapseDuplicate = true\) \{ (\w+) = it \}", page)
    require(len(editors) == 8 and len({editor[1] for editor in editors}) == 8 and all(e[0] == e[3] for e in editors),
            "eight independent page gradient editors must only update their own drafts")
    result["EDITOR_COUNT"] = str(len(editors))
    result["COLOR_EDIT"] = next(f"{edit} = it" for _, key, _, edit in editors if key == "CUSTOM_TEXT_COLOR")
    save = witness(page, r"OutlinedButton\(\s*onClick = \{\s*(model.updateAll\(.*?\))\s*\},\s*enabled = (.*?)\s*,\s*modifier = Modifier.fillMaxWidth\(\),\s*\) \{ Text\(\"保存设置\"\) \}",
                   "save button uses the production batch callback and dirty predicate")
    result["SAVE"], result["DIRTY"] = save.groups()
    require(result["SAVE"].count(" to MemberTitleModel.clean") == 11, "save carries all three titles and eight color drafts")
    result["DIRTY_FUNCTION"] = witness(page, r"(private fun titleDraftChanged\(.*?\): Boolean = [^\n]+)", "title draft comparison").group(1)
    if "NiceDialog" in sources:
        result["DIALOG_CONFIRM"] = witness(dialog, r'\}, confirmButton = \{\s*NiceDialogButton\(onClick = \{\s*(.*?)\s*'
                                          r'\}, enabled = enabled && validHex\) \{ Text\("保存"\) \}',
                                          "valid confirmation invokes the color callback and closes").group(1)
        result["DIALOG_CANCEL"] = witness(dialog, r'\}, dismissButton = \{ NiceDialogButton\(secondary = true, '
                                         r'onClick = \{ (open = false) \}\) \{ Text\("取消"\) \} \}',
                                         "secondary action closes without saving").group(1)
    else:
        result["DIALOG_CONFIRM"] = witness(dialog, r"\}, confirmButton = \{\s*TextButton\(onClick = \{\s*(.*?)\s*\}, enabled = enabled(?: && validHex)?\) \{ Text\(\"保存\"\) \}",
                                          "confirm invokes the actual color callback and closes").group(1)
        result["DIALOG_CANCEL"] = witness(dialog, r'\}, dismissButton = \{ TextButton\(onClick = \{ (open = false) \}\) \{ Text\("取消"\) \} \}',
                                         "cancel closes without calling onSave").group(1)
    return result


def jvm_check(revision, inner, fragments, sdk=None):
    with tempfile.TemporaryDirectory(prefix="nice-member-title-page-") as directory:
        work = Path(directory)
        core_classes = work / "classes"
        core_classes.mkdir()
        core = ROOT / CORE
        if revision:
            archive = subprocess.check_output(["git", "archive", "--format=zip", revision, str(CORE)], cwd=ROOT)
            import io
            with ZipFile(io.BytesIO(archive)) as snapshot:
                snapshot.extractall(work)
            core = work / CORE
        javac = work / "javac.args"
        javac.write_text("\n".join(f'"{path}"' for path in sorted(core.rglob("*.java"))), encoding="utf-8")
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-d", str(core_classes), "@" + str(javac)], check=True)
        if sdk is not None and (sdk / "validation.json").is_file():
            from sdk_validation import load_sdk
            _, dependencies = load_sdk(sdk)
            classpath = ":".join(map(str, [core_classes, *dependencies]))
        elif sdk is not None:
            from check_home_bar_ui import resolve
            dependencies, _ = resolve()
            classpath = ":".join(map(str, [core_classes, *sdk.glob("*.jar"),
                                           *(path for path in dependencies if path.suffix == ".jar"),
                                           Path("/usr/lib/android-sdk/platforms/android-36/android.jar")]))
        else:
            jars = []
            for group, name in (("foundation", "foundation"), ("ui", "ui"), ("ui", "ui-unit"), ("ui", "ui-geometry"),
                                ("ui", "ui-graphics"), ("ui", "ui-util"), ("runtime", "runtime"), ("runtime", "runtime-saveable")):
                archive = AARS / f"androidx.compose.{group}-{name}-android-1.8.0.aar"
                jar = work / f"{name}.jar"
                with ZipFile(archive) as aar:
                    jar.write_bytes(aar.read("classes.jar"))
                jars.append(jar)
            collection, = Path("/root/.gradle/caches/modules-2/files-2.1/androidx.collection/collection-jvm").glob("1.5.0/*/collection-jvm-1.5.0.jar")
            classpath = ":".join(map(str, [core_classes, *jars, collection, KOTLIN / "kotlin-stdlib-2.4.0.jar",
                                           KOTLIN / "kotlinx-coroutines-core-jvm-1.8.0.jar",
                                           Path("/usr/lib/android-sdk/platforms/android-36/android.jar")]))
        template = (FIXTURE / "MemberTitlePageChecks.kt").read_text(encoding="utf-8")
        prefix = "SOURCE_"
        code = re.sub(r"/\* " + prefix + r"(\w+) \*/", lambda match: fragments[match.group(1)], template)
        fixture = work / "MemberTitlePageChecks.kt"
        fixture.write_text(code, encoding="utf-8")
        compiler = ":".join(map(str, KOTLIN.glob("*.jar")))
        subprocess.run(["java", "-Xmx384m", "-cp", compiler, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
                        "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", classpath,
                        "-d", str(core_classes), str(fixture)], check=True)
        return subprocess.run(["java", "-cp", classpath, "com.nice.mm.fixture.MemberTitlePageChecksKt",
                               str(inner).lower(), *ENTRIES]).returncode


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--production-revision", help="read production sources from this Git commit")
    parser.add_argument("--sdk", type=Path, help="Use jars from a completed current production SDK check")
    parser.add_argument("--source-only", action="store_true", help="check source without JVM or AndroidX dependencies")
    arguments = parser.parse_args()
    revision = arguments.production_revision
    if revision is not None:
        revision = subprocess.check_output(["git", "rev-parse", "--verify", "--end-of-options", revision + "^{commit}"],
                                           cwd=ROOT, text=True).strip()
    print("Production sources: " + (revision or "working tree"), flush=True)
    sources = read_sources(revision)
    route_contract(sources)
    inner = page_contract(sources)
    fragments = callbacks(sources)
    if arguments.source_only:
        require(not inner, "member-title route adds an unbounded vertical scroll inside the already scrolling Page")
        print("PASS category/search/enabled/direct route, single page scroll, independent dialog and draft/switch source contracts")
        return 0
    return jvm_check(revision, inner, fragments, arguments.sdk)


if __name__ == "__main__":
    raise SystemExit(main())
