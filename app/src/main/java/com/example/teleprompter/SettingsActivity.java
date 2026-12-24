package com.example.teleprompter;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

public class SettingsActivity extends Screen {
    private LinearLayout box;
    private Script script;
    private TextView estimate;
    private Button pace, delay;
    private int rate;
    private boolean perMinute;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=page();
        bar(root,"设置").addView(new View(this),dp(68),0);
        box=body(root);
        rate=prefs.getInt("rate",200);
        perMinute=prefs.getBoolean("perMinute",false);
        section(box,"提词节奏");
        pace=item("",this::choosePace);
        item("按目标时长设置语速",this::target);
        toggle("自然停顿", "natural",false,this::update);
        estimate=label("",13,MUTED);
        box.addView(estimate);
        delay=item("",()->menu("开始倒计时",new String[]{"关闭","3 秒","5 秒","10 秒","自定义"},i->{
            if (i==4) number("倒计时秒数",3,0,120,this::saveCountdown);
            else saveCountdown(new int[]{0,3,5,10}[i]);
        }));
        saveCountdown(prefs.getInt("countdown",3));
        update();

        section(box,"阅读");
        toggle("播放时自动淡出次要按钮","focus",true,null);
        toggle("镜像文字","mirrored",false,null);
        toggle("纯黑高对比度","black",false,null);
        String[] guides={"阅读带","双侧箭头","关闭"};
        int selected=prefs.getInt("marker",prefs.getBoolean("guide",true)?0:2);
        Button marker=item(getString(R.string.marker_value,guides[selected]),null);
        marker.setOnClickListener(v->menu("位置标记",guides,i->{
            prefs.edit().putInt("marker",i).apply();
            marker.setText(getString(R.string.marker_value,guides[i]));
        }));
        slider("阅读位置","guideY",50,15,85,"%",new String[]{"靠上","居中","靠下"},new int[]{25,50,75});
        slider("字号","fontSize",28,16,64,"",new String[]{"小","中","大"},new int[]{22,28,38});
        slider("额外行距","spacing",12,0,36,"",null,null);
        slider("左右留白","pageMargin",24,0,160,"",new String[]{"窄行","适中","宽行"},new int[]{112,48,12});
        section(box,"外接键盘与翻页笔");
        item("自定义按键",this::remote);
    }
    private Button item(String label,Runnable action) {
        Button b=button(box,label,action);
        b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        b.setTextColor(TEXT);
        b.setPadding(dp(4),0,dp(4),0);
        return b;
    }
    private void toggle(String name,String key,boolean initial,Runnable callback) {
        Switch sw=new Switch(this);
        sw.setText(name);
        sw.setTextSize(15);
        sw.setTextColor(TEXT);
        sw.setChecked(prefs.getBoolean(key,initial));
        box.addView(sw,-1,dp(50));
        sw.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean(key,on).apply();
            if (callback!=null) callback.run();
        });
    }
    private void slider(String title,String key,int value,int min,int max,String unit,String[] presets,int[] values) {
        TextView caption=label("",15,TEXT);
        caption.setPadding(0,dp(14),0,0);
        box.addView(caption);
        SeekBar seek=new SeekBar(this);
        seek.setMax(max-min);
        seek.setContentDescription(title);
        seek.setProgress(prefs.getInt(key,value)-min);
        caption.setText(getString(R.string.slider_value,title,min+seek.getProgress(),unit));
        box.addView(seek,-1,dp(44));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar,int p,boolean user) {
                caption.setText(getString(R.string.slider_value,title,min+p,unit));
                prefs.edit().putInt(key,min+p).apply();
            }
        });
        if (presets!=null) {
            LinearLayout buttons=row();
            box.addView(buttons);
            for (int i=0;i<presets.length;i++) {
                int n=values[i];
                button(buttons,presets[i],()->seek.setProgress(n-min));
            }
        }
    }
    private void number(String title,int initial,int lo,int hi,IntConsumer accept) {
        EditText input=new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(initial));
        input.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(input)
                .setNegativeButton("取消",null).setPositiveButton("确定",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            int n=-1;
            try { n=Integer.parseInt(input.getText().toString()); } catch (NumberFormatException ignored) {}
            if (n<lo||n>hi) {input.setError("请输入 "+lo+" 至 "+hi);return;}
            dialog.dismiss();
            accept.accept(n);
        });
    }
    private void saveCountdown(int seconds) {
        prefs.edit().putInt("countdown",seconds).apply();
        delay.setText(seconds==0?getString(R.string.countdown_disabled):getString(R.string.countdown_seconds,seconds));
    }
    private void update() {
        script=new Script(store.current().text,prefs.getBoolean("natural",false));
        pace.setText(perMinute?getString(R.string.pace_cpm,rate):getString(R.string.pace_fixed));
        estimate.setText(getString(R.string.estimate,script.words,rate,clock(script.total(rate))));
    }
    private void applyRate(int n) {
        perMinute=n!=0;
        if (perMinute) rate=n;
        prefs.edit().putBoolean("perMinute",perMinute).putInt("rate",rate).apply();
        update();
    }
    private void choosePace() {
        menu("滚动方式",new String[]{"固定倍率","舒缓    150 字/分钟","标准    200 字/分钟","流畅    250 字/分钟",
                "快速    300 字/分钟","自定义语速"},i->{
            if (i==5) number("每分钟字数",rate,30,600,this::applyRate);
            else applyRate(new int[]{0,150,200,250,300}[i]);
        });
    }
    private void target() {
        if (script.words==0) {toast("请先添加台词");return;}
        number("目标时长（秒）",300,1,86400,s->{
            double available=s-script.delay/1000.0;
            int suggested=(int)Math.round(60.0*script.words/available);
            if (available<=0||suggested<30||suggested>600) {toast("时长不适用，请调整停顿或目标时长");return;}
            confirm("应用建议语速？",script.words+" 字，含停顿约 "+clock(script.total(suggested))+
                    "，建议每分钟 "+suggested+" 字。",()->applyRate(suggested));
        });
    }
    private void remote() {
        String[] options=new String[RemoteController.actions.length+1];
        for (int i=0;i<options.length-1;i++) options[i]=RemoteController.actions[i]+"    "+
                KeyEvent.keyCodeToString(RemoteController.key(prefs,i)).replace("KEYCODE_","");
        options[options.length-1]="恢复默认按键";
        menu("选择要更改的操作",options,i->{
            if (i==options.length-1) {
                for (int n=0;n<i;n++) prefs.edit().remove("remote"+n).apply();
                remote();return;
            }
            new AlertDialog.Builder(this).setTitle(RemoteController.actions[i])
                    .setMessage("请按下键盘或翻页笔上的按键。已占用的按键会互换。")
                    .setNegativeButton("取消",null).setOnKeyListener((dialog,code,event)->{
                        if (code==KeyEvent.KEYCODE_BACK || code==KeyEvent.KEYCODE_UNKNOWN) return false;
                        if (event.getAction()==KeyEvent.ACTION_UP) {
                            RemoteController.assign(prefs,i,code);
                            dialog.dismiss();
                            remote();
                        }
                        return true;
                    }).show();
        });
    }
}
