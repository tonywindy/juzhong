package com.example.teleprompter;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.util.ArrayList;

final class DraftRepository extends SQLiteOpenHelper {
    static String databaseName = "scripts.db";
    private final SharedPreferences prefs;

    DraftRepository(Context context) {
        super(context, databaseName, null, 1);
        prefs = context.getSharedPreferences("teleprompter", 0);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE drafts(id TEXT PRIMARY KEY,title TEXT,body TEXT,anchor INTEGER," +
                "favorite INTEGER,pinned INTEGER,deleted INTEGER,modified INTEGER)");
        // SQLiteOpenHelper wraps creation in a transaction. Leave the original preferences intact.
        String legacy = prefs.getString("drafts", "[]");
        try {
            JSONArray list = new JSONArray(legacy);
            for (int i=0; i<list.length(); i++) {
                JSONObject item = list.getJSONObject(i);
                Draft d = decode(item);
                validateSize(d.title,d.text);
                d.id = item.getString("id");
                db.insertOrThrow("drafts", null, values(d));
            }
            if (list.length() > 0) return;
            Draft initial=new Draft("我的第一篇稿件",
                    prefs.getString("script", "今天，我们只需要\n把注意力放在眼前。\n让表达自然发生。"));
            validateSize(initial.title,initial.text);
            db.insertOrThrow("drafts", null, values(initial));
        } catch (JSONException | SQLiteException e) {
            // Propagate: SQLiteOpenHelper rolls back the entire creation transaction.
            // The original preferences remain untouched and can be retried.
            throw new MigrationException(e);
        }
    }

    @Override public void onUpgrade(SQLiteDatabase db,int from,int to) {}

    static final class MigrationException extends RuntimeException {
        MigrationException(Throwable cause) { super(cause); }
    }

    private static ContentValues values(Draft d) {
        ContentValues v = new ContentValues();
        v.put("id", d.id);
        v.put("title", d.title);
        v.put("body", d.text);
        v.put("anchor", d.anchor);
        v.put("favorite", d.favorite);
        v.put("pinned", d.pinned);
        v.put("deleted", d.deleted);
        v.put("modified", d.modified);
        return v;
    }

    void put(Draft d) {
        Draft next=d.copy();
        next.modified = System.currentTimeMillis();
        getWritableDatabase().replaceOrThrow("drafts", null, values(next));
        d.modified=next.modified;
    }

    void position(Draft d) {
        ContentValues v = new ContentValues();
        v.put("anchor", d.anchor);
        getWritableDatabase().update("drafts", v, "id=?", new String[]{d.id});
    }

