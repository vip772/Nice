# Superseded runtime geometry diagnostics

These failures were retained during this continuation and were superseded by the final zero-exit run.

1. `/tmp/nice-group-statistics-runtime-final-20261129-1723/runtime.log`: the first geometry assertion failed because the JVM tree placed `RecyclerView` directly under `ChattingScrollLayout`; production `FloatingChatHeader.chatRecycler()` intentionally requires the verified `MMChattingListView` host.
2. `/tmp/nice-group-statistics-runtime-diag-20261129-1734/runtime.log`: after diagnostic output, `headerHeight=87`, `measured=66`, `rowTop=0`, `rowMeasured=24`, `listPaddingTop=11`; this confirmed the fixture hierarchy was not exercising the production list discovery path.
3. `/tmp/nice-group-statistics-runtime-fix-20261129-1744/runtime.log`: geometry/coexistence passed after adding the real `MMChattingListView` layer; a later failure-injection branch called `KeyboardLinearLayout.onLayout` while only the footer-owned `ChatFooter.onAttachedToWindow` target was installed.

The fixture was corrected to invoke only the target held by the healthy peer. The final rerun used the freshly compiled current SDK at `/tmp/nice-group-statistics-current-chat-20261129-1806/sdk`: `/tmp/nice-group-statistics-runtime-current-sdk-20261129-1806/result.json`, return code 0, 17,555 assertions, 240 coexistence cycles, and no input drift. The earlier `/tmp/nice-group-statistics-runtime-fix2-20261129-1756/result.json` also passed but used the earlier SDK snapshot; it is not the final current-source evidence.
