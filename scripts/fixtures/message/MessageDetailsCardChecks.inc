    private static Object cardHolder(String name) throws Exception {
        return Class.forName(name).getConstructor().newInstance();
    }
    private static void cardContracts() throws Exception {
        try (var s=new Session()) {
            s.values.put(MessageDetailsSettings.FORMAT.id(),"${msgId}");s.set(ID,true);s.healthy();
            Object session=field(s.context,FeatureContext.class,"session");
            Object scope=field(session,com.nice.mm.core.feature.FeatureController.Session.class,"resources");
            Object runtime=findOwnedMessageRuntime(field(scope,com.nice.mm.core.lifecycle.ResourceScope.class,"resources"),Collections.newSetFromMap(new IdentityHashMap<>()),0);
            check(runtime!=null,"Installed production details runtime");
            Method card=runtime.getClass().getDeclaredMethod("holderCardContainer",Object.class,ViewGroup.class);card.setAccessible(true);
            Method record=runtime.getClass().getDeclaredMethod("forwardedRecordContainer",Object.class,ViewGroup.class);record.setAccessible(true);
            Method note=runtime.getClass().getDeclaredMethod("noteCardContainer",Object.class,ViewGroup.class);note.setAccessible(true);
            Method finder=runtime.getClass().getDeclaredMethod("finderFeedBottomAnchor",View.class,Object.class);finder.setAccessible(true);
            Method plain=runtime.getClass().getDeclaredMethod("isKnownNonCardHolder",Object.class);plain.setAccessible(true);
            var row=new RelativeLayout(APP);
            Object template=cardHolder("@service@");var body=new LinearLayout(APP);body.setOrientation(LinearLayout.VERTICAL);row.addView(body);
            Class.forName("@template@").getDeclaredField("b").set(template,body);
            var shadow=new View(APP);row.addView(shadow);template.getClass().getDeclaredField("b").set(template,shadow);
            check(card.invoke(runtime,template,row)==body,"Template complete declaring body wins over subclass field shadow");
            row.removeView(body);check(card.invoke(runtime,template,row)==null,"Detached verified template never guesses header");row.addView(body);
            for(String[] entry:new String[][]{{"@redpacket@","clickArea"},{"@music@","c"},{"@app@","q"},{"@footer@","e"},{"@frame@","b"},{"@textcard@","f"}}) {
                Object holder=cardHolder(entry[0]);View content=switch(entry[1]) {
                    case "c" -> new LinearLayout(APP);
                    case "b","f" -> new FrameLayout(APP);
                    case "q" -> new RelativeLayout(APP);
                    default -> new View(APP);
                };
                row.addView(content);holder.getClass().getField(entry[1]).set(holder,content);
                check(card.invoke(runtime,holder,row)==content,"Exact full card container "+entry[0]);
                row.removeView(content);check(card.invoke(runtime,holder,row)==null,"No detached-card geometry fallback "+entry[0]);
            }
            Object recordHolder=cardHolder("@record@");var recordBody=new com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingRecordMvvmView(APP);row.addView(recordBody);recordHolder.getClass().getField("b").set(recordHolder,recordBody);
            check(record.invoke(runtime,recordHolder,row)==recordBody,"Complete semantic record card");recordBody.setVisibility(View.GONE);check(record.invoke(runtime,recordHolder,row)==null,"Hidden record waits for native binding");
            Object noteHolder=cardHolder("@note@");var noteBody=new com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingNoteMvvmView(APP);row.addView(noteBody);noteHolder.getClass().getField("b").set(noteHolder,noteBody);
            check(note.invoke(runtime,noteHolder,row)==noteBody,"Complete semantic favorite note card");
            Object finderHolder=cardHolder("@finder@");var feedHost=new LinearLayout(APP);feedHost.setOrientation(LinearLayout.VERTICAL);row.addView(feedHost);var feed=new View(APP);feedHost.addView(feed,new LinearLayout.LayoutParams(240,160));finderHolder.getClass().getField("r").set(finderHolder,feed);finderHolder.getClass().getField("l").set(finderHolder,shadow);
            Object anchor=finder.invoke(runtime,row,finderHolder);check(anchor!=null,"Finder uses complete r card despite different native main container");
            check(feed.getParent()!=feedHost,"Finder owns bounded card-width column");
            var feedLabel=new TextView(APP);feedLabel.setTag("nice_message_details_view");((ViewGroup)feed.getParent()).addView(feedLabel,new LinearLayout.LayoutParams(-1,-2));
            Method cleanup=runtime.getClass().getDeclaredMethod("removeTaggedMessageDetailsViews",View.class,View.class);cleanup.setAccessible(true);mainThread(()->{cleanup.invoke(runtime,row,null);return null;});
            check(feed.getParent()==feedHost,"Finder cleanup restores native parent");
            check(Boolean.TRUE.equals(plain.invoke(runtime,cardHolder("@plain@"))),"Verified file holder retains noncard anchor");
            s.set(ID,false);s.healthy();
        }
        System.out.println("PASS profile-specific full template/service shadow, red packet/music/app/footer/frame/text/record/note/Finder containers, detached/hidden refusal and Finder parent restoration");
    }
