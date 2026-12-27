package com.example.teleprompter;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class DraftListActivity extends Screen {
    private static final int IMPORT=1,EXPORT=2,BACKUP=3,RESTORE=4;
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private final String[] tabs={"全部","最近","收藏","回收站"};
    private final Button[] buttons=new Button[tabs.length];
    private final ArrayList<Draft> visible=new ArrayList<>();
    private ArrayList<Draft> drafts;
    private int tab;
    private String exportId;
    private EditText search;
    private BaseAdapter adapter;
    private TextView empty;
    private final Map<String,String> details=new HashMap<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state!=null) {
            tab=state.getInt("tab");
            exportId=state.getString("exportId");
        }
        LinearLayout root=page();
        LinearLayout bar=bar(root,"我的稿件");
        Button add=button(bar,"＋ 新建",()->{
            Draft d=new Draft("未命名稿件","");
            store.put(d);
            store.select(d);
            open(EditorActivity.class);
            finish();
        });
        add.setTextColor(MINT);
        add.setLayoutParams(new LinearLayout.LayoutParams(dp(72),dp(48)));
        LinearLayout content=column();
        int pad=Math.max(dp(14),(getResources().getDisplayMetrics().widthPixels-dp(680))/2);
        content.setPadding(pad,dp(6),pad,0);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        search=new EditText(this);
        search.setId(android.R.id.input);
        search.setHint("搜索标题或正文");
        search.setSingleLine();
        search.setTextSize(16);
        search.setPadding(dp(16),0,dp(16),0);
        search.setBackground(shape(SURFACE,14));
        content.addView(search,-1,dp(46));
        LinearLayout filters=row();
        content.addView(filters);
        for (int i=0;i<tabs.length;i++) {
            int n=i;
            buttons[i]=button(filters,tabs[i],()->{tab=n;filter();});
        }
        ListView list=new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(dp(8));
        content.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        empty=label("暂无稿件",15,MUTED);
        empty.setGravity(Gravity.CENTER);
        content.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        list.setEmptyView(empty);
        adapter=new BaseAdapter() {
            public int getCount(){return visible.size();}
            public Draft getItem(int i){return visible.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View old,ViewGroup parent){return card(getItem(i));}
        };
        list.setAdapter(adapter);
        button(content,"导入与备份",()->menu("本地文件",new String[]{"导入 TXT","备份全部稿件","从备份追加恢复"},i->{
            if (i==0) file(IMPORT,null);
            if (i==1) file(BACKUP,"句中稿件.json");
            if (i==2) confirm("追加恢复？","保留现有稿件，备份里的每篇稿件都将作为副本导入。",()->file(RESTORE,null));
        }));
        watch(search,this::filter);
        reload();
    }

    private void reload() {
        drafts=store.all();
        details.clear();
        filter();
    }
    private void filter() {
        for (int i=0;i<tabs.length;i++) buttons[i].setTextColor(i==tab?MINT:MUTED);
        visible.clear();
        String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        for (Draft d:drafts) {
            if ((tab==3)!=d.deleted || tab==2&&!d.favorite) continue;
            if (d.title.toLowerCase(Locale.ROOT).contains(query) || d.text.toLowerCase(Locale.ROOT).contains(query)) visible.add(d);
        }
        if (tab==1) visible.sort((a,b)->Long.compare(b.modified,a.modified));
        adapter.notifyDataSetChanged();
    }
    private View card(Draft d) {
        LinearLayout line=row();
        line.setBackground(shape(PANEL,15));
        LinearLayout info=column();
        info.setPadding(dp(16),dp(15),0,dp(15));
        TextView title=label((d.pinned?"置顶  ":"")+(d.favorite?"★  ":"")+d.title,17,TEXT);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);
        if (!details.containsKey(d.id)) {
            Script s=new Script(d.text,prefs.getBoolean("natural",false));
            int percent=(int)(100.0*d.anchor/Math.max(1,d.text.length()));
            details.put(d.id,s.words+" 字  ·  约 "+clock(s.total(prefs.getInt("rate",200)))+
                    "  ·  "+(percent==0?"未读":"已读 "+percent+"%")+"  ·  "+
                    android.text.format.DateUtils.getRelativeTimeSpanString(d.modified,System.currentTimeMillis(),60000));
        }
        TextView meta=label(details.get(d.id),12,MUTED);
        meta.setPadding(0,dp(6),0,0);
        info.addView(meta);
        info.setOnClickListener(v->{
            if (d.deleted) {options(d);return;}
            store.select(d);store.put(d);finish();
        });
        line.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        Button more=button(line,"•••",()->options(d));
        more.setContentDescription(d.title+"，更多操作");
        more.setLayoutParams(new LinearLayout.LayoutParams(dp(56),dp(56)));
        return line;
    }
    private void options(Draft d) {
        if (d.deleted) {
            menu(d.title,new String[]{"恢复稿件","导出 TXT"},i->{
                if (i==0) { d.deleted=false;store.put(d);reload(); } else export(d);
            });
            return;
        }
        menu(d.title,new String[]{d.favorite?"取消收藏":"收藏",d.pinned?"取消置顶":"置顶","重命名","复制一份","导出 TXT","移入回收站"},i->{
            switch(i) {
                case 0: d.favorite=!d.favorite; break;
                case 1: d.pinned=!d.pinned; break;
                case 2:
                    EditText name=new EditText(this);
                    name.setSingleLine();
                    name.setText(d.title);
                    AlertDialog rename=new AlertDialog.Builder(this).setTitle("重命名").setView(name).setNegativeButton("取消",null)
                        .setPositiveButton("保存",null).create();
                    rename.setOnShowListener(ignored->rename.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                            String s=name.getText().toString().trim();
                            if (s.isEmpty()) { name.setError("请输入标题"); return; }
                            if (s.length()>256 || s.length()+d.text.length()>400000) {
                                name.setError("标题不超过 256 字，标题和正文合计不超过 40 万字"); return;
                            }
                            Draft next=d.copy(); next.title=s;
                            try { store.put(next); d.adopt(next); reload(); rename.dismiss(); }
                            catch (RuntimeException e) { name.setError("保存失败，请检查存储空间后重试"); }
                        }));
                    rename.show();
                    return;
                case 3:
                    String copyTitle=d.title+"（副本）";
                    if (copyTitle.length()+d.text.length()>400000) { toast("稿件过长，请先缩短标题或正文再复制"); return; }
                    try { store.put(new Draft(copyTitle,d.text)); reload(); }
                    catch (RuntimeException e) { toast("复制失败，请检查存储空间后重试"); }
                    return;
                case 4: export(d);return;
                case 5: d.deleted=true; break;
            }
            store.put(d);
            reload();
        });
    }
    private void export(Draft d) {
        exportId=d.id;
        file(EXPORT,d.title+".txt");
    }
    private void file(int code,String name) {
        Intent intent=new Intent(name==null?Intent.ACTION_OPEN_DOCUMENT:Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(code<=EXPORT?"text/plain":name==null?"*/*":"application/json");
        if (name!=null) intent.putExtra(Intent.EXTRA_TITLE,name);
        try { startActivityForResult(intent,code); }
        catch (android.content.ActivityNotFoundException e) {toast("找不到系统文件选择器");}
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab",tab);
        out.putString("exportId",exportId);
    }
    private String readFile(Uri uri) throws IOException {
        try (InputStream in=getContentResolver().openInputStream(uri);
             Reader reader=new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)) {
            StringBuilder b=new StringBuilder();
            char[] chunk=new char[8192];
            int n;
            while ((n=reader.read(chunk))!=-1) {
                b.append(chunk,0,n);
                if (b.length()>16000000) throw new IOException("文件过大");
            }
            if (b.length()>0 && b.charAt(0)=='\ufeff') b.deleteCharAt(0);
            return b.toString();
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        String id=exportId;
        IO.execute(()->{
            String message;
            try (DraftRepository repo=new DraftRepository(getApplicationContext())) {
                if (code==IMPORT) {
                    String title="导入的稿件";
                    try (Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                        if (c!=null && c.moveToFirst()) title=c.getString(0).replaceFirst("(?i)\\.txt$","");
                    }
                    String text=readFile(uri);
                    if (text.indexOf('\u0000')>=0) throw new IOException("请使用 UTF-8 文本");
                    DraftRepository.validateSize(title,text);
                    repo.put(new Draft(title,text));
                    message="已导入稿件";
                } else if (code==RESTORE) message="已追加 "+repo.restore(readFile(uri))+" 篇稿件";
                else {
                    String text=null;
                    if (code==BACKUP) text=repo.backup();
                    else for (Draft d:repo.all()) if (d.id.equals(id)) text=d.text;
                    if (text==null) throw new IOException();
                    try (OutputStream out=getContentResolver().openOutputStream(uri,"wt")) {
                        Objects.requireNonNull(out).write(text.getBytes(StandardCharsets.UTF_8));
                    }
                    message=code==BACKUP?"备份完成":"已导出 TXT";
                }
            } catch (Exception e) {message="文件处理失败，请检查文件格式和大小";}
            String status=message;
            runOnUiThread(()->{
                if (isDestroyed() || isFinishing()) return;
                toast(status);
                tab=0;
                search.setText("");
                reload();
            });
        });
    }
}
