package com.example.teleprompter;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.*;
import java.lang.reflect.*;

/** Runs only in the disposable emulator; exercises actual UI and lifecycle. */
public class SmokeInstrumentation extends Instrumentation {
    private Activity activity;
    private int checks;
    private boolean preview, rotatedDevice;
    private java.util.Map<String,?> original;
    private void restoreOriginal() {
        if(activity!=null) {runOnMainSync(()->activity.finish()); settle();}
        android.content.SharedPreferences.Editor e=getTargetContext().getSharedPreferences("teleprompter",0).edit().clear();
        for(java.util.Map.Entry<String,?> item:original.entrySet()) {
            Object v=item.getValue(); String k=item.getKey();
            if(v instanceof String)e.putString(k,(String)v);
            else if(v instanceof Integer)e.putInt(k,(Integer)v);
            else if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);
            else if(v instanceof Long)e.putLong(k,(Long)v);
            else if(v instanceof Float)e.putFloat(k,(Float)v);
        }
        e.commit();
        if (rotatedDevice) getUiAutomation().setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
        getTargetContext().deleteDatabase(DraftRepository.databaseName);
    }
    @Override public void onCreate(Bundle args) { super.onCreate(args); preview=args!=null && "true".equals(args.getString("preview")); start(); }
    private Object field(Object o,String name) {
        try {Field f=o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o);} catch(Exception e){throw new RuntimeException(e);}
    }
    private void set(Object o,String name,Object value) {
        try {Field f=o.getClass().getDeclaredField(name); f.setAccessible(true); f.set(o,value);} catch(Exception e){throw new RuntimeException(e);}
    }
    private void invoke(String name) {
        MainActivity a=(MainActivity)activity;
        Draft draft=(Draft)field(a,"current");
        if ("clearDraft".equals(name)) {a.store.clear(draft);invoke("showCurrent");return;}
        if ("undoClear".equals(name)) {a.store.undo(draft);invoke("showCurrent");return;}
        if ("save".equals(name)) a.store.put(draft);
        try {Method m=activity.getClass().getDeclaredMethod(name); m.setAccessible(true); m.invoke(activity);} catch(Exception e){throw new RuntimeException(e);}
    }
    private void check(boolean b,String message) {if(!b)throw new AssertionError(message); checks++;}
    private void settle() {runOnMainSync(()->{}); SystemClock.sleep(250); runOnMainSync(()->{});}
    private void launch() {activity=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); settle();}
    private void screenshot(String name) throws Exception {
        android.graphics.Bitmap bitmap=getUiAutomation().takeScreenshot();
        java.io.File file=new java.io.File(getTargetContext().getExternalFilesDir("review"),name+".png");
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}
        bitmap.recycle();
    }
    private void rotate(int requested) {
        if(activity.getResources().getConfiguration().orientation==(requested==1?1:2))return;
        ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);
        if (activity.getResources().getConfiguration().smallestScreenWidthDp>=600) {
            rotatedDevice=true;
            getUiAutomation().setRotation(requested==1?1:0);
        } else runOnMainSync(()->activity.setRequestedOrientation(requested));
        Activity next=waitForMonitorWithTimeout(monitor,10000); removeMonitor(monitor);
        if(next==null)throw new AssertionError("Preview rotation failed"); activity=next; settle();
    }
    private void capturePreview() throws Exception {
        String text="把今天，讲给你听。\n\n有时候，好的表达，\n从一次深呼吸开始。\n\n不用急着说完所有的话，\n也不必追赶别人的节奏。\n\n把目光放在眼前，\n把想法慢慢说清楚。\n\n留一点停顿，\n让每一句话都有回声。\n\n此刻，只管自然表达。\n句中，陪你从容开口。";
        getTargetContext().getSharedPreferences("teleprompter",0).edit().clear().putString("script",text).putInt("fontSize",28).putInt("pageMargin",32).commit();
        launch(); rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        runOnMainSync(()->{Object d=field(activity,"current"); set(d,"title","把今天，讲给你听"); set(d,"anchor",text.indexOf("不用急着")); invoke("showCurrent"); invoke("save");}); settle();
        screenshot("ui-portrait");
        rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); settle(); screenshot("ui-landscape");
        runOnMainSync(()->{set(activity,"countdown",0);invoke("togglePlay");});
        SystemClock.sleep(900); screenshot("ui-focus");
    }
    private void checkMigration() throws Exception {
        android.content.SharedPreferences preferences=getTargetContext().getSharedPreferences("teleprompter",0);
        preferences.edit().clear().putString("selected","second").putString("drafts",
                "[{\"id\":\"first\",\"title\":\"甲\",\"text\":\"第一篇\"},"+
                "{\"id\":\"second\",\"title\":\"乙\",\"text\":\"第二篇\",\"anchor\":2}]").commit();
        try (DraftRepository db=new DraftRepository(getTargetContext())) {
            check(db.all().size()==2,"all 1.3 scripts migrated");
            check(db.current().title.equals("乙") && db.current().anchor==2,"selection and position migrated");
        }
        try (DraftRepository db=new DraftRepository(getTargetContext())) {
            check(db.all().size()==2,"migration runs only once");
            try (java.util.Scanner input=new java.util.Scanner(
                    getContext().getAssets().open("windows-backup.json"),"UTF-8")) {
                check(db.restore(input.useDelimiter("\\A").next())==2 && db.all().size()==4,
                        "append Windows backup");
            }
            Draft imported=db.all().get(0);
            check(imported.favorite && imported.pinned && imported.anchor==7 &&
                    imported.text.equals("**课堂**\n[停顿2秒]\n你好"),"Windows markup and metadata");
            java.io.File sample=new java.io.File(getTargetContext().getExternalFilesDir("review"),"android-backup.json");
            try (java.io.FileOutputStream output=new java.io.FileOutputStream(sample)) {
                output.write(db.backup().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        getTargetContext().deleteDatabase(DraftRepository.databaseName);
    }

    private void checkFeatures() throws Exception {
        MainActivity main=(MainActivity)activity;
        DraftRepository store=main.store;
        String text="[章节：开场]\n**你好**，世界！\n[停顿2秒]\n[切换PPT]\n第二段。";
        Script script=new Script(text,false);
        check(script.words==7,"speech character count excludes instructions");
        check(script.delay==4000,"explicit cues + action time");
        check(script.chapters.size()==1 && script.names.get(0).equals("开场"),"chapter navigation");
        check(!script.display.toString().contains("**"),"emphasis rendering");
        check(script.raw(script.visible(text.indexOf("世界")))==text.indexOf("世界"),"source offset mapping");
        check(new Script("甲，乙。",true).delay==700,"natural pauses");
        StringBuilder longScript=new StringBuilder();
        for (int i=0;i<5000;i++) longScript.append("甲乙丙丁。\n");
        Script parsed=new Script(longScript.toString(),false);
        check(parsed.words==20000 && parsed.paragraphs.size()==5000,"long script");
        check(parsed.total(200)==6000000,"word-rate duration");
        Draft draft=new Draft("课堂",text);
        draft.anchor=text.indexOf("世界");
        draft.revise("前言"+text);
        check(draft.anchor==draft.text.indexOf("世界"),"edits preserve position");
        draft.favorite=draft.pinned=true;
        store.put(draft);
        store.clear(draft);
        draft.revise("新内容");
        store.undo(draft);
        check(store.all().size()==3 && draft.text.contains("世界"),"undo preserves replacement");
        int size=store.all().size();
        String backup=store.backup();
        check(store.restore(backup)==size && store.all().size()==size*2,"backup appends copies");
        try {
            store.restore("{\"juzhong\":1,\"drafts\":[{\"text\":\"x\"},{}]}");
            throw new AssertionError("invalid backup accepted");
        } catch (org.json.JSONException expected) {
            check(store.all().size()==size*2,"bad backup rolls back");
        }
        check(store.all().get(0).favorite && store.all().get(0).pinned,"restore metadata");
        runOnMainSync(()->{
            Draft d=(Draft)field(main,"current");
            d.text=text;
            d.anchor=0;
            set(main,"perMinute",true);
            set(main,"natural",true);
            set(main,"guideY",25);
            set(main,"countdown",0);
            invoke("showCurrent");
            invoke("save");
        });
        settle();
        runOnMainSync(()->{
            TeleprompterEngine engine=(TeleprompterEngine)field(main,"engine");
            Script s=(Script)field(main,"script");
            check(Math.abs(engine.duration()-s.total(200))<1,"timeline includes pauses");
            check(engine.advance(500)==0,"chapter time");
            engine.seek(0);
            int y60=0,y120=0;
            for (int i=0;i<150;i++) y60=engine.advance(1000.0/60);
            engine.seek(0);
            for (int i=0;i<300;i++) y120=engine.advance(1000.0/120);
            check(y60>0 && Math.abs(y60-y120)<=1,"same position at 60 and 120 Hz");
            engine.seek(0);
            android.view.View guide=(android.view.View)field(main,"guide");
            ScrollView scroll=(ScrollView)field(main,"scroll");
            check(Math.abs(guide.getTop()+guide.getHeight()/2-scroll.getHeight()/4)<4,"guide adjustment");
            RemoteController.assign(main.prefs,0,android.view.KeyEvent.KEYCODE_PAGE_DOWN);
            check(RemoteController.key(main.prefs,6)==android.view.KeyEvent.KEYCODE_SPACE,"conflicting mappings swap");
            main.dispatchKeyEvent(new android.view.KeyEvent(0,android.view.KeyEvent.KEYCODE_PAGE_DOWN));
        });
        SystemClock.sleep(550);
        runOnMainSync(()->{
            check((Boolean)field(main,"playing"),"mapped remote starts playback");
            check((Boolean)field(main,"quiet"),"automatic focus");
            main.dispatchKeyEvent(new android.view.KeyEvent(0,android.view.KeyEvent.KEYCODE_PAGE_DOWN));
            check(!(Boolean)field(main,"playing"),"mapped remote pauses");
            main.dispatchKeyEvent(new android.view.KeyEvent(0,android.view.KeyEvent.KEYCODE_SPACE));
            check(((ScrollView)field(main,"scroll")).getScrollY()>0,"paragraph jump");
        });
        for (Class<?> type:new Class<?>[]{SettingsActivity.class,DraftListActivity.class,EditorActivity.class}) {
            ActivityMonitor monitor=addMonitor(type.getName(),null,false);
            runOnMainSync(()->main.open(type));
            Activity next=waitForMonitorWithTimeout(monitor,5000);
            removeMonitor(monitor);
            check(next!=null,"open "+type.getSimpleName());
            settle();
            if (next instanceof EditorActivity) {
                runOnMainSync(()->((EditText)field(next,"editor")).append("\n编辑保存验证"));
            }
            runOnMainSync(next::finish);
            settle();
        }
        check(store.current().text.endsWith("编辑保存验证"),"editor persists before debounce");
    }

    @Override public void onStart() {
        Bundle result=new Bundle();
        DraftRepository.databaseName="instrumentation.db";
        getTargetContext().deleteDatabase(DraftRepository.databaseName);
        original=new java.util.HashMap<>(getTargetContext().getSharedPreferences("teleprompter",0).getAll());
        try {
            if(preview) {capturePreview(); restoreOriginal(); result.putString("stream","PASS: portrait and landscape UI screenshots captured\n"); finish(Activity.RESULT_OK,result); return;}
            checkMigration();
            getTargetContext().getSharedPreferences("teleprompter",0).edit().clear().putString("script","旧版本稿件迁移验证").commit();
            launch(); rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            runOnMainSync(()->{
                check(((TextView)field(activity,"reader")).getText().toString().contains("旧版本"),"legacy migration");
                invoke("clearDraft"); check(((TextView)field(activity,"reader")).length()==0,"clear");
                invoke("undoClear"); check(((TextView)field(activity,"reader")).getText().toString().contains("旧版本"),"undo");
                Object d=field(activity,"current"); StringBuilder text=new StringBuilder();
                for(int i=0;i<100;i++) text.append("第 ").append(i).append(" 行：保持自然表达，稳定阅读台词。\n");
                set(d,"text",text.toString()); set(d,"anchor",0); set(activity,"countdown",0); invoke("showCurrent"); invoke("save");
            }); settle();
            runOnMainSync(()->invoke("togglePlay")); SystemClock.sleep(1800); runOnMainSync(()->{});
            runOnMainSync(()->{
                check((Boolean)field(activity,"playing"),"play starts");
                check(((ScrollView)field(activity,"scroll")).getScrollY()>0,"continuous scroll advances");
                check((activity.getWindow().getAttributes().flags & 128)!=0,"screen stays awake");
                callActivityOnPause(activity);
                check(!(Boolean)field(activity,"playing") && !(Boolean)field(activity,"counting"),"pause clears state");
                check((activity.getWindow().getAttributes().flags & 128)==0,"pause releases keep awake");
                callActivityOnResume(activity);
            }); settle();
            runOnMainSync(()->{
                set(activity,"countdown",3); invoke("togglePlay"); check((Boolean)field(activity,"counting"),"countdown starts"); invoke("pause");
                check(!(Boolean)field(activity,"counting"),"countdown cancels");
                ScrollView scroll=(ScrollView)field(activity,"scroll");
                invoke("togglePlay");
                boolean clicked=scroll.performAccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null);
                check(clicked && !(Boolean)field(activity,"counting"),"accessibility action cancels countdown");
                invoke("togglePlay");
                long now=SystemClock.uptimeMillis();
                for (int action:new int[]{android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP}) {
                    android.view.MotionEvent event=android.view.MotionEvent.obtain(now,now,action,40,40,0);
                    scroll.dispatchTouchEvent(event);
                    event.recycle();
                }
                check(!(Boolean)field(activity,"counting"),"tap on script cancels countdown");
                check(!scroll.isClickable(),"pause action unavailable while paused");
                set(activity,"countdown",0); set(activity,"fontSize",40); set(activity,"mirrored",true);
                Object d=field(activity,"current"); set(d,"anchor",400); invoke("showCurrent");
            }); settle();
            runOnMainSync(()->{
                check(((ScrollView)field(activity,"scroll")).getScrollY()>0,"anchor restores"); invoke("save"); activity.finish();
            }); settle(); launch();
            Activity previous=activity;
            rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            check(activity!=previous,"rotation recreates screen");
            runOnMainSync(()->{
                check(activity.getResources().getConfiguration().orientation==2,"landscape layout");
                check(((ScrollView)field(activity,"scroll")).getHeight()>0,"landscape reading area");
                ScrollView s=(ScrollView)field(activity,"scroll"); int[] location=new int[2]; s.getLocationOnScreen(location);
                check(Math.abs(location[0]+s.getWidth()/2-activity.getResources().getDisplayMetrics().widthPixels/2)<4,"reading column centered on screen");
                int width=s.getWidth(); invoke("togglePlay");
                check(((android.view.View)field(activity,"header")).getVisibility()==android.view.View.VISIBLE,"left controls stay visible during play");
                check(((android.view.View)field(activity,"tools")).getVisibility()==android.view.View.VISIBLE,"right controls stay visible during play");
                check(s.getWidth()==width,"reading width stable during play"); invoke("pause");
            });
            runOnMainSync(()->{
                check((Integer)field(activity,"fontSize")==40,"font persists");
                check((Boolean)field(activity,"mirrored"),"mirror persists");
                check(((ScrollView)field(activity,"scroll")).getScrollY()>0,"position persists after recreation");
                invoke("clearDraft"); activity.finish();
            }); settle(); launch();
            runOnMainSync(()->{invoke("undoClear"); check(((TextView)field(activity,"reader")).length()>1000,"undo persists after recreation");}); settle();
            runOnMainSync(()->{
                ScrollView s=(ScrollView)field(activity,"scroll"); TextView r=(TextView)field(activity,"reader");
                s.scrollTo(0,r.getHeight()-s.getHeight()-5); set(activity,"speed",10); invoke("togglePlay");
            }); SystemClock.sleep(1600); runOnMainSync(()->{});
            runOnMainSync(()->{
                check(!(Boolean)field(activity,"playing"),"end stops automatically");
                check(((TextView)field(activity,"progress")).getText().toString().contains("已读完"),"end status");
            });
            checkFeatures();
            restoreOriginal(); result.putString("stream","PASS: "+checks+" regression assertions\n"); finish(Activity.RESULT_OK,result);
        } catch(Throwable e) {restoreOriginal(); result.putString("stream","FAIL: "+e+"\n"+android.util.Log.getStackTraceString(e)); finish(Activity.RESULT_CANCELED,result);}
    }
}
