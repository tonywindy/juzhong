package com.example.teleprompter;

import android.view.KeyEvent;
import android.content.SharedPreferences;

final class RemoteController {
    static final String[] actions={"播放 / 暂停","加速","减速","上一句","下一句","上一段","下一段","回到开头"};
    static final int[] defaults={KeyEvent.KEYCODE_SPACE,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_PAGE_UP,KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_MOVE_HOME};
    static int key(SharedPreferences prefs,int action) {
        return prefs.getInt("remote"+action,defaults[action]);
    }
    static int find(SharedPreferences prefs,int code) {
        if (code==KeyEvent.KEYCODE_UNKNOWN) return -1;
        for (int i=0;i<actions.length;i++) if (key(prefs,i)==code) return i;
        return -1;
    }
    static void assign(SharedPreferences prefs,int action,int code) {
        int old=find(prefs,code);
        SharedPreferences.Editor edit=prefs.edit();
        if (old!=-1) edit.putInt("remote"+old,key(prefs,action));
        edit.putInt("remote"+action,code).apply();
    }
}
