using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Web.Script.Serialization;

namespace Juzhong
{
    // These names also form the Android v1 backup format. Offsets refer to raw UTF-16 text.
    public class Draft
    {
        public string title { get; set; }
        public string text { get; set; }
        public int anchor { get; set; }
        public bool favorite { get; set; }
        public bool pinned { get; set; }
        public bool deleted { get; set; }
        public long modified { get; set; }

        public void Revise(string next)
        {
            if (next == text) return;
            int start = 0, oldEnd = text.Length, end = next.Length;
            while (start < Math.Min(oldEnd, end) && text[start] == next[start]) start++;
            while (oldEnd > start && end > start && text[oldEnd - 1] == next[end - 1]) {
                oldEnd--; end--;
            }
            if (anchor > 0 && anchor >= oldEnd) anchor += end - oldEnd;
            else if (anchor > start) anchor = start;
            text = next;
            modified = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        }
    }

    public class Library
    {
        public int juzhong { get; set; }
        public List<Draft> drafts { get; set; }
        public int selected { get; set; }
        public int font { get; set; }
        public int rate { get; set; }
        public int position { get; set; }
        public int width { get; set; }
        public bool mirror { get; set; }
        public bool countdown { get; set; }
        public bool focus { get; set; }
        public bool natural { get; set; }
        [ScriptIgnore] public Draft Current { get { return drafts[selected]; } }
        static readonly UTF8Encoding Utf8 = new UTF8Encoding(false, true);
        static JavaScriptSerializer Json() { return new JavaScriptSerializer { MaxJsonLength = 16000000 }; }

        public Library()
        {
            drafts = new List<Draft>();
            font = 44; rate = 200; position = 47; width = 76;
            countdown = focus = true;
        }

        public static Library Example()
        {
            var lib = new Library { juzhong = 1 };
            lib.Add("把今天，讲给你听",
                "有时候，好的表达，\n从一次深呼吸开始。\n不用急着说完所有的话，\n也不必追赶别人的节奏。\n把目光放在眼前，\n把想法慢慢说清楚。\n留一点停顿，\n让每一句话都有回声。\n此刻，只管自然表达。");
            return lib;
        }

        public void Add(string name, string text)
        {
            drafts.Add(new Draft { title = name, text = text, modified = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() });
            selected = drafts.Count - 1;
        }

        static string Read(string file)
        {
            if (new FileInfo(file).Length > 48000000) throw new InvalidDataException("文件太大，请分批导入。");
            return File.ReadAllText(file, Utf8);
        }

        public static Library Load(string file)
        {
            var lib = Json().Deserialize<Library>(Read(file));
            if (lib == null || lib.juzhong != 1 || lib.drafts == null || lib.drafts.Count == 0)
                throw new InvalidDataException("未找到有效的句中稿件。");
            foreach (Draft d in lib.drafts) {
                if (d == null || d.text == null || d.title == null) throw new InvalidDataException("稿件内容不完整。");
                Validate(d.title, d.text);
                d.anchor = Math.Max(0, Math.Min(d.anchor, d.text.Length));
            }
            if (lib.selected < 0 || lib.selected >= lib.drafts.Count || lib.Current.deleted)
                lib.selected = lib.drafts.FindIndex(d => !d.deleted);
            if (lib.selected < 0) throw new InvalidDataException("该备份仅包含回收站稿件，请先在原设备恢复。");
            lib.font = Math.Max(22, Math.Min(84, lib.font));
            lib.rate = Math.Max(30, Math.Min(600, lib.rate));
            lib.position = Math.Max(15, Math.Min(85, lib.position));
            lib.width = Math.Max(35, Math.Min(96, lib.width));
            return lib;
        }

        // Restore only after validating the backup, and never use the damaged primary as a backup.
        public static Library LoadWithRecovery(string file, out bool recovered)
        {
            recovered = false;
            if (!File.Exists(file) && !File.Exists(file + ".bak")) return Example();
            try { return Load(file); }
            catch (Exception primaryError) {
                Library backup;
                try { backup = Load(file + ".bak"); }
                catch (Exception backupError) {
                    throw new InvalidDataException("稿件库和备份均无法读取，请保留原文件。", new AggregateException(primaryError, backupError));
                }
                if (File.Exists(file)) File.Copy(file, file + ".damaged-" + Guid.NewGuid().ToString("N"));
                // Copy to a new temporary file before replacement, leaving the good backup untouched.
                string temp = Path.Combine(Path.GetDirectoryName(Path.GetFullPath(file)), Path.GetRandomFileName());
                try {
                    File.Copy(file + ".bak", temp);
                    if (File.Exists(file)) File.Replace(temp, file, null);
                    else File.Move(temp, file);
                } finally { if (File.Exists(temp)) File.Delete(temp); }
                recovered = true;
                return backup;
            }
        }

        public static void Validate(string title, string text)
        {
            if (title.Length + text.Length > 400000) throw new InvalidDataException("单篇稿件请控制在 40 万字内。");
        }

        public void Import(string file)
        {
            int previous = selected, count = drafts.Count;
            if (Path.GetExtension(file).Equals(".json", StringComparison.OrdinalIgnoreCase)) {
                Library other = Load(file);
                selected = count;
                drafts.AddRange(other.drafts.Where(d => !d.deleted));
            } else {
                string text = Read(file), name = Path.GetFileNameWithoutExtension(file);
                Validate(name, text);
                Add(name, text);
            }
            try { Json().Serialize(this); }
            catch {
                drafts.RemoveRange(count, drafts.Count - count);
                selected = previous;
                throw;
            }
        }

        public void Save(string path)
        {
            Write(path, Json().Serialize(this), true);
        }

        public void Export(string path, bool backup, Draft draft)
        {
            string data = backup ? Json().Serialize(new { juzhong = 1, drafts = drafts }) : draft.text;
            Write(path, data, false);
        }

        static void Write(string path, string data, bool backup)
        {
            string directory = Path.GetDirectoryName(Path.GetFullPath(path));
            Directory.CreateDirectory(directory);
            string temp = Path.Combine(directory, Path.GetRandomFileName());
            try {
                File.WriteAllText(temp, data, Utf8);
                if (File.Exists(path)) File.Replace(temp, path, backup ? path + ".bak" : null);
                else File.Move(temp, path);
            } finally {
                if (File.Exists(temp)) File.Delete(temp);
            }
        }
    }
}
