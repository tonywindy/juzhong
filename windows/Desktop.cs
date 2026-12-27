using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Shell;
using System.Windows.Threading;
using System.Windows.Markup;
using Ellipse = System.Windows.Shapes.Ellipse;
using Microsoft.Win32;

[assembly: AssemblyTitle("句中")]
[assembly: AssemblyVersion("1.0.1.0")]

namespace Juzhong
{
    public sealed class Desktop
    {
        public readonly Window Window;
        public readonly Reader Reader;
        public readonly Library Data;
        readonly string path;
        readonly DispatcherTimer autosave = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(450) };
        readonly DispatcherTimer idle = new DispatcherTimer { Interval = TimeSpan.FromSeconds(2) };
        readonly Stopwatch timer = new Stopwatch();
        double origin;
        int delay;
        bool full, loading, dirty, hidden;
        WindowState beforeFull;
        ResizeMode resize;
        Thickness normalBorder;
        string panel;
        readonly Brush mint = new SolidColorBrush(Color.FromRgb(115,220,183));
        readonly Brush muted = new SolidColorBrush(Color.FromRgb(197,206,206));
        [DllImport("kernel32.dll")] static extern uint SetThreadExecutionState(uint flags);

        internal static Application CreateApplication()
        {
            // Select the render path before WPF creates its first window. This setting
            // is local to Juzhong and does not change the user's display driver settings.
            RenderOptions.ProcessRenderMode = System.Windows.Interop.RenderMode.SoftwareOnly;
            return new Application();
        }

        [STAThread]
        public static void Main(string[] args)
        {
            bool first;
            using (var mutex = new Mutex(true, @"Local\Juzhong.Desktop",out first)) {
                if (!first) { MessageBox.Show("句中已经打开，请在现有窗口中导入稿件。","句中"); return; }
                try {
                    var app = CreateApplication();
                    string folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Juzhong");
                    string file = Path.Combine(folder,"library.json");
                    bool recovered;
                    Library lib = Library.LoadWithRecovery(file, out recovered);
                    if (recovered) MessageBox.Show("稿件库无法读取，已从备份恢复。损坏的原文件（如有）已保留在稿件目录。", "句中");
                    var desktop = new Desktop(lib,file);
                    if (args.Length > 0 && File.Exists(args[0])) desktop.Import(args[0]);
                    app.Run(desktop.Window);
                } catch (Exception ex) {
                    MessageBox.Show("无法打开句中。\n"+ex.Message+"\n稿件目录为 %LOCALAPPDATA%\\Juzhong。","句中", MessageBoxButton.OK,MessageBoxImage.Error);
                }
            }
        }

        public T Get<T>(string name) where T:class { return (T)Window.FindName(name); }
        void Click(string name, Action action)
        {
            var button = Get<Button>(name);
            button.Click += delegate { action(); };
            if (button.ToolTip != null)
                System.Windows.Automation.AutomationProperties.SetName(button,button.ToolTip.ToString());
        }

