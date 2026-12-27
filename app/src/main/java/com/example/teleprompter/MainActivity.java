package com.example.teleprompter;

import android.content.pm.ActivityInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Screen {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Draft current;
    private Script script;
    private TeleprompterEngine engine;
    private LinearLayout header, tools;
    private ScrollView scroll;
    private ReaderView reader;
    private TextView title,progress,speedValue,count;
    private View guide;
    private Button play;
    private final ArrayList<View> secondary=new ArrayList<>();
    private boolean playing,counting,mirrored,restoring,completed,landscape,focus,perMinute,natural,quiet;
    private int fontSize,speed,rate,countdown,marker,background,guideY,lastSecond=-1;
    private long lastFrame,countdownEnd;
    private double session;
    private boolean refresh;
    private boolean legacyWarningShown;
    private static final int EXPORT_LEGACY=71;
    private int activeLine;
    private float subLine;
    private int resumeAnchor=-1;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        loadOrRetry();
    }
    private void loadOrRetry() {
        try {
            load();
            if (!legacyWarningShown && prefs.contains("draftsRecovery")) {
                legacyWarningShown=true;
                new android.app.AlertDialog.Builder(this).setTitle("发现旧版迁移恢复数据")
                        .setMessage("旧版本可能只迁移了部分稿件。原始数据仍在本机，可先导出备份，避免重复导入覆盖现有稿件。")
                        .setPositiveButton("导出原始数据",(d,i)->exportLegacy())
                        .setNegativeButton("稍后",null).show();
            }
        }
        catch (DraftRepository.MigrationException e) {
            new android.app.AlertDialog.Builder(this).setTitle("旧稿迁移失败")
                    .setMessage("原始旧稿仍保留在本机，未提交部分迁移。可导出原始数据备份，排查问题后重试。")
                    .setCancelable(false).setPositiveButton("重试",(d,i)->loadOrRetry())
                    .setNeutralButton("导出原始数据",(d,i)->exportLegacy())
                    .setNegativeButton("关闭",(d,i)->finish()).show();
        }
    }
    private void exportLegacy() {
        android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(android.content.Intent.EXTRA_TITLE,"句中旧稿原始数据.json");
        try { startActivityForResult(intent,EXPORT_LEGACY); }
        catch (android.content.ActivityNotFoundException e) { toast("找不到文件选择器"); loadOrRetry(); }
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=EXPORT_LEGACY) return;
        if (result==RESULT_OK && data!=null && data.getData()!=null) {
            try {
                String json=new org.json.JSONObject().put("draftsRaw",prefs.getString("drafts","[]"))
                        .put("draftsRecovery",prefs.getString("draftsRecovery",""))
                        .put("script",prefs.getString("script","")).put("selected",prefs.getString("selected","")).toString();
                try (java.io.OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")) {
                    if (out==null) throw new java.io.IOException("No output stream");
                    out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                toast("原始数据已导出");
            } catch (Exception e) { toast("导出失败，原始数据仍保留在本机"); }
        }
        loadOrRetry();
    }
    @Override protected void onResume() {
        super.onResume();
        if (refresh) {
            refresh=false;
            String oldId=current.id;
            double previous=session;
            load();
            if (current.id.equals(oldId)) session=previous;
        }
    }
    private void navigate(Class<?> page) {
        pause();
        refresh=true;
        open(page);
    }

    private void load() {
        current=store.current();
        fontSize=prefs.getInt("fontSize",28);
        speed=Math.max(1,Math.min(10,prefs.getInt("speed",5)));
        rate=prefs.getInt("rate",200);
        focus=prefs.getBoolean("focus",true);
        perMinute=prefs.getBoolean("perMinute",false);
        natural=prefs.getBoolean("natural",false);
        mirrored=prefs.getBoolean("mirrored",false);
        marker=prefs.getInt("marker",prefs.getBoolean("guide",true)?0:2);
        guideY=prefs.getInt("guideY",50);
        countdown=prefs.getInt("countdown",3);
        background=prefs.getBoolean("black",false)?Color.BLACK:BG;
        landscape=getResources().getConfiguration().orientation==2;
        secondary.clear();
        engine=null;
        quiet=false;
        buildScreen();
        showCurrent();
    }

    private void buildScreen() {
        LinearLayout root=page();
        root.setBackgroundColor(background);
        root.setOrientation(landscape?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        header=column();
        tools=column();
        title=label("",15,TEXT);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setOnClickListener(v->navigate(DraftListActivity.class));
        progress=label("",13,MUTED);
        progress.setGravity(Gravity.CENTER);
        progress.setOnClickListener(v->statistics());
        play=button(null,"开始",this::togglePlay);
        style(play,CORAL,BG);
        play.setTextSize(18);
        LinearLayout speedBar=row();
        speedBar.setBackground(shape(SURFACE,16));
        Button slower=button(speedBar,"−",()->changeSpeed(-1));
        slower.setContentDescription("减速");
        speedValue=label("",15,MINT);
        speedValue.setGravity(Gravity.CENTER);
        speedValue.setOnClickListener(v->navigate(SettingsActivity.class));
        speedBar.addView(speedValue,dp(54),dp(48));
        button(speedBar,"＋",()->changeSpeed(1)).setContentDescription("加速");

        FrameLayout stage=readingStage();
        if (landscape) {
            int width=Math.max(119,Math.min(174,getResources().getConfiguration().screenWidthDp/5));
            panel(root,header,width);
            root.addView(stage,new LinearLayout.LayoutParams(0,-1,1));
            panel(root,tools,width);
            LinearLayout identity=column();
            TextView logo=label("句中",21,CORAL);
            logo.setLetterSpacing(.1f);
            identity.addView(logo);
            identity.addView(title,-1,dp(42));
            header.addView(identity);
            secondary.add(identity);
            header.addView(play,-1,dp(52));
            gap(header,12);
            header.addView(speedBar);
            header.addView(progress,-1,dp(46));
            LinearLayout files=row();
            button(files,"稿件",()->navigate(DraftListActivity.class)).setTextColor(MINT);
            button(files,"编辑",()->navigate(EditorActivity.class));
            header.addView(files);
            secondary.add(files);

            LinearLayout options=column();
            options.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView size=label(getString(R.string.font_size_value,fontSize),14,MUTED);
            options.addView(size);
            LinearLayout fonts=row();
            fonts.setBackground(shape(SURFACE,16));
            button(fonts,"小",()->{adjustFont(-2);size.setText(getString(R.string.font_size_value,fontSize));});
            button(fonts,"大",()->{adjustFont(2);size.setText(getString(R.string.font_size_value,fontSize));}).setTextSize(19);
            gap(options,8);
            options.addView(fonts);
            gap(options,10);
            button(options,"回到开头",()->jump(0));
            button(options,"分段",this::sections);
            button(options,"竖屏",this::rotateScreen);
            button(options,"设置",()->navigate(SettingsActivity.class)).setTextColor(MINT);
            tools.addView(options);
            secondary.add(options);
        } else {
            LinearLayout top=row();
            top.setPadding(dp(18),0,dp(12),0);
            TextView logo=label("句中",20,CORAL);
            logo.setLetterSpacing(.06f);
            top.addView(logo,dp(60),-2);
            top.addView(title,flex(54));
            button(top,"稿件",()->navigate(DraftListActivity.class)).setLayoutParams(new LinearLayout.LayoutParams(dp(56),dp(48)));
            button(top,"编辑",()->navigate(EditorActivity.class)).setLayoutParams(new LinearLayout.LayoutParams(dp(56),dp(48)));
            header.addView(top);
            secondary.add(top);
            root.addView(header);
            root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
            tools.setBackground(shape(PANEL,22));
            tools.setPadding(dp(14),0,dp(14),dp(4));
            tools.addView(progress,-1,dp(40));
            LinearLayout transport=row();
            transport.addView(play,flex(54));
            transport.addView(new View(this),dp(14),1);
            transport.addView(speedBar,flex(54));
            tools.addView(transport);
            LinearLayout actions=row();
            button(actions,"回开头",()->jump(0));
            button(actions,"分段",this::sections);
            button(actions,"横屏",this::rotateScreen);
            button(actions,"设置",()->navigate(SettingsActivity.class));
            tools.addView(actions);
            secondary.add(actions);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
            p.setMargins(dp(12),0,dp(12),dp(8));
            root.addView(tools,p);
        }
        for (LinearLayout panel:new LinearLayout[]{header,tools}) panel.setOnClickListener(v->{
            if (playing||counting) setQuiet(!quiet);
        });
    }
    private void gap(LinearLayout box,int height) {box.addView(new View(this),1,dp(height));}
    private void panel(LinearLayout root,LinearLayout contents,int width) {
        ScrollView panel=new ScrollView(this);
        panel.setVerticalScrollBarEnabled(false);
        panel.setFillViewport(true);
        contents.setGravity(Gravity.CENTER_VERTICAL);
        contents.setPadding(dp(10),dp(8),dp(10),dp(8));
        contents.setBackground(shape(PANEL,20));
        panel.addView(contents);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(width),-1);
        p.setMargins(dp(6),dp(8),dp(6),dp(8));
        root.addView(panel,p);
    }
    private void setQuiet(boolean hide) {
        quiet=hide && focus;
        for (View v:secondary) {
            v.animate().cancel();
            if (!quiet) v.setVisibility(View.VISIBLE);
            v.animate().alpha(quiet?0:1).setDuration(180).withEndAction(()->{
                if (quiet) v.setVisibility(View.INVISIBLE);
            }).start();
        }
        if (landscape) tools.setBackground(quiet?null:shape(PANEL,20));
    }

    private FrameLayout readingStage() {
        FrameLayout stage=new FrameLayout(this);
        guide=new View(this) {
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path arrow=new Path();
            @Override protected void onDraw(Canvas c) {
                paint.setColor(MINT);
                float cy=getHeight()/2f;
                arrow.reset();
                arrow.moveTo(dp(3),cy-dp(4));
                arrow.lineTo(dp(9),cy);
                arrow.lineTo(dp(3),cy+dp(4));
                arrow.close();
                c.drawPath(arrow,paint);
                if (marker==1) {
                    c.save();
                    c.scale(-1,1,getWidth()/2f,cy);
                    c.drawPath(arrow,paint);
                    c.restore();
                }
            }
        };
        if (marker==0) {
            GradientDrawable band=shape(0x106bccad,14);
            band.setStroke(dp(1),0x246bccad);
            guide.setBackground(band);
        }
        if (marker==2) guide.setVisibility(View.GONE);
        stage.addView(guide,new FrameLayout.LayoutParams(-1,dp(64)));
        scroll=new ScrollView(this) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                // Pause immediately, while allowing the same gesture to scroll the script.
                if (event.getActionMasked()==MotionEvent.ACTION_DOWN && (playing || counting)) performClick();
                return super.onTouchEvent(event);
            }
            @Override public boolean performClick() {
                boolean handled=super.performClick();
                if (!playing && !counting) return handled;
                pause();
                return true;
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        reader=new ReaderView(this);
        reader.setLineSpacing(dp(prefs.getInt("spacing",12)),1.12f);
        scroll.addView(reader,new ScrollView.LayoutParams(-1,-2));
        stage.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        for (int gravity:new int[]{Gravity.TOP,Gravity.BOTTOM}) {
            View fade=new View(this);
            fade.setBackground(new GradientDrawable(gravity==Gravity.TOP?
                    GradientDrawable.Orientation.TOP_BOTTOM:GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{background,background&0xffffff}));
            stage.addView(fade,new FrameLayout.LayoutParams(-1,dp(26),gravity));
        }
        count=label("",76,CORAL);
        count.setGravity(Gravity.CENTER);
        count.setBackgroundColor(0xd90e1114);
        count.setVisibility(View.GONE);
        stage.addView(count,new FrameLayout.LayoutParams(-1,-1));
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->{
            if (restoring || engine==null) return;
            if (!playing) {
                engine.seek(y);
                lastSecond=-1;
                completed=false;
                play.setText(y>0?"继续":"开始");
            }
            captureAnchor();
            updateProgress();
        });
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if (r-l!=or-ol || b-t!=ob-ot) applyReadingLayout();
        });
        return stage;
    }

    private void showCurrent() {
        completed=false;
        restoring=true;
        subLine=0;
        remoteIndex=-1;
        resumeAnchor=-1;
        session=0;
        script=new Script(current.text,natural);
        title.setText(current.title);
        reader.setText(script.display);
        reader.setTextSize(fontSize);
        reader.setScaleX(mirrored?-1:1);
        speedLabel();
        play.setText(current.anchor>0?"继续":"开始");
        scroll.post(this::applyReadingLayout);
    }
    private void applyReadingLayout() {
        if (scroll.getWidth()==0 || scroll.getHeight()==0) return;
        restoring=true;
        int h=scroll.getHeight(), line=reader.getLineHeight();
        int offset=Math.max(0,Math.min(h-line,h*guideY/100-line/2));
        int margin=Math.max(dp(12),Math.min(dp(prefs.getInt("pageMargin",24)),scroll.getWidth()/4));
        // Android omits the extra line spacing below the last rendered line.
        int lastHeight=reader.getPaint().getFontMetricsInt(null);
        reader.setPadding(margin,offset,margin,Math.max(0,h-offset-lastHeight));
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)guide.getLayoutParams();
        p.leftMargin=p.rightMargin=dp(5);
        p.topMargin=offset-dp(4);
        p.height=line+dp(8);
        guide.setLayoutParams(p);
        // Wait for the new line breaks before mapping the saved source offset.
        reader.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                reader.getViewTreeObserver().removeOnPreDrawListener(this);
                if (reader.getLayout()!=null) restoreAnchor();
                return true;
            }
        });
        reader.invalidate();
    }
    private void rebuild() {
        engine=new TeleprompterEngine(reader.getLayout(),script,
                getResources().getDisplayMetrics().density*24f*speed/5f,perMinute?rate:0,natural);
        lastSecond=-1;
    }
    private void restoreAnchor() {
        rebuild();
        boolean atEnd=!current.text.isEmpty() && current.anchor==current.text.length();
        int line=reader.getLayout().getLineForOffset(script.visible(current.anchor));
        int y=engine.top[line];
        if (resumeAnchor==current.anchor) y+=Math.round(subLine*(engine.top[line+1]-y));
        scroll.scrollTo(0,y);
        engine.seek(scroll.getScrollY());
        restoring=false;
        captureAnchor();
        if (atEnd) {
            completed=true;
            engine.elapsed=engine.duration();
            current.anchor=current.text.length();
            play.setText("重新开始");
        }
        updateProgress();
    }
    private void captureAnchor() {
        if (restoring || engine==null || reader.getLayout()==null) return;
        int y=scroll.getScrollY();
        Layout l=reader.getLayout();
        int line=l.getLineForVertical(y);
        if (line>=engine.top.length-1) return;
        current.anchor=script.raw(l.getLineStart(line));
        resumeAnchor=current.anchor;
        int height=engine.top[line+1]-engine.top[line];
        subLine=height>0?(y-engine.top[line])/(float)height:0;
        activeLine=Math.min(l.getLineCount()-1,line+(subLine>=.5f?1:0));
        reader.highlight(activeLine);
    }
    private void adjustFont(int delta) {
        pause();
        fontSize=Math.max(16,Math.min(64,fontSize+delta));
        reader.setTextSize(fontSize);
        applyReadingLayout();
        save();
    }
    private void speedLabel() {
        speedValue.setText(perMinute?String.valueOf(rate):String.format(Locale.CHINA,"%.1f×",speed/5f));
        speedValue.setContentDescription(perMinute?rate+" 字每分钟":"播放速度 "+speedValue.getText());
    }
    private void changeSpeed(int delta) {
        speed=Math.max(1,Math.min(10,speed+(perMinute?0:delta)));
        if (perMinute) rate=Math.max(30,Math.min(600,rate+delta*10));
        speedLabel();
        if (engine!=null && !restoring) {
            rebuild();
            engine.seek(scroll.getScrollY());
            updateProgress();
        }
        prefs.edit().putInt("speed",speed).putInt("rate",rate).apply();
    }
    private void updateProgress() {
        if (engine==null) return;
        int second=(int)Math.ceil((engine.duration()-engine.elapsed)/1000);
        if (lastSecond==second) return;
        lastSecond=second;
        progress.setText(completed?"已读完":current.text.isEmpty()?"请编辑台词":"剩余 "+clock(second*1000.0));
    }
    private void statistics() {
        if (engine==null) return;
        pause();
        new android.app.AlertDialog.Builder(this).setTitle("讲述时长")
                .setMessage(script.words+" 字\n\n预计总时长    "+clock(engine.duration())+
                        "\n已播放时长    "+clock(session)+"\n预计剩余        "+clock(engine.duration()-engine.elapsed))
                .setPositiveButton("关闭",null).show();
    }
    private void togglePlay() {
        if (playing||counting) {pause();return;}
        if (current.text.trim().isEmpty()) {navigate(EditorActivity.class);return;}
        if (engine==null||restoring) return;
        if (completed||engine.elapsed>=engine.duration()) jump(0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setQuiet(true);
        counting=true;
        scroll.setClickable(true);
        scroll.setContentDescription(getString(R.string.pause_reading));
        countdownEnd=SystemClock.uptimeMillis()+countdown*1000L;
        play.setText("取消");
        handler.post(countdownTick);
    }
    private final Runnable countdownTick=new Runnable() {
        public void run() {
            if (!counting) return;
            long left=countdownEnd-SystemClock.uptimeMillis();
            if (left>0) {
                count.setText(String.valueOf((left+999)/1000));
                count.setVisibility(View.VISIBLE);
                handler.postDelayed(this,Math.min(1000,left));
                return;
            }
            count.setVisibility(View.GONE);
            counting=false;
            playing=true;
            play.setText("暂停");
            lastFrame=0;
            Choreographer.getInstance().postFrameCallback(frame);
        }
    };
    private final Choreographer.FrameCallback frame=new Choreographer.FrameCallback() {
        public void doFrame(long nanos) {
            if (!playing) return;
            if (lastFrame!=0 && !restoring) {
                double ms=Math.min(100,(nanos-lastFrame)/1000000.0);
                session+=ms;
                scroll.scrollTo(0,engine.advance(ms));
                updateProgress();
                if (engine.elapsed>=engine.duration()) {
                    completed=true;
                    lastSecond=-1;
                    pause();
                    play.setText("重新开始");
                    updateProgress();
                    return;
                }
            }
            lastFrame=nanos;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };
    private void pause() {
        playing=counting=false;
        scroll.setClickable(false);
        scroll.setContentDescription(null);
        handler.removeCallbacks(countdownTick);
        Choreographer.getInstance().removeFrameCallback(frame);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        count.setVisibility(View.GONE);
        setQuiet(false);
        play.setText(completed?"重新开始":scroll.getScrollY()>0?"继续":"开始");
        save();
    }

    private void jump(int index) {
        if (restoring||engine==null) return;
        pause();
        completed=false;
        if (index==0) {session=0;remoteIndex=-1;}
        int line=reader.getLayout().getLineForOffset(index);
        int y=engine.top[line];
        scroll.scrollTo(0,y);
        engine.seek(y);
        lastSecond=-1;
        captureAnchor();
        updateProgress();
        play.setText(index==0?"开始":"继续");
        save();
    }
    private void sections() {
        pause();
        boolean chapters=!script.chapters.isEmpty();
        ArrayList<Integer> starts=chapters?script.chapters:script.paragraphs;
        if (starts.isEmpty()) {toast("请先编辑台词");return;}
        String[] list=new String[starts.size()];
        for (int i=0;i<list.length;i++) {
            int start=starts.get(i);
            int end=Math.min(start+24,i+1<list.length?starts.get(i+1):script.display.length());
            String text=chapters?script.names.get(i):script.display.subSequence(start,end).toString().trim();
            list[i]=(i+1)+"    "+text;
        }
        menu(chapters?"选择章节":"选择段落",list,i->jump(starts.get(i)));
    }
    private int remoteIndex=-1;
    private void skip(boolean bySentence,int direction) {
        ArrayList<Integer> points=bySentence?script.sentences:script.paragraphs;
        int here=reader.getLayout().getLineStart(activeLine);
        if (remoteIndex>=0 && remoteIndex<=script.display.length() && reader.getLayout().getLineForOffset(remoteIndex)==activeLine) here=remoteIndex;
        int i=Collections.binarySearch(points,here);
        if (i<0) i=direction>0?-i-1:-i-2;
        else i+=direction;
        if (i>=0 && i<points.size()) {
            remoteIndex=points.get(i);
            jump(remoteIndex);
        } else if (direction<0) jump(0);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int action=RemoteController.find(prefs,event.getKeyCode());
        if (action<0||engine==null||restoring) return super.dispatchKeyEvent(event);
        if (event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0) {
            switch(action) {
                case 0: togglePlay(); break;
                case 1: changeSpeed(1); break;
                case 2: changeSpeed(-1); break;
                case 3: case 4: case 5: case 6: skip(action<5,action%2==1?-1:1);break;
                case 7: jump(0);break;
            }
        }
        return true;
    }
    private void rotateScreen() {
        pause();
        if (Build.VERSION.SDK_INT>=36 && getResources().getConfiguration().smallestScreenWidthDp>=600) {
            toast("请打开系统自动旋转，再转动平板");
            return;
        }
        setRequestedOrientation(landscape?ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }
    private void save() {
        if (completed) current.anchor=current.text.length();
        store.position(current);
        prefs.edit().putInt("fontSize",fontSize).putInt("countdown",countdown)
                .putBoolean("mirrored",mirrored).apply();
    }
    @Override protected void onPause() {
        if (scroll!=null) pause();
        super.onPause();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        Choreographer.getInstance().removeFrameCallback(frame);
        super.onDestroy();
    }
}
