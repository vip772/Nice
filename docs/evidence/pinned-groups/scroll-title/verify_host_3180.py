#!/usr/bin/env python3
"""Read-only original-APK/DexSQL proof for the 3180 scrollable TaskBar title.

No build, phone, UI, or CI operation. Complete smali is kept in memory only;
retained evidence contains hashes, exact identities, and assertions, not bodies.
"""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
APK = Path('/storage/emulated/0/微信/微信8078.apk')
TASK = 'Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;'
LIST = 'Lcom/tencent/mm/ui/conversation/ConversationListView;'
REC = 'Lcom/tencent/mm/ui/conversation/recycler/ConversationRecyclerView;'
MAIN = 'Lcom/tencent/mm/ui/conversation/MainUI;'
METHODS = {
    TASK+'->d(Landroid/content/Context;)V': ['0x7f0e1ca4','0x7f0e1ca5','0x7f0a1620','->o:Landroid/view/View;','->p:Landroid/view/View;','0x1020014','->q:Landroid/widget/TextView;','0x7f0a5d37','0x7f0a52d7','->addView(Landroid/view/View;II)V'],
    TASK+'->setActionBar(Landroid/view/View;)V': ['->n:Landroid/view/View;','->p()V'],
    TASK+'->p()V': ['->n:Landroid/view/View;','->getLocationOnScreen([I)V','updateFakeActionBarLeftMargin','->o:Landroid/view/View;','->setVisibility(I)V'],
    TASK+'->o()V': ['->p:Landroid/view/View;','Landroid/widget/FrameLayout$LayoutParams;','->setMargins(IIII)V','->o:Landroid/view/View;','updateActionBarSafeArea','->setVisibility(I)V'],
    TASK+'->q(I)V': ['->x:I','->i:Landroid/widget/LinearLayout;','->topMargin:I','->z:Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;'],
    TASK+'->onMeasure(II)V': ['->F:Z','->H:I','->I:I','->J:I','Landroid/widget/RelativeLayout;->onMeasure(II)V'],
    TASK+'->h(Landroid/content/res/Configuration;)V': ['->o:Landroid/view/View;','->setVisibility(I)V','Lcom/tencent/mm/plugin/taskbar/ui/r0;','->postDelayed(Ljava/lang/Runnable;J)Z'],
    LIST+'->y()V': ['0x7f0a00d4','->C:Landroid/view/View;','0x7f0a6bf2','->F:Landroid/view/View;'],
    LIST+'->onScroll(Landroid/widget/AbsListView;III)V': ['->C:Landroid/view/View;','->setTranslationY(F)V','->s:I','->I:I'],
    LIST+'->C()V': ['->s:I','Lcom/tencent/mm/plugin/taskbar/ui/b0;->n:I','Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q(I)V'],
    REC+'->v1()V': ['0x7f0a00d4','->H2:Landroid/view/View;','0x7f0a6bf2','->K2:Landroid/view/View;'],
    REC+'->y1()V': ['->v2:I','Lcom/tencent/mm/plugin/taskbar/ui/b0;->n:I','Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q(I)V'],
    REC+'->u1()V': ['->H2:Landroid/view/View;','->setTranslationY(F)V','->setVisibility(I)V'],
    'Lpo5/y;->onScrolled(Landroidx/recyclerview/widget/RecyclerView;II)V': ['->H2:Landroid/view/View;','->setTranslationY(F)V','->v2:I','Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->m(FII)V'],
    LIST+'->getFirstHeaderVisible()I': ['->i:Lcom/tencent/mm/plugin/taskbar/ui/s;', 'FixedViewInfo;->view:Landroid/view/View;', '->getVisibility()I'],
    'Lcom/tencent/mm/ui/conversation/p3;->M(Lhu5/k;)V': ['->a:Lcom/tencent/mm/ui/conversation/ConversationListView;', 'new-instance', TASK, '->i:Lcom/tencent/mm/plugin/taskbar/ui/s;', '->addHeaderView(Landroid/view/View;)V'],
    REC+'->w1(Lhu5/k;)V': ['new-instance', TASK, '->Y2:Lcom/tencent/mm/plugin/taskbar/ui/s;', '->addHeaderView(Landroid/view/View;)V'],
    REC+'->getFirstHeaderVisible()I': ['->Y2:Lcom/tencent/mm/plugin/taskbar/ui/s;', '->n0(I)Lvv5/w;', '->getVisibility()I'],
    MAIN+'->J0()V': ['initListViewPadding actionBarHeight','->z()Z','->F0(II)V'],
    MAIN+'->F0(II)V': ['->topMargin:I','->r:Landroid/view/View;','setStatusBarMaskView height'],
}
FIELDS_SQL = "SELECT class_descriptor, field_name, field_descriptor, access_flags FROM class_fields WHERE (class_descriptor = '"+TASK+"' AND field_name IN ('n','o','p','q','r','s','i','e','x')) OR (class_descriptor = '"+LIST+"' AND field_name IN ('B','C','F','i','s','m')) OR (class_descriptor = '"+REC+"' AND field_name IN ('H2','K2','Y2','v2','Z2'))"
REFS_SQL = "SELECT method, using_type FROM method_field_accesses WHERE field_class = '"+TASK+"' AND field_name = 'p'"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    digest = hashlib.sha256()
    with path.open('rb') as source:
        for block in iter(lambda: source.read(1024*1024), b''):
            digest.update(block)
    return digest.hexdigest()


