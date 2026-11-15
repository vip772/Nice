package com.nice.mm.runtime;

import java.lang.reflect.*;
import java.util.*;
import org.json.*;
import static com.nice.mm.runtime.HomeExtensionChecks.*;

/** Production JSON/lyric/navigation/attachment contracts; no remote API or Android pixels claimed. */
public final class HomeDataChecks {
    static JSONObject temperature(double value) throws JSONException { return new JSONObject().put("unit","°C").put("value",value); }
    static JSONObject day(int index) throws JSONException {
        return new JSONObject().put("forecastStartTime","2026-11-"+(15+index)+"T00:00:00+08:00")
            .put("temperatureMax",temperature(22+index)).put("temperatureMin",temperature(12+index))
            .put("daytime",new JSONObject().put("condition",new JSONObject().put("code","100").put("text","晴")));
    }
    static void run() throws Exception {
        try (var session = new Session()) {
            session.enable(true);
            Object weather = call(active(), "getWeather");
            var now = new JSONObject().put("humidity",0.65).put("wind",new JSONObject().put("speed",new JSONObject().put("unit","m/s").put("value",3)))
                .put("temperature",temperature(20)).put("feelsLike",temperature(19))
                .put("condition",new JSONObject().put("code","100").put("text","晴"));
            JSONArray week = new JSONArray(); for (int i=0;i<7;i++) week.put(day(i));
            JSONObject normalized = (JSONObject)call(weather,"normalize",now,new JSONObject().put("days",week));
            var current = normalized.getJSONObject("current");
            check(current.getDouble("relative_humidity_2m")==65 && Math.abs(current.getDouble("wind_speed_10m")-10.8)<0.001,"Humidity and wind units");
            check(normalized.getJSONArray("week").length()==7 && normalized.getJSONObject("daily").getJSONArray("temperature_2m_min").getDouble(0)==12,"Seven-day forecast preserves temperatures");
            try { call(weather,"normalize",new JSONObject(now.toString()).put("humidity",2),new JSONObject().put("days",week));throw new AssertionError("Invalid weather accepted"); }
            catch (IllegalStateException expected) { }
            JSONObject backup = (JSONObject)call(weather,"normalizeBackup",new JSONObject().put("current",new JSONObject().put("weather_code",0).put("is_day",0)));
            check(backup.getJSONObject("current").getInt("weather_code")==150 && backup.getString("provider").equals("open-meteo"),"Fallback retains night icon and provider");
            check("朝阳区".equals(call(weather,"districtName","街道","朝阳区","北京")),"District precedes locality");
        }
        Class<?> lyrics = Class.forName("com.nice.mm.runtime.host.home.HomeMusicLyrics");
        Object parser = lyrics.getField("INSTANCE").get(null);
        String text = "[offset:-500]\n[00:01.000]first\n[00:02.000][00:03.000]repeat\n[ar:artist]\n";
        var lines = (List<?>)call(parser,"parse",text);
        check(lines.size()==3 && (Integer)call(parser,"indexAt",lines,499)==-1 && (Integer)call(parser,"indexAt",lines,2500)==2,"Multi-stamp lyrics, offset and binary-search boundary");
        Class<?> timeline = Class.forName("com.nice.mm.runtime.host.home.HomeMusicLyricTimeline");
        Object display = timeline.getDeclaredConstructor().newInstance();
        check("repeat".equals(call(display,"text","[00:01]first\n[00:02]repeat",2000,"title")),"Floating lyric selects current line");
        check("changed".equals(call(display,"text","[00:00]changed",0,"title")),"New lyric source invalidates timeline");
        Method step = Class.forName("com.nice.mm.runtime.host.home.HomeMusicFavoriteNavigationKt").getMethod("favoriteStepIndex",int.class,int.class,int.class,boolean.class);
        check((Integer)step.invoke(null,3,2,1,false)==0 && (Integer)step.invoke(null,3,-1,-1,false)==2,"Favorite wrap and absent-current previous");
        for(int i=0;i<100;i++) check((Integer)step.invoke(null,3,1,1,true)!=1,"Shuffle excludes current song");
        Method refs = Class.forName("com.nice.mm.runtime.config.PaymentMediaStore").getDeclaredMethod("referenceIds",Map.class);refs.setAccessible(true);
        String a="a".repeat(64)+".png",b="b".repeat(64)+".video";
        var configuration = Map.of("home_extension.home_calendar_background","nice-media:"+a,"home_extension.home_extension_photo","nice-media:"+b,
            "auto_transfer.reply","nice-media:"+a,"home_extension.title","nice-media:"+"c".repeat(64)+".png");
        check(((Set<?>)refs.invoke(null,configuration)).equals(Set.of(a,b)),"Backup includes homepage attachments and deduplicates existing payment references only");
        System.out.println("PASS production weather unit/seven-day/fallback validation, district selection, lyric boundaries/source change, favorite navigation/shuffle and shared backup reference collection");
    }
}