package com.example.teleprompter;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

abstract class Screen extends Activity {
    static final int BG=0xff0e1114, PANEL=0xff171b1f, TEXT=0xfff5edde, MINT=0xff6bccad,
            CORAL=0xfff0856f, MUTED=0xffa1b0af, SURFACE=0xff20282b;
    SharedPreferences prefs;
    DraftRepository store;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences("teleprompter",0);
        store=new DraftRepository(this);
    }
    @Override protected void onDestroy() {
        store.close();
        super.onDestroy();
    }
    void open(Class<?> page) { startActivity(new Intent(this,page)); }
    int dp(int v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }

    LinearLayout page() {
        LinearLayout root=column();
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if (Build.VERSION.SDK_INT>=30) {
                android.graphics.Insets b=insets.getInsets(WindowInsets.Type.systemBars() |
                        WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                int side=Math.max(b.left,b.right);
                v.setPadding(side,b.top,side,b.bottom);
            } else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        return root;
    }

    LinearLayout bar(LinearLayout root,String title) {
        LinearLayout bar=row();
        bar.setPadding(dp(8),0,dp(8),0);
        button(bar,"‹ 返回",this::finish).setLayoutParams(new LinearLayout.LayoutParams(dp(68),dp(50)));
        TextView heading=label(title,18,TEXT);
        heading.setGravity(Gravity.CENTER);
        bar.addView(heading,flex(50));
        root.addView(bar);
        return bar;
    }
    LinearLayout body(LinearLayout root) {
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=column();
        int pad=Math.max(dp(20),(getResources().getDisplayMetrics().widthPixels-dp(620))/2);
        content.setPadding(pad,dp(8),pad,dp(32));
        scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        return content;
    }
    LinearLayout column() {
        LinearLayout col=new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }
    LinearLayout row() {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }
    LinearLayout.LayoutParams flex(int height) { return new LinearLayout.LayoutParams(0,dp(height),1); }
    GradientDrawable shape(int color,int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    TextView label(String text,int size,int color) {
        TextView t=new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }
    Button button(LinearLayout parent,String title,Runnable click) {
        Button b=new Button(this);
        b.setText(title);
        b.setTextColor(MUTED);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(2),0,dp(2),0);
        b.setStateListAnimator(null);
        style(b,0,MUTED);
        b.setOnClickListener(v->click.run());
        if (parent!=null) parent.addView(b,parent.getOrientation()==LinearLayout.HORIZONTAL ?
                flex(48) : new LinearLayout.LayoutParams(-1,dp(48)));
        return b;
    }
    void style(Button b,int bg,int fg) {
        b.setTextColor(fg);
        b.setBackgroundTintList(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),shape(bg,16),null));
    }
    void menu(String title,String[] options,java.util.function.IntConsumer action) {
        new AlertDialog.Builder(this).setTitle(title).setItems(options,(d,i)->action.accept(i))
                .setNegativeButton("取消",null).show();
    }
    void confirm(String title,String message,Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("取消",null)
                .setPositiveButton("确定",(d,i)->yes.run()).show();
    }
    void section(LinearLayout parent,String title) {
        TextView heading=label(title,14,MINT);
        heading.setPadding(dp(4),dp(22),0,dp(8));
        parent.addView(heading);
    }
    void watch(EditText field,Runnable onChange) {
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) {}
            public void afterTextChanged(Editable s) { onChange.run(); }
        });
    }
    static String clock(double ms) {
        long sec=(long)Math.ceil(ms/1000);
        return String.format(Locale.CHINA,"%02d:%02d",sec/60,sec%60);
    }
}
