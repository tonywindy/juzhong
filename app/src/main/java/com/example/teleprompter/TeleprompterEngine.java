package com.example.teleprompter;

import android.text.Layout;
import java.util.Arrays;

/** A timeline built once per layout/speed change. No text measurement on animation frames. */
final class TeleprompterEngine {
    final int[] top;
    private final double[] time, hold;
    private final boolean smooth;
    private final int lines;
    double elapsed;

    TeleprompterEngine(Layout layout, Script script, float pixelsPerSecond, int rate, boolean natural) {
        lines = layout.getLineCount();
        top = new int[lines+1];
        time = new double[lines+1];
        hold = new double[lines];
        smooth = natural;
        // Distribute travel across wrapped lines, including empty lines between paragraphs.
        // Keep the overall words/min duration independent of font size and padding.
        double weight=0;
        int[] weights=new int[lines];
        for (int i=0;i<lines;i++) {
            int count=script.sum(layout.getLineStart(i),layout.getLineEnd(i),0);
            weights[i]=Math.max(1,count);
            weight+=weights[i];
        }
        for (int i=0;i<lines;i++) {
            top[i] = layout.getLineTop(i);
            int start = layout.getLineStart(i), end = layout.getLineEnd(i);
            double travel = rate>0 ? script.words*60000.0/rate*weights[i]/weight :
                    (i+1<lines ? (layout.getLineTop(i+1)-top[i])*1000.0/pixelsPerSecond :
                            lines==1 ? script.words*300.0 : 0);
            hold[i] = script.sum(start,end,2)+script.sum(start,end,1);
            time[i+1] = time[i]+hold[i]+travel;
        }
        top[lines] = top[lines-1];
    }

    double duration() { return time[lines]; }

    private double ease(double f) {
        return smooth ? f*f*(3-2*f) : f;
    }

    void seek(int y) {
        int i = Arrays.binarySearch(top,0,lines,y);
        if (i>=0) { elapsed=time[i]; return; }
        i=Math.max(0,Math.min(lines-1,-i-2));
        double fraction = (y-top[i])/(double)Math.max(1,top[i+1]-top[i]);
        double lo=0, hi=1;
        for (int j=0;j<16;j++) {
            double mid=(lo+hi)/2;
            if (ease(mid)<fraction) lo=mid;
            else hi=mid;
        }
        elapsed=time[i]+hold[i]+lo*(time[i+1]-time[i]-hold[i]);
    }

    int advance(double millis) {
        elapsed=Math.min(duration(),elapsed+millis);
        int i=Arrays.binarySearch(time,elapsed);
        i=Math.min(lines-1,i<0 ? -i-2 : i);
        double start=time[i]+hold[i];
        double f=Math.max(0,elapsed-start)/Math.max(1,time[i+1]-start);
        return top[i]+(int)Math.round((top[i+1]-top[i])*ease(f));
    }
}
