package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.io.IOException;
import java.util.*;

/** Media backup/persistence/old-schema behavior through the real codec, schema and catalog. */
public final class MediaSettingChecks {
    private static void check(boolean value) {if(!value)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        var schema=ConfigSchema.standard();var values=new HashMap<String,Object>(schema.defaults());
        var ids=Set.of(AutoCacheSettings.ID,AutoOriginalImageSettings.ID,AutoMergeSettings.ID,AutoViewOriginalSettings.ID,HalfScreenAlbumSettings.ID);
        for(var d:FeatureDefinitions.all())if(ids.contains(d.id())) {
            check(!d.enabledIn(schema.defaults()));check(FeatureCatalog.search(d.title()).stream().anyMatch(e->e.id().equals(d.id())));
            for(var key:d.settings())check(key.backupPolicy()==BackupPolicy.INCLUDE);
            values.put(d.enabled().id(),true);
        }
        values.put(AutoCacheSettings.TYPE.id(),"media_pdf");values.put(AutoCacheSettings.CHATS.id(),"wxid_a|room@chatroom|room@im.chatroom");
        for(boolean backup:new boolean[]{false,true}) {
            var encoded=ConfigCodec.encode(schema,values,backup);var restored=ConfigCodec.decodeCurrentOrLegacy(encoded,backup);
            for(var d:FeatureDefinitions.all())if(ids.contains(d.id()))for(var key:d.settings())check(restored.get(key.id()).equals(values.get(key.id())));
            check(FeatureCatalog.enabled(schema,restored).stream().filter(e->ids.contains(e.id())).count()==5);
            var oldDefinitions=FeatureDefinitions.all().stream().filter(d->!ids.contains(d.id())).toList();var old=FeatureDefinitions.schema(oldDefinitions);
            var migrated=ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old,Map.of(ConfigSchema.LOGGING_ENABLED.id(),true),backup),backup);
            check(Boolean.TRUE.equals(migrated.get(ConfigSchema.LOGGING_ENABLED.id())));
            for(var d:FeatureDefinitions.all())if(ids.contains(d.id()))check(!d.enabledIn(migrated));
            encoded[15]^=1;boolean refused=false;try{ConfigCodec.decodeCurrentOrLegacy(encoded,backup);}catch(IOException expected){refused=true;}check(refused);
        }
        check(!AutoCacheSettings.TYPE.accepts("unknown"));check(!AutoCacheSettings.CHATS.accepts("a||b"));
        check(!AutoCacheSettings.CHATS.accepts("x".repeat(513)));check(!AutoCacheSettings.CHATS.accepts("a\nb"));
        check(!AutoCacheSettings.CHATS.accepts(String.join("|",Collections.nCopies(513,"x"))));
        var boundary=new ArrayList<String>();for(int i=0;i<512;i++)boundary.add("id_"+i);check(AutoCacheSettings.CHATS.accepts(String.join("|",boundary)));
        System.out.println("PASS all seven media settings: default-off, searchable routes, INCLUDE, full codec backup/persistence roundtrip, five enabled catalog entries, prior-schema migration and corrupt/capacity validation");
    }
}