        public Desktop(Library data,string storage)
        {
            path = storage;
            Data = data;
            using (var xaml = Assembly.GetExecutingAssembly().GetManifestResourceStream("Window.xaml"))
                Window = (Window)XamlReader.Load(xaml);
            Window.Width = Math.Min(Window.Width,SystemParameters.WorkArea.Width * .9);
            Window.Height = Math.Min(Window.Height,SystemParameters.WorkArea.Height * .9);
            WindowChrome.SetWindowChrome(Window,new WindowChrome {
                CaptionHeight = 0, GlassFrameThickness = new Thickness(0), CornerRadius = new CornerRadius(0),
                ResizeBorderThickness = new Thickness(6), UseAeroCaptionButtons = false
            });
            normalBorder = Get<Border>("Frame").BorderThickness;
            Reader = new Reader(data);
            Get<Grid>("Stage").Children.Add(Reader);
            Reader.SizeChanged += delegate {
                if (timer.IsRunning && delay == 0) origin = Reader.Elapsed-timer.Elapsed.TotalSeconds;
                Update();
            };
            Reader.MouseLeftButtonDown += delegate { Pause(); };
            Reader.MouseWheel += (s,e) => Move(e.Delta > 0 ? -1 : 1,false);
            Get<Border>("Counting").MouseLeftButtonDown += delegate { Pause(); };
            Get<Grid>("Header").MouseLeftButtonDown += (s,e) => {
                if (e.ClickCount == 2) Maximize();
                else if (!full) Window.DragMove();
            };
            Click("Minimize",()=>Window.WindowState = WindowState.Minimized);
            Click("Maximize",Maximize);
            Click("Exit",Window.Close);
            Click("Full",Full);
            Click("Pin",Pin);
            Click("Play",Toggle);
            Click("Restart",Restart);
            Click("Next",()=>Move(1,true));
            Click("Previous",()=>Move(-1,true));
            Click("Slower",()=>Speed(-10));
            Click("Faster",()=>Speed(10));
            Click("Mirror",Mirror);
            Click("Speed",Options);
            Click("Settings",Options);
            Click("CloseOptions",ClosePanel);
            Click("Edit",Editor);
            Click("Finish",ClosePanel);
            Click("Library",Shelf);
            Click("CloseShelf",ClosePanel);
            Click("New",NewDraft);
            Click("Choose",Choose);
            Click("Open",Open);
            Click("Backup",()=>Export(true));
            Click("Export",()=>Export(false));
            Click("Mark",()=>Insert("**","重点","**"));
            Click("PauseMark",()=>Insert("[停顿","2","秒]"));
            Click("Cue",()=>Insert("[提示：","切换PPT","]"));
            Click("Chapter",()=>Insert("\n[章节：","章节名称","]\n"));
            Get<TextBox>("NameBox").TextChanged += Changed;
            Get<TextBox>("Body").TextChanged += Changed;
            Get<TextBox>("Search").TextChanged += delegate { Filter(); };
            Get<ListBox>("List").MouseDoubleClick += (s,e) => {
                if (ItemsControl.ContainerFromElement((ItemsControl)s,(DependencyObject)e.OriginalSource) != null) Choose();
            };
            foreach (string name in new[]{"FontSizeSlider","WidthSlider","GuideSlider","RateSlider"})
                Get<Slider>(name).ValueChanged += delegate { ApplyOptions(); };
            foreach (string name in new[]{"Delay","Quiet","Natural"})
                Get<CheckBox>(name).Click += delegate { ApplyOptions(); };
            var track = Get<Grid>("Track");
            track.MouseLeftButtonDown += (s,e) => { Pause(); track.CaptureMouse(); Scrub(e); };
            track.MouseMove += (s,e) => { if (track.IsMouseCaptured) Scrub(e); };
            track.MouseLeftButtonUp += delegate { track.ReleaseMouseCapture(); Schedule(); };
            track.SizeChanged += delegate { Update(); };
            Window.Loaded += delegate { Get<Grid>("Stage").Focus(); };
            idle.Tick += delegate { idle.Stop(); if (timer.IsRunning && Data.focus) Bars(true); };
            Window.MouseMove += delegate {
                if (hidden) Bars(false);
                idle.Stop();
                if (timer.IsRunning) idle.Start();
            };
            Window.PreviewKeyDown += KeyDown;
            Window.StateChanged += delegate {
                if (Window.WindowState == WindowState.Minimized) Pause();
                Get<Button>("Maximize").Content = Window.WindowState == WindowState.Maximized ? "\uE923" : "\uE922";
                Get<Border>("Frame").BorderThickness = !full && Window.WindowState == WindowState.Maximized
                    ? SystemParameters.WindowResizeBorderThickness : normalBorder;
            };
            autosave.Tick += delegate { autosave.Stop(); Save(); };
            Window.Closing += (s,e) => {
                Pause();
                autosave.Stop();
                if (!Save()) e.Cancel = MessageBox.Show(Window,"保存失败。仍要退出并放弃未保存的修改吗？","句中",
                    MessageBoxButton.YesNo,MessageBoxImage.Warning) != MessageBoxResult.Yes;
            };
            Refresh();
        }

        void Maximize()
        {
            if (full) { Full(); return; }
            Window.WindowState = Window.WindowState == WindowState.Maximized ? WindowState.Normal : WindowState.Maximized;
        }

        void Full()
        {
            if (!full) {
                beforeFull = Window.WindowState;
                resize = Window.ResizeMode;
                full = true;
                Window.WindowState = WindowState.Normal;
                Window.ResizeMode = ResizeMode.NoResize;
                Window.WindowState = WindowState.Maximized;
            } else {
                full = false;
                Window.WindowState = WindowState.Normal;
                Window.ResizeMode = resize;
                Window.WindowState = beforeFull;
            }
            Get<Button>("Full").Content = full ? "\uE73F" : "\uE740";
        }

