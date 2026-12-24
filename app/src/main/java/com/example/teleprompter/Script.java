package com.example.teleprompter;

import android.text.*;
import android.text.style.ForegroundColorSpan;
import java.util.*;
import java.util.regex.*;

/** Maps displayed characters back to editor offsets, including hidden emphasis delimiters. */
final class Script {
    private static final Pattern MARKS = Pattern.compile(
            "\\*\\*([^\\n]+?)\\*\\*|\\[停顿(\\d{1,3})秒\\]|\\[(章节[：:]|提示[：:])([^\\]\\n]+)\\]|\\[(切换PPT|板书|展示图片)\\]|(?m)^# ([^\\n]+)");
    final SpannableStringBuilder display = new SpannableStringBuilder();
    final ArrayList<Integer> sentences = new ArrayList<>(), paragraphs = new ArrayList<>(), chapters = new ArrayList<>();
    final ArrayList<String> names = new ArrayList<>();
    private final int[] source, counts, cues, pauses;
    int words;
    long delay;

    Script(String text, boolean natural) {
        int n = 2 * text.length() + 1;
        source = new int[n];
        counts = new int[n];
        cues = new int[n];
        pauses = new int[n];
        Matcher matcher = MARKS.matcher(text);
        int start = 0;
        while (matcher.find()) {
            append(text.substring(start,matcher.start()), start, false, natural);
            int at = display.length();
            boolean emphasis = matcher.group(1)!=null;
            boolean chapter = matcher.group(6)!=null || (matcher.group(3)!=null && matcher.group(3).startsWith("章节"));
            String content = emphasis ? matcher.group(1) : matcher.group(6)!=null ? matcher.group(6) :
                    matcher.group(4)!=null ? matcher.group(4) : matcher.group(5)!=null ? matcher.group(5) :
                    "停顿 "+matcher.group(2)+" 秒";
            if (chapter) {
                names.add(content);
                chapters.add(at);
            }
            if (matcher.group(2)!=null) cues[at] = Integer.parseInt(matcher.group(2))*1000;
            else if (!emphasis) cues[at] = 1000;
            append(emphasis ? content : (chapter ? "§ " : "› ")+content, matcher.start()+(emphasis?2:0), !emphasis, natural);
            display.setSpan(new ForegroundColorSpan(emphasis ? Screen.CORAL : Screen.MINT),
                    at, display.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            start = matcher.end();
        }
        append(text.substring(start), start, false, natural);
        source[display.length()] = text.length();
        boolean sentence = true, paragraph = true;
        for (int i=0; i<display.length(); i++) {
            char c = display.charAt(i);
            if (!Character.isWhitespace(c)) {
                if (paragraph) paragraphs.add(i);
                if (sentence) sentences.add(i);
                sentence = paragraph = false;
            }
            if ("。！？!?；;.".indexOf(c)>=0) sentence = true;
            if (c=='\n') paragraph = sentence = true;
            words += counts[i];
            delay += cues[i]+pauses[i];
        }
    }

    private void append(String s,int offset,boolean cue,boolean natural) {
        int base = display.length();
        display.append(s);
        for (int i=0; i<s.length(); i++) {
            int p = base+i;
            source[p] = offset + (cue ? 0 : i);
            if (cue) continue;
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(s.codePointAt(i))) counts[p] = 1;
            if (!natural) continue;
            if ("，,、；;：:".indexOf(c)>=0) pauses[p] = 200;
            if ("。.".indexOf(c)>=0) pauses[p] = 500;
            if ("！？!?".indexOf(c)>=0) pauses[p] = 600;
            if (c=='\n' && p>0 && display.charAt(p-1)!='\n') pauses[p] = 1000;
        }
    }

    int raw(int index) { return source[Math.min(index,display.length())]; }
    int visible(int offset) {
        int low = 0, high = display.length();
        while (low<high) {
            int mid = (low+high)/2;
            if (source[mid]<offset) low=mid+1;
            else high=mid;
        }
        return low;
    }
    long total(int rate) { return Math.round(words*60000.0/rate)+delay; }

    // Values for one rendered line. A cue may hold the line even in constant-speed mode.
    int sum(int start,int end,int type) {
        int[] array = type==0 ? counts : type==1 ? pauses : cues;
        int value=0;
        for (int i=start;i<end;i++) value+=array[i];
        return value;
    }
}
