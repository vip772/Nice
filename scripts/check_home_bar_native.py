#!/usr/bin/env python3
"""Verify the complete local WeChat 8.0.78/3180 HomeBar DEX-to-smali contract.

This is a read-only source-contract check. It does not install or run WeChat and does not
validate Android ART behavior, rendering, input latency, or device performance.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import zipfile
from pathlib import Path

DEFAULT_DECODED = Path("/sdcard/Download/wechat8078_decoded")
DEFAULT_DEX = Path("/tmp/wechat8078_dex")
DEFAULT_APK = Path("/sdcard/Download/微信8078.apk")

INPUTS = {
    "main_tab": "smali_classes9/com/tencent/mm/ui/MainTabUI.smali",
    "tabs_adapter": "smali_classes9/com/tencent/mm/ui/MainTabUI$TabsAdapter.smali",
    "bottom_tab": "smali_classes9/com/tencent/mm/ui/LauncherUIBottomTabView.smali",
    "fragment_state_pager_adapter": "smali_classes2/androidx/fragment/app/e2.smali",
    "view_pager": "smali_classes14/com/tencent/mm/ui/mogic/WxViewPager.smali",
    "custom_view_pager": "smali_classes8/com/tencent/mm/ui/base/CustomViewPager.smali",
    "frosted_content": "smali_classes14/com/tencent/mm/ui/FrostedContentView.smali",
    "recent_controller": "smali_classes16/com/tencent/mm/plugin/taskbar/ui/b0.smali",
    "conversation_list": "smali_classes16/com/tencent/mm/ui/conversation/ConversationListView.smali",
    "conversation_recycler": "smali_classes16/com/tencent/mm/ui/conversation/recycler/ConversationRecyclerView.smali",
    "recycler_scroll_listener": "smali_classes16/po5/y.smali",
    "recycler_base": "smali_classes17/androidx/recyclerview/widget/RecyclerView.smali",
}


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def method_body(source: str, name: str, descriptor: str) -> str:
    lines = source.splitlines()
    suffix = f" {name}{descriptor}"
    start = next((i for i, line in enumerate(lines) if line.startswith(".method ") and line.endswith(suffix)), None)
    require(start is not None, f"Missing native method {name}{descriptor}")
    end = next((i for i in range(start + 1, len(lines)) if lines[i].strip() == ".end method"), None)
    require(end is not None, f"Unterminated native method {name}{descriptor}")
    return "\n".join(lines[start : end + 1])


def has_field(source: str, name: str, descriptor: str) -> bool:
    suffix = f" {name}:{descriptor}"
    return any(line.startswith(".field ") and line.endswith(suffix) for line in source.splitlines())


def check_member_contracts(decoded: Path, sources: dict[str, str]) -> list[dict[str, str]]:
    contracts: list[dict[str, str]] = []

    def field(key: str, name: str, descriptor: str) -> None:
        require(has_field(sources[key], name, descriptor), f"{INPUTS[key]} missing field {name}:{descriptor}")
        contracts.append({"kind": "field", "owner": key, "member": f"{name}:{descriptor}"})

    def method(key: str, name: str, descriptor: str) -> str:
        body = method_body(sources[key], name, descriptor)
        contracts.append({"kind": "method", "owner": key, "member": f"{name}{descriptor}"})
        return body

    require(".class public Lcom/tencent/mm/ui/MainTabUI;" in sources["main_tab"], "Unexpected MainTabUI descriptor")
    require(".super Ljava/lang/Object;" in sources["main_tab"], "Unexpected MainTabUI superclass")
    field("main_tab", "mViewPager", "Lcom/tencent/mm/ui/base/CustomViewPager;")
    field("main_tab", "mTabsAdapter", "Lcom/tencent/mm/ui/MainTabUI$TabsAdapter;")
    field("main_tab", "o", "Ljava/util/HashMap;")
    field("main_tab", "a", "Lcom/tencent/mm/ui/MMFragmentActivity;")
    create = method("main_tab", "d", "()V")
    require("MainTabUI$TabsAdapter;-><init>" in create and "mTabsAdapter:Lcom/tencent/mm/ui/MainTabUI$TabsAdapter;" in create,
            "MainTabUI.d()V no longer constructs/assigns its native pager adapter")
    change = method("main_tab", "a", "(I)V")
    require("MainTabUI$TabsAdapter;->getCount()I" in change and "setCurrentItem" in change,
            "MainTabUI.a(I)V no longer validates logical tabs and updates the pager")
    logical_get = method("main_tab", "h", "(I)Lcom/tencent/mm/ui/MMFragment;")
    require("->o:Ljava/util/HashMap;" in logical_get and "Ljava/util/HashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;" in logical_get,
            "MainTabUI logical Fragment cache contract changed")

    require(".super Landroidx/fragment/app/e2;" in sources["tabs_adapter"], "TabsAdapter no longer extends e2")
    field("tabs_adapter", "this$0", "Lcom/tencent/mm/ui/MainTabUI;")
    field("tabs_adapter", "mViewPager", "Lcom/tencent/mm/ui/mogic/WxViewPager;")
    for name, descriptor in (
        ("getCount", "()I"),
        ("getItem", "(I)Landroidx/fragment/app/Fragment;"),
        ("onPageScrolled", "(IFI)V"),
        ("onPageSelected", "(I)V"),
        ("onTabClick", "(I)V"),
    ):
        method("tabs_adapter", name, descriptor)

    require(".super Lcom/tencent/mm/ui/mogic/WxViewPager;" in sources["custom_view_pager"],
            "CustomViewPager is no longer assignable to WxViewPager")
    for name, descriptor in (
        ("getAdapter", "()Landroidx/viewpager/widget/a;"),
        ("getCurrentItem", "()I"),
        ("setAdapter", "(Landroidx/viewpager/widget/a;)V"),
        ("setCurrentItem", "(IZ)V"),
        ("setCurrentItemNotify", "(IZ)V"),
    ):
        method("view_pager", name, descriptor)

    for name, descriptor in (
        ("mCurrentPrimaryItem", "Landroidx/fragment/app/Fragment;"),
        ("mFragments", "Ljava/util/ArrayList;"),
        ("mSavedState", "Ljava/util/ArrayList;"),
    ):
        field("fragment_state_pager_adapter", name, descriptor)
    instantiate = method("fragment_state_pager_adapter", "instantiateItem", "(Landroid/view/ViewGroup;I)Ljava/lang/Object;")
    cached_lookup = instantiate.find("Landroidx/fragment/app/e2;->mFragments:Ljava/util/ArrayList;")
    cache_get = instantiate.find("Ljava/util/ArrayList;->get(I)Ljava/lang/Object;")
    cached_return = instantiate.find("return-object v0")
    get_item = instantiate.find("Landroidx/fragment/app/e2;->getItem(I)Landroidx/fragment/app/Fragment;")
    require(-1 not in (cached_lookup, cache_get, cached_return, get_item) and cached_lookup < cache_get < cached_return < get_item,
            "FragmentStatePagerAdapter no longer returns cached position before getItem")
    pager_replace = method("view_pager", "setAdapter", "(Landroidx/viewpager/widget/a;)V")
    for reference in (
        "->destroyItem(Landroid/view/ViewGroup;ILjava/lang/Object;)V",
        "->finishUpdate(Landroid/view/ViewGroup;)V",
        "->mItems:Ljava/util/ArrayList;",
        "Ljava/util/ArrayList;->clear()V",
    ):
        require(reference in pager_replace, f"WxViewPager.setAdapter missing native teardown operation {reference}")

    for name, descriptor in (
        ("k", "(I)V"),
        ("j", "(I)V"),
        ("f", "(Z)V"),
        ("i", "(I)V"),
    ):
        method("bottom_tab", name, descriptor)
    field("bottom_tab", "B", "Landroid/view/View$OnClickListener;")

    frosted = sources["frosted_content"]
    require(".super Lcom/tencent/mm/ui/LayoutListenerView;" in frosted, "Unexpected FrostedContentView superclass")
    for name, descriptor in (
        ("f", "Z"), ("g", "I"), ("h", "I"), ("i", "I"), ("m", "I"),
    ):
        field("frosted_content", name, descriptor)
    configure_frost = method("frosted_content", "a", "(ZIF)V")
    require("->setFrostedEnabled(Z)V" in configure_frost and "->g:I" in configure_frost and
            "->h:I" in configure_frost and "->i:I" in configure_frost and "->m:I" in configure_frost,
            "FrostedContentView.a(ZIF)V no longer preserves its style updates")
    for name, descriptor in (
        ("getFrostedEnabled", "()Z"), ("setFrostedEnabled", "(Z)V"),
        ("getBlurRadius", "()I"), ("setBlurRadius", "(I)V"),
        ("getFrostedColor", "()I"), ("setFrostedColor", "(I)V"),
        ("getTopBlurAreaHeight", "()I"), ("setTopBlurAreaHeight", "(I)V"),
        ("getBottomBlurAreaHeight", "()I"), ("setBottomBlurAreaHeight", "(I)V"),
    ):
        method("frosted_content", name, descriptor)

    field("recent_controller", "d", "Landroid/content/Context;")
    field("recent_controller", "P", "Z")
    panel_change = method("recent_controller", "m", "(ZZII)V")
    panel_close = method("recent_controller", "n", "(Z)V")
    flag = r"iput-boolean ([vp]\d+), [vp]\d+, Lcom/tencent/mm/plugin/taskbar/ui/b0;->P:Z"
    for body, value in ((panel_change, 1), (panel_close, 0)):
        write = re.search(flag, body)
        require(write is not None and re.search(rf"const/4 {write[1]}, 0x{value}\b", body[:write.start()]),
                f"Native panel must write its open flag to {value}")
    require(panel_change.index("->P:Z") < panel_change.index("Lcom/tencent/mm/plugin/taskbar/ui/l0;") and
            "->n(Z)V" in panel_change, "Native panel state must not depend on its optional header animation")
    for name, descriptor in (("onScroll", "(Landroid/widget/AbsListView;III)V"),
                             ("onScrollStateChanged", "(Landroid/widget/AbsListView;I)V")):
        method("conversation_list", name, descriptor)
    for name, descriptor in (("onScrolled", "(Landroidx/recyclerview/widget/RecyclerView;II)V"),
                             ("onScrollStateChanged", "(Landroidx/recyclerview/widget/RecyclerView;I)V")):
        method("recycler_scroll_listener", name, descriptor)
    method("conversation_recycler", "getFirstVisiblePosition", "()I")
    getter = method("recycler_base", "getScrollState", "()I")
    setter = method("recycler_base", "setScrollState", "(I)V")
    state_field = "Landroidx/recyclerview/widget/RecyclerView;->T:I"
    listener = "->onScrollStateChanged(Landroidx/recyclerview/widget/RecyclerView;I)V"
    state_write = setter.find("iput p1, p0, " + state_field)
    require("iget v0, p0, " + state_field in getter and "return v0" in getter and
            0 <= state_write < setter.find(listener),
            "RecyclerView must write the live scroll state before dispatching listeners")
    return contracts


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--decoded", type=Path, default=DEFAULT_DECODED)
    parser.add_argument("--dex-dir", type=Path, default=DEFAULT_DEX)
    parser.add_argument("--apk", type=Path, default=DEFAULT_APK)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()

    sources: dict[str, str] = {}
    inputs = []
    for key, relative in INPUTS.items():
        path = args.decoded / relative
        require(path.is_file(), f"Missing native source {path}; a complete WeChat 8.0.78 decode is required")
        sources[key] = path.read_text(encoding="utf-8")
        inputs.append({"path": str(path), "sha256": sha256(path)})

    dex_files = sorted(args.dex_dir.glob("*.dex")) if args.dex_dir.is_dir() else []
    require(args.apk.is_file(), f"Existing WeChat 8.0.78 APK is required: {args.apk}")
    required_dex_names = {
        "classes.dex" if relative.split("/", 1)[0] == "smali" else
        f"classes{relative.split('/', 1)[0].removeprefix('smali_classes')}.dex"
        for relative in INPUTS.values()
    }
    with zipfile.ZipFile(args.apk) as archive:
        apk_dex_entries = {
            name: hashlib.sha256(archive.read(name)).hexdigest()
            for name in archive.namelist()
            if "/" not in name and re.fullmatch(r"classes(?:[0-9]+)?\.dex", name)
        }
        require(apk_dex_entries, "The supplied APK has no root DEX entries")
        require(required_dex_names <= apk_dex_entries.keys(),
                f"APK is missing DEX contracts: {sorted(required_dex_names - apk_dex_entries.keys())}")
        retained = {path.name: path for path in dex_files}
        for name in required_dex_names:
            path = retained.get(name)
            require(path is not None, f"Missing retained DEX required by native contracts: {name}")
            require(sha256(path) == apk_dex_entries[name], f"Retained DEX does not match APK entry {name}")
    dex_metadata = [
        {"name": name, "sha256": digest, "retained_copy_verified": name in required_dex_names}
        for name, digest in sorted(apk_dex_entries.items())
    ]
    apk_metadata = {"path": str(args.apk), "sha256": sha256(args.apk), "bytes": args.apk.stat().st_size}

    contracts = check_member_contracts(args.decoded, sources)
    report = {
        "scope": "WeChat 8.0.78/3180 HomeBar native declarations and source operation contracts",
        "host_version": "8.0.78",
        "host_build": 3180,
        "apk": apk_metadata,
        "complete_dex_inputs": dex_metadata,
        "smali_inputs": inputs,
        "contracts_checked": len(contracts),
        "contracts": contracts,
        "behavior_evidence": [
            "MainTabUI.d()V constructs and installs TabsAdapter on its CustomViewPager.",
            "MainTabUI.a(I)V validates logical indices via adapter getCount before pager selection.",
            "MainTabUI.h(I) consults its logical Fragment HashMap; this map is not cleared by pager reset.",
            "FragmentStatePagerAdapter.instantiateItem returns mFragments[position] before getItem(position).",
            "WxViewPager.setAdapter detaches the previous adapter, destroys mItems, finishes update, clears mItems, and records the replacement adapter.",
            "FrostedContentView.a(ZIF)V writes enabled plus blur/color/area state; only its first Boolean is the suppression input.",
        ],
        "boundaries": [
            "Read-only DEX/smali contract validation; no WeChat process or phone interaction.",
            "Does not establish ART Hook dispatch, successful UI rendering, touch behavior, or performance.",
        ],
    }
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, ensure_ascii=True, indent=2) + "\n", encoding="utf-8")
    print(f"PASS {len(contracts)} native member contracts and pager/frost checks; {len(required_dex_names)} retained contract DEX files match {len(apk_dex_entries)} APK entries")
    if apk_metadata:
        print(f"APK SHA256 {apk_metadata['sha256']}")
    if args.output:
        print(f"Evidence JSON {args.output}")


if __name__ == "__main__":
    main()
