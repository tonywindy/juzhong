package com.example.teleprompter;

/** Limits are measured in UTF-16 code units, as in the Android database reader. */
final class EditPolicy {
    static final int LIMIT=400000;
    static String normalized(String name) {
        name=name.trim();
        return name.isEmpty()?"未命名稿件":name;
    }
    static boolean allows(String oldTitle,String oldText,String newTitle,String newText,boolean editingTitle) {
        int before=normalized(oldTitle).length()+oldText.length();
        int after=normalized(newTitle).length()+newText.length();
        return !(editingTitle && newTitle.length()>256 && newTitle.length()>oldTitle.length()) &&
                !(after>LIMIT && after>before);
    }
}
