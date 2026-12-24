using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Media;

namespace Juzhong
{
    // Only visible rows are drawn. Layout and time positions are rebuilt on a change of script or width.
    public sealed class Reader : FrameworkElement
    {
        sealed class Row
        {
            public string Text;
            public int Offset, Paragraph, Words;
            public double Start, Hold, End;
            public List<int> Highlights = new List<int>();
            public FormattedText Drawing;
        }

        static readonly Regex Mark = new Regex(
            @"\*\*([^*\n]+)\*\*|\[停顿(\d{1,3})秒\]|\[(?:章节|提示)[:：]([^\]\n]+)\]|\[(切换PPT|板书|展示图片)\]|^# (.+)$",
            RegexOptions.CultureInvariant);
        static readonly Typeface Face = new Typeface(new FontFamily("Microsoft YaHei UI"),
            FontStyles.Normal, FontWeights.Medium, FontStretches.Normal);
        static readonly CultureInfo Chinese = CultureInfo.GetCultureInfo("zh-CN");
        static readonly Brush Paper = ColorBrush("#FFF3EDE0"), Mint = ColorBrush("#FF73D6B7"),
            Accent = ColorBrush("#FFFF957B"), Band = ColorBrush("#FF142322");
        static readonly Pen Stroke = new Pen(ColorBrush("#FF213935"), 1);
        readonly List<Row> rows = new List<Row>();
        readonly Dictionary<string,double> widths = new Dictionary<string,double>();
        readonly Library library;
        double elapsed, pixels, usable;
        int line;
        public double Duration { get; private set; }
        public int Words { get; private set; }
        public double Elapsed { get { return elapsed; } }
        public bool Ended { get { return elapsed >= Duration; } }
        public int Line { get { return line; } }
        public int Lines { get { return rows.Count; } }

        public Reader(Library state)
        {
            library = state;
            ClipToBounds = true;
            SizeChanged += delegate { Reflow(); };
        }

        static Brush ColorBrush(string hex)
        {
            var b = (Brush)new BrushConverter().ConvertFromString(hex);
            b.Freeze();
            return b;
        }

        FormattedText Format(string text, Brush brush)
        {
            return new FormattedText(text, Chinese, FlowDirection.LeftToRight, Face, library.font, brush, pixels);
        }

        double Measure(string ch)
        {
            double width;
            if (!widths.TryGetValue(ch, out width)) {
                width = Format(ch, Paper).WidthIncludingTrailingWhitespace;
                widths.Add(ch, width);
            }
            return width;
        }

        public void Reflow()
        {
            if (ActualWidth < 1) return;
            int anchor = library.Current.anchor;
            rows.Clear();
            widths.Clear();
            pixels = VisualTreeHelper.GetDpi(this).PixelsPerDip;
            usable = Math.Max(library.font * 2, ActualWidth * library.width / 100.0 - 64);
            string text = library.Current.text;
            int offset = 0, paragraph = 0;
            foreach (string raw in text.Split('\n')) {
                string part = raw.TrimEnd('\r');
                if (!String.IsNullOrWhiteSpace(part)) {
                    AddParagraph(part, offset, paragraph++);
                    if (library.natural && offset + raw.Length < text.Length) rows[rows.Count-1].Hold += 1;
                }
                offset += raw.Length + 1;
            }
            if (rows.Count == 0) rows.Add(new Row { Text = "点击「编辑」添加台词" });
            Retime();
            int index = rows.FindLastIndex(r => r.Offset <= anchor);
            Seek(anchor > 0 && anchor == text.Length ? Duration : rows[Math.Max(index,0)].Start);
        }

        void AddParagraph(string raw, int offset, int paragraph)
        {
            var visible = new StringBuilder();
            var positions = new List<int>();
            var colors = new List<int>();
            var holds = new Dictionary<int,double>();
            Action<string,int,int> append = (value, start, kind) => {
                for (int i=0; i<value.Length; i++) {
                    visible.Append(value[i] == '\t' ? ' ' : value[i]);
                    positions.Add(offset + start + (kind == 2 ? 0 : i));
                    colors.Add(kind);
                }
            };
            int next = 0;
            foreach (Match m in Mark.Matches(raw)) {
                append(raw.Substring(next, m.Index - next), next, 0);
                if (m.Groups[1].Success) append(m.Groups[1].Value, m.Index + 2, 1);
                else {
                    bool pause = m.Groups[2].Success;
                    holds[visible.Length] = pause ? Int32.Parse(m.Groups[2].Value, Chinese) : 1;
                    string label = pause ? "停顿 " + m.Groups[2].Value + " 秒" :
                        m.Groups[3].Value + m.Groups[4].Value + m.Groups[5].Value;
                    append("› " + label, m.Index, 2);
                }
                next = m.Index + m.Length;
            }
            append(raw.Substring(next), next, 0);
            string valueText = visible.ToString();
            int[] starts = StringInfo.ParseCombiningCharacters(valueText);
            int first = 0;
            while (first < starts.Length) {
                int end = first, boundary = first;
                double used = 0;
                while (end < starts.Length) {
                    int a = starts[end], b = end+1 == starts.Length ? valueText.Length : starts[end+1];
                    double w = Measure(valueText.Substring(a, b-a));
                    if (used+w > usable && end > first) break;
                    used += w;
                    end++;
                    if (b == valueText.Length ||
                        ("，。！？、：；”’）】,.!?".IndexOf(valueText[b]) < 0 &&
                         "（【“‘".IndexOf(valueText[a]) < 0 &&
                         (valueText[a] >= 128 || !Char.IsLetterOrDigit(valueText[a])))) boundary = end;
                }
                if (end < starts.Length && boundary > first) end = boundary;
                int left = starts[first], right = end == starts.Length ? valueText.Length : starts[end];
                Row row = new Row { Text = valueText.Substring(left, right-left), Offset = positions[left], Paragraph = paragraph };
                for (int i=left; i<right; i++) {
                    if (i == left || colors[i] != colors[i-1]) {
                        row.Highlights.Add(i-left);
                        row.Highlights.Add(colors[i]);
                    }
                    double hold;
                    if (holds.TryGetValue(i, out hold)) row.Hold += hold;
                    if (colors[i] == 2) continue;
                    char c = valueText[i];
                    if (Char.IsLetterOrDigit(c)) row.Words++;
                    if (!library.natural) continue;
                    if ("，,、；;：:".IndexOf(c) >= 0) row.Hold += .2;
                    if ("。.".IndexOf(c) >= 0) row.Hold += .5;
                    if ("！？!?".IndexOf(c) >= 0) row.Hold += .6;
                }
                rows.Add(row);
                first = end;
            }
        }