        void Pin()
        {
            Window.Topmost = !Window.Topmost;
            Get<Button>("Pin").Foreground = Window.Topmost ? mint : muted;
        }

        void Mirror()
        {
            Data.mirror = !Data.mirror;
            Get<Button>("Mirror").Foreground = Data.mirror ? mint : muted;
            Reader.InvalidateVisual();
            Schedule();
        }

        void Scrub(MouseEventArgs e)
        {
            var track = Get<Grid>("Track");
            Reader.Seek(Reader.Duration * e.GetPosition(track).X/Math.Max(1,track.ActualWidth));
            Update();
        }

        static string Clock(double seconds)
        {
            var value = (long)Math.Max(0,Math.Floor(seconds));
            return String.Format("{0:00}:{1:00}",value/60,value%60);
        }

        void Refresh()
        {
            Window.Title = Data.Current.title + " · 句中";
            Get<TextBlock>("TitleText").Text = Data.Current.title;
            Get<Button>("Mirror").Foreground = Data.mirror ? mint : muted;
            Reader.Reflow();
            Update();
        }

        long lastClock = -1;
        void Update()
        {
            Get<TextBlock>("PlayLabel").Text = timer.IsRunning ? (delay > 0 ? "取消" : "暂停") :
                Reader.Ended ? "重播" : Reader.Elapsed > .01 ? "继续" : "开始";
            Get<TextBlock>("PlayIcon").Text = timer.IsRunning ? "\uE769" : "\uE768";
            Get<TextBlock>("Total").Text = Clock(Math.Ceiling(Reader.Duration));
            Get<Button>("Speed").Content = Data.rate + " 字/分";
            Progress();
        }

        void Progress()
        {
            if ((long)Reader.Elapsed != lastClock) {
                lastClock = (long)Reader.Elapsed;
                Get<TextBlock>("Elapsed").Text = Clock(Reader.Elapsed);
            }
            double w = Math.Max(0,Get<Grid>("Track").ActualWidth-12);
            double length = Reader.Duration > 0 ? w * Reader.Elapsed / Reader.Duration : 0;
            Get<Border>("Filled").Width = length+6;
            Get<Ellipse>("Thumb").Margin = new Thickness(length,0,0,0);
        }

        void Bars(bool hide)
        {
            if (hidden == hide) return;
            hidden = hide;
            foreach (var name in new[]{"Header","Footer"}) {
                var bar = Get<Grid>(name);
                bar.IsHitTestVisible = !hide;
                double from = bar.Opacity;
                bar.Opacity = hide ? 0 : 1;
                bar.BeginAnimation(UIElement.OpacityProperty,new DoubleAnimation(from,bar.Opacity,
                    TimeSpan.FromMilliseconds(175)) { FillBehavior = FillBehavior.Stop });
            }
        }

        public void Toggle()
        {
            if (timer.IsRunning) { Pause(); return; }
            if (String.IsNullOrWhiteSpace(Data.Current.text)) { Editor(); return; }
            if (Reader.Ended) Reader.Seek(0);
            origin = Reader.Elapsed;
            delay = Data.countdown ? 3 : 0;
            SetThreadExecutionState(0x80000002);
            timer.Restart();
            CompositionTarget.Rendering += Frame;
            if (Data.focus) idle.Start();
            Update();
            Frame(null,EventArgs.Empty);
        }

        void Frame(object sender,EventArgs e)
        {
            double t = timer.Elapsed.TotalSeconds;
            if (delay > 0) {
                if (t < delay) {
                    Get<Border>("Counting").Visibility = Visibility.Visible;
                    Get<TextBlock>("Count").Text = Math.Ceiling(delay-t).ToString();
                    return;
                }
                Get<Border>("Counting").Visibility = Visibility.Collapsed;
                origin -= delay;
                delay = 0;
                Update();
            }
            Reader.Seek(origin+t);
            Progress();
            if (Reader.Ended) Pause();
        }

        public void Pause()
        {
            timer.Stop();
            idle.Stop();
            CompositionTarget.Rendering -= Frame;
            SetThreadExecutionState(0x80000000);
            Get<Border>("Counting").Visibility = Visibility.Collapsed;
            Bars(false);
            Update();
            Schedule();
        }

        void Restart() { Pause(); Reader.Seek(0); Update(); }
        void Move(int direction,bool paragraph) { Pause(); Reader.Move(direction,paragraph); Update(); }

