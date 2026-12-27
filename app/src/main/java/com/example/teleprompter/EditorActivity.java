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
    private EditorRecovery recovery;
    private boolean recoveryPending, unsaved;
    private final Runnable autosave=this::save;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        draft=store.current();
        recovery=new EditorRecovery(this,draft.id);
        LinearLayout root=page();
        LinearLayout bar=bar(root,"编辑稿件");
        button(bar,"完成",this::finish).setLayoutParams(new LinearLayout.LayoutParams(dp(68),dp(48)));
        int pad=Math.max(dp(18),(getResources().getDisplayMetrics().widthPixels-dp(700))/2);
        LinearLayout container=column();
        container.setPadding(pad,0,pad,0);
        root.addView(container,new LinearLayout.LayoutParams(-1,0,1));
        title=new EditText(this);
        title.setSingleLine();
        title.setHint("稿件名称");
        title.setText(draft.title);
        title.setTextSize(20);
        container.addView(title);
        editor=new EditText(this);
        editor.setId(android.R.id.edit);
        editor.setGravity(Gravity.TOP);
        editor.setHint("输入或粘贴台词");
        editor.setText(draft.text);
        editor.setBackground(null);
        editor.setSaveEnabled(false); // Large text is kept in a separate recovery file, not the Binder state.
        title.setSaveEnabled(false);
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
        Object retained=getLastNonConfigurationInstance();
        if (retained instanceof String[]) {
            String[] values=(String[])retained;
            if (values.length==3 && draft.id.equals(values[0])) {
                title.setText(values[1]); editor.setText(values[2]);
            }
        } else if (recovery.exists()) {
            try {
                String[] values=recovery.read();
                if (values[0].equals(draft.title) && values[1].equals(draft.text)) recovery.delete();
                else {
                    recoveryPending=true;
                    new AlertDialog.Builder(this).setTitle("发现未保存的编辑")
                        .setMessage("上次编辑尚未确认保存。恢复后可继续编辑并重试保存；也可保留当前已保存稿件。")
                        .setCancelable(false)
                        .setPositiveButton("恢复编辑",(d,i)->{
                            recoveryPending=false;
                            title.setFilters(new android.text.InputFilter[0]);
                            editor.setFilters(new android.text.InputFilter[0]);
                            title.setText(values[0]); editor.setText(values[1]);
                            installFilters(); save();
                        })
                        .setNegativeButton("保留已保存稿件",(d,i)->{ recovery.delete(); recoveryPending=false; save(); }).show();
                }
            } catch (Exception e) {
                recoveryPending=true;
                new AlertDialog.Builder(this).setTitle("无法读取未保存的编辑")
                    .setMessage("恢复文件仍保留在本机。请释放空间或备份应用数据后重新打开，避免覆盖恢复文件。")
                    .setCancelable(false).setPositiveButton("关闭",(d,i)->super.finish()).show();
            }
        }
        installFilters();
        int offset=state==null?draft.anchor:state.getInt("cursor",draft.anchor);
        editor.setSelection(Math.max(0,Math.min(offset,editor.length())));
        if (!recoveryPending) save();
    }
    private void installFilters() {
        title.setFilters(new android.text.InputFilter[]{(src,start,end,dest,first,last)->filter(src,start,end,dest,first,last,true)});
        editor.setFilters(new android.text.InputFilter[]{(src,start,end,dest,first,last)->filter(src,start,end,dest,first,last,false)});
    }
    private CharSequence filter(CharSequence src,int start,int end,android.text.Spanned dest,int first,int last,boolean isTitle) {
        String next=dest.subSequence(0,first).toString()+src.subSequence(start,end)+dest.subSequence(last,dest.length());
        String oldTitle=title.getText().toString(), oldText=editor.getText().toString();
        if (!EditPolicy.allows(oldTitle,oldText,isTitle?next:oldTitle,isTitle?oldText:next,isTitle)) {
            toast("标题和正文合计不能超过 40 万字，修改未插入；请先缩短内容。");
            // TextView.setText filters against an empty destination; preserve the
            // previous complete value in that case as well as for normal edits.
            if (dest.length()==0 && first==0 && last==0) return isTitle?oldTitle:oldText;
            return dest.subSequence(first,last);
        }
        return null;
    }
    private void schedule() {
        editor.removeCallbacks(autosave);
        editor.postDelayed(autosave,400);
    }
    private boolean save() {
        editor.removeCallbacks(autosave);
        if (recoveryPending) return false;
        String name=EditPolicy.normalized(title.getText().toString());
        String text=editor.getText().toString();
        if (name.length()+text.length()>400000) {
            try { recovery.write(title.getText().toString(),text); } catch (Exception ignored) { }
            count.setText("标题和正文过长，未保存。请缩短或复制内容后再离开。");
            unsaved=true;
            return false;
        }
        if (!name.equals(draft.title)||!text.equals(draft.text)) {
            boolean recoveredCopy=true;
            try { recovery.write(title.getText().toString(),text); }
            catch (Exception e) { recoveredCopy=false; }
            Draft next=draft.copy();
            next.title=name;
            next.revise(text);
            try { store.put(next); }
            catch (RuntimeException e) {
                count.setText(recoveredCopy ? "保存失败，已保留恢复副本。请释放空间后重试。" :
                        "保存和恢复副本均失败，编辑仍在此处。请长按复制内容并释放空间。");
                unsaved=true;
                return false;
            }
            draft.adopt(next);
        }
        recovery.delete();
        Script s=new Script(text,prefs.getBoolean("natural",false));
        int rate=prefs.getInt("rate",200);
        count.setText(getString(R.string.editor_saved,s.words,rate,clock(s.total(rate))));
        unsaved=false;
        return true;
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
        if (!save()) { toast("请先解决保存失败或缩短稿件"); return; }
        final boolean canUndo;
        try { canUndo=store.canUndo(draft); }
        catch (RuntimeException e) { toast("无法读取撤销信息，请检查存储空间后重试"); return; }
        menu("稿件操作",canUndo?new String[]{"清空正文","撤销清空"}:new String[]{"清空正文"},i->
            confirm(i==0?"清空正文？":"恢复清空前的正文？",i==0?"可以在更多中撤销最近一次清空。":"已有新内容会另存一份。",()->{
                try {
                    if (i==0) store.clear(draft); else store.undo(draft);
                    editor.setText(draft.text);
                    save();
                } catch (RuntimeException e) {
                    count.setText("操作未完成，原稿和撤销内容已保留。请检查空间和稿件长度。");
                }
            }));
    }
    @Override public void finish() {
        if (editor!=null && !save()) { toast("稿件尚未保存，请处理提示后重试"); return; }
        super.finish();
    }
    @Override public void onBackPressed() { finish(); }
    @Override public Object onRetainNonConfigurationInstance() {
        if (recoveryPending) return null;
        return new String[]{draft.id,title.getText().toString(),editor.getText().toString()};
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        save();
        state.putInt("cursor",editor.getSelectionStart());
        super.onSaveInstanceState(state);
    }
    @Override protected void onPause() { save(); super.onPause(); }
    @Override protected void onResume() {
        super.onResume();
        if (unsaved) toast("稿件尚未保存，请查看提示并重试");
    }
}
