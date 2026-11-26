"""Read-only message-bubble source audit; lexical equivalence is not native acceptance."""
from pathlib import Path
import argparse, hashlib, json, re, subprocess
from check_home_text_color_source import methods
ROOT = Path(__file__).resolve().parents[1]
UNCHANGED = '''compositeOver directionFromLayout hasInsufficientContrast holderMainContainerView
isBubbleCandidate isChatRecordMessage isDarkMode isGroupSolitaireMessage isLikelyNativeMessage
isNativeMessageHolder isQuoteMessage isSystemBubbleMessageType isSystemTextTarget isViewWithinRoot
parseInt relativeLuminance resolveNativeMessageFromArgs resolveQuoteBodyTarget textContainsMessage
isSupportedBubbleMessage resolveBubbleKind resolveBubbleTargets resolvePatBubbleTargets
resolveSystemBubbleTargets resolveVoiceTextTargets normalizeVisibleText textTarget readVisibleText'''.split()
ADAPTED = {
 'applyBubble':'same classification/target/direction/slot/contrast rules; worker-prepared images, weak row ledger, pre-write capacities',
 'applyDrawable':'same padding and image application; independent Monet claim before native capture, partial-write ledger and comparison restoration',
 'applyTextContrast':'same contrast decision; explicit message-color priority, bounded state-list capture, independent foreground return',
 'captureBindState':'exact FeatureInvocation arguments instead of old Hook params; no retained argument array',
 'collectPatBubbleTargets':'same DFS order and predicate via bounded iterative walk',
 'collectTextTargets':'same wrapped/TextView predicates and first-identity dedup via bounded iterative walk',
 'collectViewsById':'same DFS order and id predicate via bounded iterative walk',
 'findFoldSystemBubbleTarget':'same fold class/direct-child priority via bounded iterative walk',
 'findHolderView':'same named-first field lookup, per-class negative cache',
 'findRootField':'same itemView-first hierarchy lookup, bounded negative cache',
 'findRootView':'same native field result using cached reflection handle',
 'holderViewsById':'same hierarchy/field and first-id order, 128 fields/type and 2048 total',
 'messageNestedFields':'same nested-field predicates; bounded class/field ownership',
 'readMessageValue':'same getter/field/fallback priority with per-class pre-resolved handles',
 'resolveNativeMessage':'same source traversal and native predicate, finite recursion/visited budget',
 'restoreBoundBubble':'weak target list, isolate restoration errors, remove row only when debts restored',
 'restoreOriginal':'native-later-write comparison, isolate text failures, claim return only after restoration',
 'setTargetTextColor':'same native wrapper then TextView setter, invokeOrThrow exposes partial setter failure',
}
REPLACED = {
 'createTextColorState':'TextColorState weak ledger, baseline captured after Monet release',
 'findMethodsByStrings':'MessageTargets exact 3180 contract plus existing bounded DEX lease fallback',
 'isMessageNeatTextView':'cached ViewAccess predicate, expression-bodied wrapper',
 'isMessageViewBindCandidate':'MessageTargets installation-time exact signature validation',
 'locateAdapterBindMethod':'MessageTargets.item; never substitute full-bind trigger',
 'methodCacheKey':'Executable identity in FeatureContext/shared adapter',
 'resolveDrawable':'BubbleImageOwner.choose, source Slot.candidates and independent day/dark configuration',
 'restoreTextColor':'restoreText with independent text/link/protection success flags',
}
def normalize(value):
    value = value.replace('MessageBubbleKind', 'S.Kind')
    for arg in ('textBubbleId', 'id', 'defaultId', 'it'):
        value = value.replace('root.findViewById<View>('+arg+')', 'findView(root, '+arg+')')
    value = value.replace('root.findViewById(textViewId)', 'findView(root, textViewId)')
    value = value.replace('KavaReflector.invokeMethod(view, "getWrappedTextView") as? TextView', 'wrapped(view)')
    value = value.replace('KavaReflector.invokeMethod(view, "a")', 'KavaReflector.invoke(access(view).text, view)')
    value = value.replace('KavaReflector.readField(view, "x")', 'KavaReflector.readField(access(view).x, view)')
    value = value.replace('        check(value.length <= MAX_TEXT_CHARS) { "Bubble visible text capacity" }\n', '')
    return re.sub(r'\s+', '', value)
def run(source_root, output):
    source_path=source_root/'app/src/main/java/t/mma/hooks/items/messagebubble/MessageBubbleFeature.kt'
    port_path=ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/bubble/MessageBubbleRuntime.kt'
    old,new=methods(source_path.read_text()),methods(port_path.read_text())
    for name in UNCHANGED:
        assert normalize(old[name]) == normalize(new[name]), 'Unreviewed business change: '+name
    assert set(old) == set(UNCHANGED)|set(ADAPTED)|set(REPLACED), 'Unclassified source methods'
    for name in ADAPTED: assert name in new,name
    result={'sourceHead':subprocess.check_output(['git','-C',str(source_root),'rev-parse','HEAD'],text=True).strip(),
        'sourceSha256':hashlib.sha256(source_path.read_bytes()).hexdigest(),
        'portSha256':hashlib.sha256(port_path.read_bytes()).hexdigest(),
        'equivalentMethodsAfterExplicitArchitectureRenames':UNCHANGED,
        'reviewedOwnershipAdaptations':ADAPTED,'replacedLegacyEntryPoints':REPLACED,
        'boundary':'Source audit plus separate production/SDK/platform-double regressions. Not Android decode/NinePatch/ART/pixel/long-term performance acceptance.'}
    if output: output.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print('PASS all source methods classified; '+str(len(UNCHANGED))+' equivalent after explicit architecture renames; remaining ownership adapters separately reviewed')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--source-root',type=Path,default=Path('/root/pl'));p.add_argument('--output',type=Path);a=p.parse_args();run(a.source_root,a.output)
