package com.example.teleprompter;

import android.content.Context;
import android.graphics.*;
import android.text.Layout;
import android.widget.TextView;

final class ReaderView extends TextView {
    private final Paint shade=new Paint();
    private int current=-1;

    public ReaderView(Context context) {
        super(context);
        boolean black=context.getSharedPreferences("teleprompter",0).getBoolean("black",false);
        shade.setColor(black ? Color.BLACK : Screen.BG);
        setTextColor(black ? Color.WHITE : Screen.TEXT);
        setIncludeFontPadding(false);
        if (android.os.Build.VERSION.SDK_INT>=29)
            setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        setGravity(android.view.Gravity.CENTER_HORIZONTAL);
    }

    void highlight(int line) {
        if (current!=line) {
            current=line;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Layout l=getLayout();
        if (l==null || current<0 || current>=l.getLineCount()) return;
        int y=getPaddingTop();
        shade.setAlpha(139);
        canvas.drawRect(0,0,getWidth(),y+l.getLineTop(current),shade);
        shade.setAlpha(50);
        canvas.drawRect(0,y+l.getLineBottom(current),getWidth(),getHeight(),shade);
    }
}
