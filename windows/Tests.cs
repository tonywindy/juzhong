using System;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Input;
using System.Windows.Threading;
using System.Windows.Automation.Peers;
using System.Windows.Automation.Provider;
using System.Diagnostics;

namespace Juzhong
{
    static class Tests
    {
        static int checks;
        static Desktop desktop;
        static string directory;
        static void Check(bool test, string label)
        {
            if (!test) throw new Exception("Failed: " + label);
            checks++;
        }

        static void Pump(int milliseconds)
        {
            var frame = new DispatcherFrame();
            var timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(milliseconds) };
            timer.Tick += delegate { timer.Stop(); frame.Continue = false; };
            timer.Start();
            Dispatcher.PushFrame(frame);
        }

        static void Press(string name)
        {
            var peer = new ButtonAutomationPeer(desktop.Get<Button>(name));
            ((IInvokeProvider)peer.GetPattern(PatternInterface.Invoke)).Invoke();
            Pump(40);
        }

        static void KeyPress(Key key)
        {
            var window = desktop.Window;
            var e = new KeyEventArgs(Keyboard.PrimaryDevice,PresentationSource.FromVisual(window),
                Environment.TickCount,key) { RoutedEvent = Keyboard.PreviewKeyDownEvent };
            window.RaiseEvent(e);
            Pump(45);
        }

        static RenderTargetBitmap CaptureFrame()
        {
            var root = desktop.Get<Border>("Frame");
            root.UpdateLayout();
            var shot = new RenderTargetBitmap((int)root.ActualWidth,(int)root.ActualHeight,96,96,PixelFormats.Pbgra32);
            shot.Render(root);
            return shot;
        }

        static byte[] FramePixels()
        {
            var shot = CaptureFrame();
            int stride = shot.PixelWidth * 4;
            var data = new byte[shot.PixelHeight * stride];
            shot.CopyPixels(data,stride,0);
            return data;
        }

        static void Snapshot(string name)
        {
            var shot = CaptureFrame();
            var png = new PngBitmapEncoder();
            png.Frames.Add(BitmapFrame.Create(shot));
            using (var f=File.Create(Path.Combine("build",name+".png"))) png.Save(f);
        }

        static void Roundtrip()
        {
            string recoveryPath = Path.Combine(directory,"recovery.json");
            var original = Library.Example();
            original.Save(recoveryPath);
            File.Copy(recoveryPath, recoveryPath + ".bak");
            string goodBackup = File.ReadAllText(recoveryPath + ".bak");
            File.WriteAllText(recoveryPath,"invalid");
            bool recovered;
            var restored = Library.LoadWithRecovery(recoveryPath, out recovered);
            Check(recovered && restored.Current.text == original.Current.text, "recover valid backup");
            Check(File.ReadAllText(recoveryPath + ".bak") == goodBackup &&
                  Directory.GetFiles(directory,"recovery.json.damaged-*").Length == 1, "preserve backup and damaged original");
            restored.Save(recoveryPath);
            Check(Library.Load(recoveryPath + ".bak").Current.text == original.Current.text, "save after recovery preserves good backup");
            File.Delete(recoveryPath);
            restored = Library.LoadWithRecovery(recoveryPath, out recovered);
            Check(recovered && Library.Load(recoveryPath).Current.text == original.Current.text, "restore missing primary");
            File.WriteAllText(recoveryPath,"invalid");
            File.WriteAllText(recoveryPath + ".bak","also invalid");
            bool failed = false;
            try { Library.LoadWithRecovery(recoveryPath, out recovered); } catch (InvalidDataException) { failed = true; }
            Check(failed && File.ReadAllText(recoveryPath + ".bak") == "also invalid", "invalid backup is never overwritten");
            var lib = Library.Example();
            var file = Path.Combine(directory,"android.json");
            File.WriteAllText(file,"{\"juzhong\":1,\"drafts\":[{\"title\":\"测试\",\"text\":\"**课堂**\\n[停顿2秒]\\n你好\",\"anchor\":7,\"favorite\":true,\"pinned\":true,\"modified\":123},{\"title\":\"回收\",\"text\":\"回收站\",\"deleted\":true}]}");
            lib.Import(file);
            Check(lib.drafts.Count == 2 && lib.Current.title == "测试", "append Android backup, skip trash");
            Check(lib.Current.anchor == 7 && lib.Current.favorite && lib.Current.pinned, "preserve metadata");
            string other = Path.Combine(directory,"backup.json");
            lib.Export(other,true,null);
            File.Copy(other,Path.Combine("build","windows-backup.json"),true);
            Check(Library.Load(other).drafts[1].text == lib.Current.text,"export JSON markers");
            var roundTrip = Library.Example();
            roundTrip.Import(Path.Combine("..","app","src","androidTest","assets","android-backup.json"));
            Check(roundTrip.drafts.Count == 5 && roundTrip.Current.text == lib.Current.text,
                  "import Android SQLite backup after Windows export");
            Check(roundTrip.Current.anchor == lib.Current.anchor && roundTrip.Current.favorite && roundTrip.Current.pinned,
                  "round trip preserves position and flags");
            string txt = Path.Combine(directory,"单篇.txt");
            lib.Export(txt,false,lib.Current);
            lib.Import(txt);
            Check(lib.Current.title == "单篇" && lib.Current.text == lib.drafts[1].text, "UTF-8 text");
            File.WriteAllText(file,"{\"juzhong\":1,\"drafts\":[{}]}");
            bool rejected = false;
            try { lib.Import(file); } catch (InvalidDataException) { rejected = true; }
            Check(rejected && lib.drafts.Count == 3, "bad backup does not change data");
            lib.Current.anchor = 7;
            lib.Current.Revise("序言"+lib.Current.text);
            Check(lib.Current.anchor == 9, "preserve position across edits");
        }

