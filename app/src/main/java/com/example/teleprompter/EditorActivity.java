package com.example.teleprompter;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;

public class EditorActivity extends Screen {
    private Draft draft;
    private EditText title, editor;
    private TextView count;
    private final Runnable autosave=this::save;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        draft=store.current();
        LinearLayout root=page();
        LinearLayout bar=bar(root,"编辑稿件");
        button(bar,"完成",this::finish).setLayoutParams(new LinearLayout.LayoutParams(dp(68),dp(48)));
        int pad=Math.max(dp(18),(getResources().getDisplayMetrics().widthPixels-dp(700))/2);
        LinearLayout container=column();
        container.setPadding(pad,0,pad,0);
        root.addView(container,new LinearLayout.LayoutParams(-1,0,1));
        title=new EditText(this);
        title.setSingleLine();
        title.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Math.max(256,draft.title.length()))});
        title.setHint("稿件名称");
        title.setText(draft.title);
        title.setTextSize(20);
        container.addView(title);
        editor=new EditText(this);
        editor.setId(android.R.id.edit);
        editor.setGravity(Gravity.TOP);
        editor.setHint("输入或粘贴台词");
        editor.setText(draft.text);
        editor.setFilters(new android.text.InputFilter[]{(src,start,end,dest,first,last)->{
            if (dest.length()-(last-first)+end-start>Math.max(399744,draft.text.length())) {
                toast("内容过长，请分成几篇稿件再粘贴");
                return dest.subSequence(first,last);
            }
            return null;
        }});
        editor.setBackground(null);
        editor.setSaveEnabled(false); // Large scripts are already persisted by the editor.
        editor.setTextColor(TEXT);
        editor.setLineSpacing(dp(6),1.05f);
        editor.setPadding(dp(4),dp(10),dp(4),dp(10));
        container.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
        count=label("",12,MUTED);
        container.addView(count);
        LinearLayout actions=row();
        container.addView(actions);
        button(actions,"重点",this::emphasize).setTextColor(CORAL);
        button(actions,"停顿",()->insert("停顿秒数","2",true));
        button(actions,"提示",()->insert("动作提示","切换PPT",false));
        button(actions,"章节",()->insert("章节名称","",false)).setTextColor(MINT);
        button(actions,"更多",this::more);
        // Leave space for editing when a landscape keyboard takes most of the screen.
        container.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            boolean compact=b-t<dp(196) && editor.hasFocus();
            title.setVisibility(compact?android.view.View.GONE:android.view.View.VISIBLE);
            count.setVisibility(compact?android.view.View.GONE:android.view.View.VISIBLE);
        });
        watch(title,this::schedule);
        watch(editor,this::schedule);
        int offset=state==null?draft.anchor:state.getInt("cursor",draft.anchor);
        editor.setSelection(Math.max(0,Math.min(offset,editor.length())));
        save();
    }
    private void schedule() {
        editor.removeCallbacks(autosave);
        editor.postDelayed(autosave,400);
    }
    private void save() {
        editor.removeCallbacks(autosave);
        String name=title.getText().toString().trim();
        if (name.isEmpty()) name="未命名稿件";
        String text=editor.getText().toString();
        if (name.length()+text.length()>400000) {
            count.setText("正文过长，未保存。请拆分为较短的稿件。");
            return;
        }
        if (!name.equals(draft.title)||!text.equals(draft.text)) {
            draft.title=name;
            draft.revise(text);
            store.put(draft);
        }
        Script s=new Script(text,prefs.getBoolean("natural",false));
        int rate=prefs.getInt("rate",200);
        count.setText(getString(R.string.editor_saved,s.words,rate,clock(s.total(rate))));
    }
    private void emphasize() {
        int a=editor.getSelectionStart(), b=editor.getSelectionEnd();
        if (a==b) {toast("先选中要强调的文字");return;}
        String s=editor.getText().toString();
        if (a>=2 && s.startsWith("**",a-2) && s.startsWith("**",b))
            editor.getText().replace(a-2,b+2,s.substring(a,b));
        else editor.getText().replace(a,b,"**"+s.substring(a,b)+"**");
    }
    private void insert(String heading,String initial,boolean seconds) {
        EditText field=new EditText(this);
        if (seconds) field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setSingleLine();
        field.setText(initial);
        field.selectAll();
        new AlertDialog.Builder(this).setTitle(heading).setView(field).setNegativeButton("取消",null)
                .setPositiveButton("插入",(d,i)->{
                    String v=field.getText().toString().trim();
                    if (v.isEmpty() || v.contains("]")) {toast("请填写有效内容");return;}
                    if (seconds && !v.matches("[1-9][0-9]{0,2}")) {toast("请输入 1 至 999 秒");return;}
                    String mark=seconds?"[停顿"+v+"秒]":heading.equals("章节名称")?"[章节："+v+"]":"[提示："+v+"]";
                    int p=Math.max(0,editor.getSelectionEnd());
                    editor.getText().insert(p,(p>0 && editor.getText().charAt(p-1)!='\n'?"\n":"")+mark+"\n");
                }).show();
    }
    private void more() {
        save();
        menu("稿件操作",store.canUndo(draft)?new String[]{"清空正文","撤销清空"}:new String[]{"清空正文"},i->
            confirm(i==0?"清空正文？":"恢复清空前的正文？",i==0?"可以在更多中撤销最近一次清空。":"已有新内容会另存一份。",()->{
                if (i==0) store.clear(draft); else store.undo(draft);
                editor.setText(draft.text);
                save();
            }));
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("cursor",editor.getSelectionStart());
        super.onSaveInstanceState(state);
    }
    @Override protected void onPause() { save(); super.onPause(); }
}
