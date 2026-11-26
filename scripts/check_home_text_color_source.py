"""Read-only source equivalence audit; declarations/render selection are not reinvented.
Requires the user's retained pl checkout. Not an ART/pixel or cross-version acceptance test.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import subprocess
ROOT = Path(__file__).resolve().parents[1]

def methods(text):
    result = {}
    for match in re.finditer(r'^    private fun (\w+)\(', text, re.M):
        pos = text.index('{', match.end())
        # Expression-bodied wrappers introduced by the ownership adapter are audited as adaptations.
        next_method = re.search(r'\n    (?:private |override |companion )', text[match.end():pos])
        if next_method:
            continue
        i, depth = pos, 0
        while i < len(text):
            if text.startswith('//', i):
                i = text.find('\n', i)
                if i < 0: break
                continue
            if text.startswith('/*', i): i = text.index('*/', i + 2) + 2; continue
            if text.startswith('"""', i): i = text.index('"""', i + 3) + 3; continue
            if text[i] in '\"\'':
                quote = text[i]; i += 1
                while i < len(text):
                    if text[i] == '\\': i += 2; continue
                    if text[i] == quote: i += 1; break
                    i += 1
                continue
            if text[i] == '{': depth += 1
            elif text[i] == '}':
                depth -= 1
                if depth == 0:
                    result.setdefault(match.group(1), []).append(text[match.start():i + 1])
                    break
            i += 1
    return {name: '\n'.join(items) for name, items in result.items()}

def normalized(text):
    return re.sub(r'\s+', '', text.replace('MemberTitleStore.ColorSpec', 'HomeColorSpec')
        .replace('R.id.hchat_home_text_color_state', 'TAG_STATE')
        .replace('R.id.hchat_home_text_color_row_state', 'TAG_ROW'))

UNCHANGED = '''hasContactOwner findFixedContactHeaderRoot isFixedContactTitle applyFixedContactEntryColor
resolveRecyclerRowKind isLauncherPage isContactsPage createCandidate resolveTargets resolveConversationTitle
resolveConversationSubtitles resolveContactTitle resolveContactSubtitle resolvePreferenceTitle
resolvePreferenceSubtitles isBadge isContactSectionHeader findAnchoredCandidate candidateAnchor isLikelyTime
relativePosition textWidth targetTextView renderedText textColors textSize textPaint textLayout setTextColors
noMeasuredColorMatches isNeatTextView isNoMeasuredTextView isExcludedPreferencePage'''.split()
# Capacity checks are orthogonal to candidate content/role selection; strip only the exact audited guard.
CANDIDATE_GUARD = '        check(rendered.length <= MAX_TEXT_CHARS) { "Homepage text capacity" }\n'
ADAPTED = {
 'modernConversationRow': 'retain row.tag === holder; finite reflection ownership, per-class/aggregate field caps',
 'applyFixedContactEntry': 'same native anchor/owner tests; managed weak keyed source post',
 'trackAndApplyFixedContactEntry': 'same fixed entry application; managed weak keyed source post',
 'applyFixedContactHeader': 'same title predicate and order; one bounded traversal context',
 'findRootView': 'named-first native field lookup cached with bounded misses',
 'recyclerAnchorMask': 'same anchors and early result; bounded node/depth traversal',
 'applyBoundRow': 'same candidate/role/spec selection; Nice names and owned native tags',
 'scheduleConversationRefresh': 'same once-post timing; bounded coalesced weak resource adapter',
 'restoreRow': 'same owners; isolate failures and retain restore obligation until all succeed',
 'applyColor': 'same colors/shader/width; pre-write ledger, comparison recovery and Monet ownership handoff',
 'restoreOwner': 'comparison-only source recovery; retain failed debt, exact captured Paint/TextView and Monet return',
 'collectCandidates': 'same visibility/widget predicates and order; bounded node/depth/aggregate text ownership',
 'viewAnchor': 'same tag/resource lookup; bounded resource names and miss metadata',
 'noMeasuredTextAccess': 'same native getters/setters; Nice redacted error reporting',
 'invokeNeatTextColor': 'same cached wrapper setter; Nice reflection facade',
 'refreshVisibleConversationTree': 'replaced by one bounded Nice lifecycle replay using existing classifiers',
 'refreshTrackedRows': 'source preference listener replaced by registry generation reinstall + one visible replay',
}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-root', type=Path, default=Path('/root/pl'))
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    source_path = args.source_root/'app/src/main/java/t/mma/hooks/items/hometextcolor/HomeTextColorFeature.kt'
    port_path = ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/homecolor/HomeTextColorRuntime.kt'
    source, port = methods(source_path.read_text()), methods(port_path.read_text())
    exact = []
    for name in UNCHANGED:
        original, current = source[name], port[name]
        if name == 'createCandidate':
            assert current.count(CANDIDATE_GUARD) == 1
            current = current.replace(CANDIDATE_GUARD, '')
        assert normalized(original) == normalized(current), 'Unreviewed business change: ' + name
        exact.append(name)
    results = {'sourceHead': subprocess.check_output(['git','-C',str(args.source_root),'rev-parse','HEAD'],text=True).strip(),
        'sourceSha256': hashlib.sha256(source_path.read_bytes()).hexdigest(),
        'portSha256': hashlib.sha256(port_path.read_bytes()).hexdigest(),
        'unchangedBusinessMethods': exact, 'reviewedOwnershipAdaptations': ADAPTED,
        'boundaries': ['fixed concrete 3180 declarations replace cross-version DEX/cache discovery',
                       'unsupported/missing contract fails closed; no new cross-version compatibility claim',
                       'capacity refusal is explicit and restores existing obligations; not truncated selection',
                       'UI uses Nice immediate persistence, empty/native and two source color specs remain unchanged']}
    if args.output:
        args.output.parent.mkdir(parents=True,exist_ok=True)
        args.output.write_text(json.dumps(results,ensure_ascii=False,indent=2)+'\n')
    print('PASS',len(exact),'source-identical business predicates/getters/setters/width functions; ownership changes separately listed')
if __name__ == '__main__': main()
