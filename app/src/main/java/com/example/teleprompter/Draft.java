package com.example.teleprompter;

import java.util.UUID;

final class Draft {
    String id = UUID.randomUUID().toString();
    String title, text;
    int anchor;
    boolean favorite, pinned, deleted;
    long modified = System.currentTimeMillis();

    Draft(String title, String text) {
        this.title = title;
        this.text = text;
    }

    Draft copy() {
        Draft d = new Draft(title, text);
        d.id=id; d.anchor=anchor; d.favorite=favorite; d.pinned=pinned;
        d.deleted=deleted; d.modified=modified;
        return d;
    }

    void adopt(Draft d) {
        title=d.title; text=d.text; anchor=d.anchor; modified=d.modified;
    }

    // Keep the position in a common prefix or suffix when text before it changes.
    void revise(String next) {
        if (text.equals(next)) return;
        int prefix = 0, oldEnd = text.length(), newEnd = next.length();
        while (prefix < Math.min(oldEnd, newEnd) && text.charAt(prefix) == next.charAt(prefix)) prefix++;
        while (oldEnd > prefix && newEnd > prefix && text.charAt(oldEnd-1) == next.charAt(newEnd-1)) {
            oldEnd--;
            newEnd--;
        }
        if (anchor >= oldEnd && anchor > 0) anchor += newEnd - oldEnd;
        else if (anchor > prefix) anchor = prefix;
        text = next;
    }
}