        void Speed(int delta)
        {
            Data.rate = Math.Max(30,Math.Min(600,Data.rate+delta));
            Reader.Retime();
            if (timer.IsRunning && delay == 0) origin = Reader.Elapsed-timer.Elapsed.TotalSeconds;
            else origin = Reader.Elapsed;
            Update();
            Schedule();
        }

        void Panel(string name)
        {
            Pause();
            panel = name;
            Get<Grid>("Home").IsEnabled = false;
            Get<Border>("Overlay").Visibility = Visibility.Visible;
            foreach (string p in new[]{"Shelf","Options","Editor"})
                Get<Border>(p).Visibility = p == panel ? Visibility.Visible : Visibility.Collapsed;
        }

        void ClosePanel()
        {
            if (!Save()) return;
            Get<Border>("Overlay").Visibility = Visibility.Collapsed;
            Get<Grid>("Home").IsEnabled = true;
            panel = null;
            Get<Grid>("Stage").Focus();
            Refresh();
        }

        void Options()
        {
            Panel("Options");
            loading = true;
            Get<Slider>("FontSizeSlider").Value = Data.font;
            Get<Slider>("WidthSlider").Value = Data.width;
            Get<Slider>("GuideSlider").Value = Data.position;
            Get<Slider>("RateSlider").Value = Data.rate;
            Get<CheckBox>("Delay").IsChecked = Data.countdown;
            Get<CheckBox>("Quiet").IsChecked = Data.focus;
            Get<CheckBox>("Natural").IsChecked = Data.natural;
            loading = false;
            ApplyOptions();
        }

        void ApplyOptions()
        {
            if (loading || panel != "Options") return;
            Data.font = (int)Get<Slider>("FontSizeSlider").Value;
            Data.width = (int)Get<Slider>("WidthSlider").Value;
            Data.position = (int)Get<Slider>("GuideSlider").Value;
            Data.rate = (int)Get<Slider>("RateSlider").Value;
            Data.countdown = Get<CheckBox>("Delay").IsChecked == true;
            Data.focus = Get<CheckBox>("Quiet").IsChecked == true;
            Data.natural = Get<CheckBox>("Natural").IsChecked == true;
            Get<TextBlock>("FontLabel").Text = "字号    " + Data.font;
            Get<TextBlock>("WidthLabel").Text = "文字宽度    " + Data.width + "%";
            Get<TextBlock>("GuideLabel").Text = "阅读位置    " + Data.position + "%";
            Get<TextBlock>("RateLabel").Text = "语速    " + Data.rate + " 字/分钟";
            Reader.Reflow();
            Update();
            Schedule();
        }

        void Shelf()
        {
            Panel("Shelf");
            Get<TextBox>("Search").Clear();
            Filter();
        }

        void Filter()
        {
            string query = Get<TextBox>("Search").Text.Trim();
            var list = Get<ListBox>("List");
            list.ItemsSource = Data.drafts.Where(d => !d.deleted && (d.title.IndexOf(query,StringComparison.OrdinalIgnoreCase)>=0
                || d.text.IndexOf(query,StringComparison.OrdinalIgnoreCase)>=0))
                .OrderByDescending(d => d.pinned).ThenByDescending(d => d.modified).ToList();
            list.SelectedItem = Data.Current;
            if (list.SelectedIndex < 0 && list.Items.Count > 0) list.SelectedIndex = 0;
        }

        void Choose()
        {
            var d = Get<ListBox>("List").SelectedItem as Draft;
            if (d == null) return;
            Data.selected = Data.drafts.IndexOf(d);
            ClosePanel();
        }

        void NewDraft()
        {
            Data.Add("未命名稿件","");
            Editor();
            Get<TextBox>("NameBox").Focus();
            Get<TextBox>("NameBox").SelectAll();
        }

        void Editor()
        {
            Panel("Editor");
            loading = true;
            Get<TextBox>("NameBox").Text = Data.Current.title;
            var body = Get<TextBox>("Body");
            body.Text = Data.Current.text;
            body.Focus();
            body.CaretIndex = Math.Min(Data.Current.anchor,body.Text.Length);
            loading = false;
            dirty = false;
            Get<TextBlock>("Saved").Text = "自动保存";
        }