    private static void ensureUndoTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS clear_undo(slot INTEGER PRIMARY KEY,draft_id TEXT,body TEXT,anchor INTEGER)");
    }
    private static final class UndoData {
        String id,text;
        int anchor;
    }
    private UndoData readUndo(SQLiteDatabase db) {
        try (Cursor c=db.rawQuery("SELECT draft_id,body,anchor FROM clear_undo WHERE slot=1",null)) {
            if (c.moveToFirst()) {
                UndoData result=new UndoData();
                result.id=c.getString(0); result.text=c.getString(1); result.anchor=c.getInt(2);
                return result;
            }
        }
        // Keep undo information created by older versions available after upgrade.
        if (!prefs.contains("undoId") || !prefs.contains("undoText")) return null;
        UndoData legacy=new UndoData();
        legacy.id=prefs.getString("undoId",null); legacy.text=prefs.getString("undoText","");
        legacy.anchor=prefs.getInt("undoAnchor",0);
        return legacy;
    }
    private void forgetLegacyUndo() {
        prefs.edit().remove("undoText").remove("undoId").remove("undoAnchor").apply();
    }
    boolean canUndo(Draft d) {
        SQLiteDatabase db=getWritableDatabase(); ensureUndoTable(db);
        UndoData undo=readUndo(db);
        return undo!=null && d.id.equals(undo.id);
    }

    void clear(Draft d) {
        if (d.text.isEmpty()) return;
        SQLiteDatabase db=getWritableDatabase(); ensureUndoTable(db);
        Draft next=d.copy(); next.revise("");
        db.beginTransaction();
        try {
            ContentValues undo=new ContentValues();
            undo.put("slot",1); undo.put("draft_id",d.id); undo.put("body",d.text); undo.put("anchor",d.anchor);
            db.replaceOrThrow("clear_undo",null,undo);
            put(next);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        d.adopt(next);
        forgetLegacyUndo();
    }

    void undo(Draft d) {
        SQLiteDatabase db=getWritableDatabase(); ensureUndoTable(db);
        Draft next=d.copy();
        db.beginTransaction();
        try {
            UndoData undo=readUndo(db);
            if (undo==null || !d.id.equals(undo.id)) return;
            next.text=undo.text; next.anchor=undo.anchor;
            Draft copy=new Draft(d.title+"（恢复前）",d.text);
            try {
                validateSize(next.title,next.text);
                if (!d.text.isEmpty()) validateSize(copy.title,copy.text);
            } catch (JSONException e) { throw new IllegalStateException("稿件超过 40 万字，请先缩短标题或正文",e); }
            if (!d.text.isEmpty()) put(copy);
            put(next);
            db.delete("clear_undo","slot=1",null);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        d.adopt(next);
        forgetLegacyUndo();
    }

    void select(Draft d) {
        prefs.edit().putString("selected", d.id).apply();
    }

    private Draft read(Cursor c) {
        Draft d = new Draft(c.getString(1), c.getString(2));
        d.id = c.getString(0);
        d.anchor = c.getInt(3);
        d.favorite = c.getInt(4) != 0;
        d.pinned = c.getInt(5) != 0;
        d.deleted = c.getInt(6) != 0;
        d.modified = c.getLong(7);
        return d;
    }

    Draft current() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM drafts WHERE deleted=0 " +
                "ORDER BY (id=?) DESC,modified DESC LIMIT 1", new String[]{prefs.getString("selected","")})) {
            if (c.moveToFirst()) return read(c);
        }
        Draft empty = new Draft("未命名稿件", "");
        put(empty);
        select(empty);
        return empty;
    }

    ArrayList<Draft> all() {
        ArrayList<Draft> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM drafts ORDER BY pinned DESC,modified DESC", null)) {
            while (c.moveToNext()) list.add(read(c));
        }
        return list;
    }

    String backup() throws JSONException {
        JSONArray items = new JSONArray();
        for (Draft d : all()) {
            items.put(new JSONObject().put("title",d.title).put("text",d.text).put("anchor",d.anchor)
                    .put("favorite",d.favorite).put("pinned",d.pinned).put("deleted",d.deleted).put("modified",d.modified));
        }
        return new JSONObject().put("juzhong",1).put("drafts",items).toString();
    }

    private Draft decode(JSONObject item) throws JSONException {
        Draft d = new Draft(item.optString("title","未命名稿件"), item.getString("text"));
        d.anchor = Math.max(0, Math.min(item.optInt("anchor"), d.text.length()));
        d.favorite = item.optBoolean("favorite");
        d.pinned = item.optBoolean("pinned");
        d.deleted = item.optBoolean("deleted");
        d.modified = item.optLong("modified", d.modified);
        return d;
    }

    // A single SQLite row must fit the Android cursor window.
    static void validateSize(String name,String text) throws JSONException {
        if (name.length()+text.length()>400000) throw new JSONException("单篇稿件过长");
    }

    int restore(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (root.getInt("juzhong") != 1) throw new JSONException("Unsupported version");
        JSONArray items = root.getJSONArray("drafts");
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i=0; i<items.length(); i++) {
                Draft d=decode(items.getJSONObject(i));
                validateSize(d.title,d.text);
                db.insertOrThrow("drafts", null, values(d));
            }
            db.setTransactionSuccessful();
            return items.length();
        } finally {
            db.endTransaction();
        }
    }
}