        public void Retime()
        {
            if (rows.Count == 0) return;
            Row current = rows[Math.Min(line,rows.Count-1)];
            double fraction = (elapsed-current.Start) / Math.Max(.001,current.End-current.Start);
            Words = 0; Duration = 0;
            foreach (Row row in rows) {
                Words += row.Words;
                row.Start = Duration;
                Duration += row.Hold + (row.Words > 0 ? 60.0*row.Words/library.rate : row.Hold > 0 ? 0 : .3);
                row.End = Duration;
            }
            Seek(current.Start + fraction*(current.End-current.Start));
        }

        public void Seek(double seconds)
        {
            if (rows.Count == 0) return;
            elapsed = Math.Max(0,Math.Min(seconds,Duration));
            int low = 0, high = rows.Count-1;
            while (low < high) {
                int mid = (low+high+1)/2;
                if (rows[mid].Start <= elapsed) low = mid;
                else high = mid-1;
            }
            line = low;
            library.Current.anchor = Ended ? library.Current.text.Length : rows[line].Offset;
            InvalidateVisual();
        }

        public void Move(int step, bool paragraph)
        {
            if (rows.Count == 0) return;
            int target = line+step;
            if (paragraph) {
                int p = rows[line].Paragraph+step;
                target = p < 0 ? 0 : rows.FindIndex(r => r.Paragraph == p);
                if (target < 0) target = rows.Count-1;
            }
            Seek(rows[Math.Max(0,Math.Min(rows.Count-1,target))].Start);
        }

        FormattedText DrawText(Row row)
        {
            if (row.Drawing != null) return row.Drawing;
            var t = Format(row.Text,Paper);
            for (int i=0; i<row.Highlights.Count; i+=2) {
                int from = row.Highlights[i], kind = row.Highlights[i+1];
                int end = i+2 < row.Highlights.Count ? row.Highlights[i+2] : row.Text.Length;
                if (kind != 0) t.SetForegroundBrush(kind == 1 ? Accent : Mint,from,end-from);
            }
            return row.Drawing = t;
        }

        protected override void OnRender(DrawingContext dc)
        {
            double w = ActualWidth, h = ActualHeight;
            dc.DrawRectangle(Brushes.Transparent,null,new Rect(0,0,w,h));
            if (rows.Count == 0 || h < 1) return;
            double gap = library.font*1.88;
            double cy = Math.Min(h-gap/2,Math.Max(gap/2,h*library.position/100));
            double edge = Math.Max(14,(w-usable-64)/2);
            dc.DrawRoundedRectangle(Band,Stroke,new Rect(edge,cy-gap*.48,Math.Max(0,w-2*edge),gap*.96),14,14);
            dc.DrawRoundedRectangle(Mint,null,new Rect(edge+12,cy-11,3,22),2,2);
            dc.DrawRoundedRectangle(Mint,null,new Rect(w-edge-15,cy-11,3,22),2,2);
            Row current = rows[line];
            double progress = (elapsed-current.Start)/Math.Max(.001,current.End-current.Start);
            double fraction = current.Hold == 0 ? progress :
                Math.Max(0,(elapsed-current.Start-current.Hold*.72)/(current.End-current.Start-current.Hold*.72));
            if (library.natural || current.Hold > 0) fraction = fraction*fraction*(3-2*fraction);
            if (line == rows.Count-1) fraction = 0;
            if (library.mirror) dc.PushTransform(new ScaleTransform(-1,1,w/2,0));
            int range = (int)(h/gap)+2;
            for (int n=Math.Max(0,line-range); n<=Math.Min(rows.Count-1,line+range); n++) {
                double distance = n-line-fraction;
                double center = cy+distance*gap;
                if (center < -gap || center > h+gap) continue;
                FormattedText formatted = DrawText(rows[n]);
                double strength = Math.Max(0,1-Math.Abs(distance));
                double fade = Math.Min(1,Math.Max(0,Math.Min(center,h-center)/(gap*1.2)));
                dc.PushOpacity((strength + (1-strength)*(distance < 0 ? .36 : .77)) * Math.Max(fade,strength));
                dc.DrawText(formatted,new Point((w-formatted.Width)/2,center-formatted.Height/2));
                dc.Pop();
            }
            if (library.mirror) dc.Pop();
        }
    }
}