        void Insert(string prefix,string fallback,string suffix)
        {
            var body = Get<TextBox>("Body");
            int start = body.SelectionStart;
            string middle = String.IsNullOrEmpty(body.SelectedText) ? fallback : body.SelectedText;
            body.SelectedText = prefix + middle + suffix;
            body.Select(start+prefix.Length,middle.Length);
            body.Focus();
        }

        void Changed(object sender,TextChangedEventArgs e)
        {
            if (loading || panel != "Editor") return;
            dirty = true;
            Get<TextBlock>("Saved").Text = "正在保存…";
            Schedule();
        }

        void Schedule() { autosave.Stop(); autosave.Start(); }

        bool Save()
        {
            autosave.Stop();
            try {
                if (panel == "Editor" && dirty) {
                    string name = Get<TextBox>("NameBox").Text.Trim();
                    string text = Get<TextBox>("Body").Text.Replace("\r\n","\n");
                    Library.Validate(name,text);
                    Data.Current.title = name.Length == 0 ? "未命名稿件" : name;
                    Data.Current.Revise(text);
                }
                Data.Save(path);
                dirty = false;
                if (panel == "Editor") Get<TextBlock>("Saved").Text = "已保存";
                return true;
            } catch (Exception ex) {
                if (panel == "Editor") Get<TextBlock>("Saved").Text = "未保存";
                MessageBox.Show(Window,"未能保存稿件。\n"+ex.Message,"句中");
                return false;
            }
        }

        void Open()
        {
            Pause();
            var file = new OpenFileDialog { Filter = "讲稿或句中备份|*.txt;*.json|文本文件|*.txt|句中备份|*.json" };
            if (file.ShowDialog(Window) == true) Import(file.FileName);
        }

        void Import(string source)
        {
            try { Data.Import(source); ClosePanel(); }
            catch (Exception ex) { MessageBox.Show(Window,"导入失败。\n"+ex.Message,"句中"); }
        }

        void Export(bool backup)
        {
            Pause();
            Draft draft = panel == "Shelf" ? Get<ListBox>("List").SelectedItem as Draft : Data.Current;
            if (!backup && draft == null) return;
            string name = backup ? "句中稿件" : new string(draft.title.Where(c => !Path.GetInvalidFileNameChars().Contains(c)).ToArray());
            var file = new SaveFileDialog { FileName = name, Filter = backup ? "句中备份|*.json" : "文本文件|*.txt",
                DefaultExt = backup ? ".json" : ".txt" };
            if (file.ShowDialog(Window) != true) return;
            try {
                if (String.Equals(file.FileName,path,StringComparison.OrdinalIgnoreCase))
                    throw new IOException("请另选位置，不要覆盖正在使用的稿件库。");
                Data.Export(file.FileName,backup,draft);
            } catch (Exception ex) { MessageBox.Show(Window,"导出失败。\n"+ex.Message,"句中"); }
        }

        void KeyDown(object sender,KeyEventArgs e)
        {
            if (panel != null) {
                if (e.Key == Key.Escape || (panel == "Editor" && e.Key == Key.S && Keyboard.Modifiers == ModifierKeys.Control)) {
                    ClosePanel(); e.Handled = true;
                } else if (panel == "Shelf" && e.Key == Key.Enter) { Choose(); e.Handled = true; }
                return;
            }
            e.Handled = true;
            if (Keyboard.Modifiers == ModifierKeys.Control) {
                switch (e.Key) {
                    case Key.O: Open(); break;
                    case Key.N: NewDraft(); break;
                    case Key.E: Editor(); break;
                    case Key.L: Shelf(); break;
                    case Key.T: Pin(); break;
                    case Key.S: Export(false); break;
                    default: e.Handled = false; break;
                }
                return;
            }
            if (Keyboard.Modifiers != ModifierKeys.None) { e.Handled = false; return; }
            switch (e.Key) {
                case Key.Space: if (!e.IsRepeat) Toggle(); break;
                case Key.M: if (!e.IsRepeat) Mirror(); break;
                case Key.Up: Speed(10); break;
                case Key.Down: Speed(-10); break;
                case Key.Left: Move(-1,false); break;
                case Key.Right: Move(1,false); break;
                case Key.PageUp: Move(-1,true); break;
                case Key.PageDown: Move(1,true); break;
                case Key.Home: Restart(); break;
                case Key.F11: if (!e.IsRepeat) Full(); break;
                case Key.Escape: Pause(); if (full) Full(); break;
                default: e.Handled = false; break;
            }
        }
    }
}
