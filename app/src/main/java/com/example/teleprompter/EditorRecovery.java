package com.example.teleprompter;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** A separate, atomic copy of edits that have not yet reached SQLite. */
final class EditorRecovery {
    private final AtomicFile file;
    private final String id;

    EditorRecovery(Context context, String id) {
        this.id=id;
        String name=UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString();
        file=new AtomicFile(new File(context.getFilesDir(),"editor-recovery-"+name+".json"));
    }
    boolean exists() { return file.getBaseFile().exists() || new File(file.getBaseFile()+".bak").exists(); }
    String[] read() throws IOException, JSONException {
        JSONObject data=new JSONObject(new String(file.readFully(),StandardCharsets.UTF_8));
        if (!id.equals(data.getString("id"))) throw new IOException("Recovery draft mismatch");
        return new String[]{data.getString("title"),data.getString("text")};
    }
    void write(String title,String text) throws IOException, JSONException {
        byte[] bytes=new JSONObject().put("id",id).put("title",title).put("text",text)
                .toString().getBytes(StandardCharsets.UTF_8);
        FileOutputStream out=file.startWrite();
        try { out.write(bytes); file.finishWrite(out); }
        catch (IOException | RuntimeException e) { file.failWrite(out); throw e; }
        // AtomicFile reports some rename failures only in logcat; verify the copy
        // before telling the editor that recovery is available.
        String[] written=read();
        if (!title.equals(written[0]) || !text.equals(written[1])) throw new IOException("Recovery write was not committed");
    }
    void delete() { file.delete(); }
}