        static void WindowTest()
        {
            var lib = Library.Example();
            var path = Path.Combine(directory,"library.json");
            desktop = new Desktop(lib,path);
            var w = desktop.Window;
            w.ShowInTaskbar = false;
            w.ShowActivated = false;
            w.WindowStartupLocation = WindowStartupLocation.Manual;
            w.Left = -26000; w.Top = -26000;
            w.Width = 1140; w.Height = 736;
            w.Show();
            Pump(300);
            var r = desktop.Reader;
            Check(RenderOptions.ProcessRenderMode == System.Windows.Interop.RenderMode.SoftwareOnly,
                  "use process-local software rendering at startup");
            int resizes = 0;
            SizeChangedEventHandler changed = (sender,e) => resizes++;
            w.SizeChanged += changed;
            var initial = FramePixels();
            for (int i=0; i<8; i++) {
                Pump(150);
                if (!initial.SequenceEqual(FramePixels())) throw new Exception("Idle window changed during startup");
            }
            Check(resizes == 0 && r.Elapsed == 0 && w.IsVisible, "idle startup frame and geometry stable");
            w.SizeChanged -= changed;
            Check(r.Lines == 9 && r.Words > 40, "layout text");
            Check(Math.Abs(r.Duration - 60.0*r.Words/lib.rate)<.01, "speech time");
            Press("Next"); Press("Next");
            Check(r.Line == 2, "next paragraph");
            Snapshot("desktop");
            Press("Previous");
            Check(r.Line == 1, "previous paragraph");
            Press("Faster");
            Check(lib.rate == 210 && r.Line == 1, "speed keeps position");
            Press("Slower");
            Press("Restart");
            Check(r.Elapsed == 0, "home");
            Press("Mirror");
            Check(lib.mirror, "mirror");
            Press("Mirror");
            Press("Settings");
            desktop.Get<Slider>("GuideSlider").Value = 30;
            Check(lib.position == 30, "move band");
            Snapshot("options");
            desktop.Get<Slider>("GuideSlider").Value = 47;
            Press("CloseOptions");
            Press("Play");
            Check(desktop.Get<Border>("Counting").IsVisible, "countdown");
            Press("Play");
            Check(!desktop.Get<Border>("Counting").IsVisible, "cancel countdown");
            lib.countdown = false;
            Press("Play");
            Pump(2250);
            Check(desktop.Get<Grid>("Header").Opacity == 0 && desktop.Get<Grid>("Footer").Opacity == 0,
                  "focus mode fades only during playback");
            Press("Play");
            Pump(250);
            Check(desktop.Get<Grid>("Header").Opacity == 1 && desktop.Get<Grid>("Footer").Opacity == 1,
                  "pause restores controls");
            Check(r.Elapsed > .1, "real time playback");
            double then = r.Elapsed;
            Pump(100);
            Check(r.Elapsed == then,"pause");
            r.Seek(r.Duration-.1);
            Press("Play");
            Pump(300);
            Check(r.Ended && desktop.Get<TextBlock>("PlayLabel").Text == "重播", "stop at end");
            Press("Restart");
            Press("Library");
            Snapshot("shelf");
            Press("New");
            desktop.Get<TextBox>("NameBox").Text = "新稿";
            desktop.Get<TextBox>("Body").Text = "[章节：开场]\n**你好**，世界！\n[停顿2秒]\n[提示：切换PPT]\n第二段。";
            Pump(600);
            Check(Library.Load(path).Current.title == "新稿", "debounced save");
            Snapshot("editor");
            Press("Finish");
            Check(r.Words == 7 && r.Lines == 5,"ignore cues in word count");
            Check(Math.Abs(r.Duration - 6.1)<.001, "explicit pauses");
            Press("Next");
            int anchor = lib.Current.anchor;
            w.Width = 660; w.Height = 420;
            Pump(200);
            Check(lib.Current.anchor == anchor, "resize retains current text");
            Snapshot("compact");
            Press("Library");
            desktop.Get<TextBox>("Search").Text = "切换PPT";
            Check(desktop.Get<ListBox>("List").Items.Count == 1,"search content");
            Press("Choose");
            Check(lib.Current.title == "新稿","select search result");
            w.Opacity = 0;
            KeyPress(Key.F11);
            Check(w.WindowState == WindowState.Maximized && w.ResizeMode == ResizeMode.NoResize,"fullscreen");
            KeyPress(Key.Escape);
            Check(w.WindowState == WindowState.Normal && w.ResizeMode == ResizeMode.CanResize,"exit fullscreen");
            KeyPress(Key.Home);
            KeyPress(Key.PageDown);
            Check(r.Line == 1,"keyboard page down");
            KeyPress(Key.Space);
            Pump(200);
            KeyPress(Key.Space);
            Check(desktop.Get<TextBlock>("PlayLabel").Text == "继续","keyboard pause");
            w.Close();
            Check(Library.Load(path).Current.anchor == anchor && anchor > 0, "reopen at saved anchor");
            Check(File.Exists(path+".bak"), "backup on save");
        }

        [STAThread]
        public static int Main()
        {
            directory = Path.Combine(Path.GetTempPath(),"Juzhong-test-"+Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(directory);
            try {
                var app = Desktop.CreateApplication();
                app.ShutdownMode = ShutdownMode.OnExplicitShutdown;
                Roundtrip();
                WindowTest();
                app.Shutdown();
                Console.WriteLine("PASS: {0} Windows assertions",checks);
                return 0;
            } catch (Exception error) {
                Console.Error.WriteLine(error);
                return 1;
            } finally {
                foreach (string file in Directory.GetFiles(directory)) File.Delete(file);
                Directory.Delete(directory);
            }
        }
    }
}
