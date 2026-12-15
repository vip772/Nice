package com.nice.mm.runtime;

import com.tencent.mm.plugin.gallery.model.GalleryItem$MediaItem;
import com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI;
import com.tencent.mm.plugin.gallery.ui.ImagePreviewUI;
import db3.e0$$e;
import db3.s3$$k;
import static com.nice.mm.runtime.MediaFeatureChecks.*;

/** A normal return does not imply that the 3220 async refresh accepted its inputs. */
public final class Merge3220Checks {
    private static void refresh(Runnable task) throws Exception {
        var run = task.getClass().getDeclaredMethod("run");
        mainThread(() -> invoke(run, task, new Object[0], () -> { task.run(); return null; }));
    }

    public static void main(String[] args) throws Exception {
        try (var s = new Session(HalfScreenAlbumChecks.HOST)) {
            s.set("auto_merge", true); s.healthy();
            var album = new AlbumPreviewUI(); var preview = new ImagePreviewUI();
            album.getIntent().putExtra("query_source_type", 3).putExtra("GalleryUI_ToUser", "peer");
            preview.getIntent().putExtra("query_source_type", 3).putExtra("GalleryUI_ToUser", "peer");
            var a = new e0$$e(); a.d = album; var p = new s3$$k(); p.d = preview;
            for (int i = 0; i < 3; i++) {
                var item = new GalleryItem$MediaItem() { public int getType() { return 1; } };
                item.e = "fixture-" + i; album.m.g.add(item); preview.m.add(item.e); preview.n.add(item);
            }
            album.v2 = preview.x2 = 4; a.e = p.e = 3;
            refresh(a); refresh(p);
            check(a.calls == 1 && p.calls == 1 && album.l2.clicks == 0 && preview.V1.clicks == 0, "Stale tickets ignored on both visible pages");
            a.e = p.e = 4; a.f = p.f = 2;
            refresh(a); refresh(p);
            check(album.l2.clicks == 0 && preview.V1.clicks == 0, "Native eligibility wins over three selected items");
            a.f = p.f = 3;
            album.getIntent().putExtra("query_source_type", 7); preview.getIntent().putExtra("GalleryUI_ToUser", " ");
            refresh(a); refresh(p);
            check(album.l2.clicks == 0 && preview.V1.clicks == 0, "Other sources and missing recipient unchanged");
            album.getIntent().putExtra("query_source_type", 3); preview.getIntent().putExtra("GalleryUI_ToUser", "peer");
            refresh(a); refresh(p); refresh(a); refresh(p);
            check(a.calls == 5 && p.calls == 5 && album.k2 && album.m2.isChecked() && album.l2.clicks == 1
                    && preview.U1 && preview.W1.isChecked() && preview.V1.clicks == 1, "Current ticket updates both native flags and checkboxes once");
            s.healthy();
        }
        System.out.println("PASS 3220 album + preview stale ticket, eligible count, chat filters and once-only merge");
    }
}