def command(args):
    result = subprocess.run(args, capture_output=True, text=True, check=True)
    return result.stdout


def rows(table):
    values = [[item.strip() for item in line.strip().strip('|').split('|')]
              for line in table.splitlines() if line.startswith('|')]
    return values[1:]


def record(apk):
    assert file_sha(apk) == '41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba', 'different source APK'
    methods = {}
    for descriptor, required in METHODS.items():
        file_id = '2' if descriptor.startswith(MAIN) else '7'
        text = command(['dexsql','decode','--input',str(apk),'--file-id',file_id,'--method',descriptor])
        body = '\n'.join(line for line in text.splitlines() if not line.startswith('# file_id='))+'\n'
        for token in required:
            assert token in body, (descriptor,token)
        if descriptor == TASK+'->q(I)V':
            assert '->p:Landroid/view/View;' not in body and '->o:Landroid/view/View;' not in body
        methods[descriptor] = {'body_sha256':sha(body.encode()), 'body_lines':len(body.splitlines()), 'required_tokens':required}
    field_rows = rows(command(['dexsql','query','--input',str(apk),'--sql',FIELDS_SQL]))
    assert len(field_rows) == 20 and all(row[-1]=='1' for row in field_rows)
    refs = sorted(rows(command(['dexsql','query','--input',str(apk),'--sql',REFS_SQL])))
    assert refs == sorted([[TASK+'->d(Landroid/content/Context;)V','put'],[TASK+'->o()V','get']]), refs
    source = ROOT/'docs/evidence/monet-color/visible-profile/inspect_apk_resources.py'
    spec=importlib.util.spec_from_file_location('nice_apk_resources',source)
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    xml={}; resource_records={}
    with zipfile.ZipFile(apk) as archive:
        arsc=archive.read('resources.arsc'); resources=module.Resources(arsc)
        for ident in (0x7f0e1ca4,0x7f0e1ca5,0x7f0e14b3,0x7f0e0078,0x7f07049b):
            resource_records[f'0x{ident:08x}']=resources.records[ident]
        # Read actual layout entries resolved from this APK's resources.arsc, not old decoded paths.
        for ident in (0x7f0e1ca4,0x7f0e1ca5,0x7f0e14b3,0x7f0e0078):
            rec=resources.records[ident][0]; entry=rec['value']; raw=archive.read(entry)
            text=resources.xml(raw)
            xml[rec['name']]={'resource_id':f'0x{ident:08x}','entry':entry,'sha256':sha(raw),'decoded_sha256':sha(text.encode())}
            if ident==0x7f0e1ca5:
                for token in ('<FrameLayout','<com.tencent.mm.plugin.taskbar.ui.TaskBarBottomView','@id/wi(0x7f0a0478)','<RelativeLayout','@id/cg7(0x7f0a1620)','layout_height(0x010100f5)=0x00003801[type=0x05]','@id/meb(0x7f0a5d37)','@id/plus_icon(0x7f0a52d7)','@layout/bn(0x7f0e0078)'):
                    assert token in text, token
            if ident==0x7f0e1ca4:
                for token in ('@id/wk(0x7f0a047a)','layout_height(0x010100f5)=@dimen/ma(0x7f07049b)','@id/wn(0x7f0a047d)','<com.tencent.mm.plugin.taskbar.ui.TaskBarView'):
                    assert token in text,token
        dex={name:sha(archive.read(name)) for name in ('classes11.dex','classes16.dex')}
    return {'versionName':'8.0.78','versionCode':3180,'apk':{'path':str(apk),'sha256':file_sha(apk),'size':apk.stat().st_size,'dex_sha256':dex,'resources_arsc_sha256':sha(arsc)},
            'scope':'Read-only original APK/DexSQL/resource identities. No live hierarchy, pixels, ART, R8, or performance acceptance.',
            'field_declarations':field_rows,'fake_p_references':refs,'methods':methods,'layouts':xml,'resource_records':resource_records,
            'identity':{'fixed_title':'ConversationListView.C / ConversationRecyclerView.H2 resolves root id/ei=0x7f0a00d4 (ActionBarContainer); TaskBarContainer.n is assigned this View by setActionBar(View).',
                        'scrollable_copy':'TaskBarContainer.o is the separately inflated cxw FrameLayout; .p is its RelativeLayout/id/cg7=0x7f0a1620. .q text, .r search and .s plus are children of that separate layout.',
                        'exact_lookup':'Worker-resolve TaskBarContainer.p:View and o:View. Validate p exact RelativeLayout/id0x1620, p.parent === o, o.parent FrameLayout/id0x047a under same exact TaskBarContainer; never infer from arbitrary matching text or top title id.',
                        'geometry':'cxw root is FrameLayout: fake RelativeLayout p is 56dp and overlays sibling TaskBarBottomView/wi (56dp), it is not a separate linear row. Its cxv FrameLayout/wk host is independently fixed at dimen/ma=56dp. GONE removes p from layout; changing p height to zero alone does not collapse the sibling/parent (nor should the TaskBar header be globally collapsed).',
                        'offset':'TaskBarContainer.q(I) updates x and i.topMargin plus desktop.z.d.topMargin only. Native list C / recycler y1 synchronizes s/v2 and animController.n then calls q; no dependency on fake p/o measured height.',
                        'host_rewrites':'p field is only assigned by d and read by safe-area o; direct whole-APK field access query found no native visibility setter through p. o wrapper is independently shown by p()/o() and hidden during configuration h(); showing o does not override a GONE p.',
                        'minimal_reversible_scope':'Suppress only verified fake p with an owner-scoped reversible visibility lease while pinned groups active; retain true fixed n/C/H2 and bar, TaskBarView/BottomView, wrapper geometry, open state, selection/offset callbacks. Existing sidepanel writes to the same p require shared lease semantics; do not restore VISIBLE while another owner still suppresses it.',
                        'neighbours':'Do not remove entire TaskBarContainer or native header, force-close appbrand, hide fixed title anchors ez/hb/ih/ei, clear homepage extension headers, or change immersive backgrounds. Unknown owner/tree mismatch rejects suppression. Touch, animation, multiwindow and pixel geometry remain device tests.'}}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk',type=Path,default=APK)
    parser.add_argument('--write-record',action='store_true')
    args=parser.parse_args(); observed=record(args.apk)
    target=HERE/'host-3180.json'
    if args.write_record:
        assert not target.exists(), 'inspect existing record before replacing'
        target.write_text(json.dumps(observed,ensure_ascii=False,indent=2)+'\n')
    else:
        assert json.loads(target.read_text())==observed,'original APK contracts drifted'
    print(f"PASS actual APK/DexSQL: {len(observed['methods'])} methods, "
          f"{len(observed['field_declarations'])} fields, two fake-p references and "
          f"{len(observed['layouts'])} original compiled layouts")


if __name__=='__main__':
    main()
