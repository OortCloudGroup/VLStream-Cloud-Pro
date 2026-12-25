using System;
using System.IO;
using System.IO.Compression;
using System.Windows.Forms;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Collections.Generic;
using System.Diagnostics;
using System.Reflection;
using System.Security.Cryptography;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.Win32;
[assembly: AssemblyTitle("VLStream CMS 桌面版安装程序")]
[assembly: AssemblyProduct("VLStream CMS")]
[assembly: AssemblyVersion("0.1.2.0")]
[assembly: AssemblyCompany("OortCloud")]
class Setup : Form {
    const string Product="VLStream CMS";
    const string UninstallKey=@"Software\Microsoft\Windows\CurrentVersion\Uninstall\OortCloud.VLStreamCMS";
    static readonly string Local=Environment.GetEnvironmentVariable("LOCALAPPDATA");
    static readonly string Dir=Path.Combine(Local,"Programs",Product);
    static readonly string Data=Path.Combine(Local,Product);
    static readonly string Exe=Path.Combine(Dir,Product+".exe");
    static readonly string Removal=Path.Combine(Data,"Maintenance","Uninstall.exe");
    static readonly string[] Links={
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),Product+".lnk"),
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs),Product+".lnk")
    };
    static readonly bool remove=Path.GetFileName(Application.ExecutablePath).Equals("Uninstall.exe",StringComparison.OrdinalIgnoreCase);
    static bool quiet;
    static int exit=1;
    bool busy=false;
    Button action;
    string note;
    int progress;
    float scale;
    static void MainError(Exception ex){
        if(!quiet)MessageBox.Show(ex.Message,Product,MessageBoxButtons.OK,MessageBoxIcon.Error);
    }
    [STAThread] static int Main(string[] args){
        quiet=Array.Exists(args,x=>x=="/quiet");
        bool owner;
        using(var mutex=new Mutex(true,@"Local\OortCloud.VLStreamCMS.Setup",out owner)){
            try{
                if(!owner)throw new Exception("安装程序已经打开。");
                if(!Environment.Is64BitOperatingSystem||Environment.OSVersion.Version.Major<10)throw new Exception("请在 Windows 10 或 11 的 64 位电脑上运行。");
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                if(quiet){if(remove)Remove();else Install((p,n)=>{});return 0;}
                Application.Run(new Setup());
                return exit;
            }catch(Exception ex){MainError(ex);return 1;}
        }
    }
    static bool IsOurDir(string path){
        string id=Path.Combine(path,"desktop.id");
        return Directory.Exists(path)&&(File.GetAttributes(path)&FileAttributes.ReparsePoint)==0&&
          File.Exists(id)&&File.ReadAllText(id)=="VLStream-CMS-x64-v1"&&File.Exists(Path.Combine(path,"integrity.txt"));
    }
    static void CheckClosed(){
        if(!Directory.Exists(Dir))return;
        if(!IsOurDir(Dir))throw new Exception("安装目录中有其他文件，请先检查目录。"+Environment.NewLine+Dir);
        foreach(string name in new[]{Product+".exe",@"node\node.exe",@"jre\bin\java.exe",@"mysql\bin\mysqld.exe",@"redis\redis-server.exe",@"media\MediaServer.exe"}){
            string file=Path.Combine(Dir,name);
            if(!File.Exists(file))continue;
            try{using(File.Open(file,FileMode.Open,FileAccess.ReadWrite,FileShare.None)){}}
            catch(IOException){throw new Exception("请退出 VLStream CMS，等待本机服务关闭后重试。");}
        }
    }
    static string Child(string folder,string name){
        var full=Path.GetFullPath(Path.Combine(folder,name.Replace('/','\\')));
        if(!full.StartsWith(folder+"\\",StringComparison.OrdinalIgnoreCase)||name.Contains(":")||name.Contains("..")||Path.IsPathRooted(name))
            throw new InvalidDataException("无效的安装文件路径。");
        for(var parent=Directory.GetParent(full);parent!=null&&!parent.FullName.Equals(folder,StringComparison.OrdinalIgnoreCase);parent=parent.Parent)
            if(parent.Exists&&(parent.Attributes&FileAttributes.ReparsePoint)!=0)throw new Exception("安装目录中含有重定向目录。");
        return full;
    }
    static void Shortcuts(bool create){
        dynamic shell=Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell"));
        foreach(string link in Links){
            if(!File.Exists(link)&&!create)continue;
            if(create)Directory.CreateDirectory(Path.GetDirectoryName(link));
            dynamic shortcut=shell.CreateShortcut(link);
            if(File.Exists(link)&&!String.Equals((string)shortcut.TargetPath,Exe,StringComparison.OrdinalIgnoreCase))continue;
            if(!create){File.Delete(link);continue;}
            shortcut.TargetPath=Exe;
            shortcut.WorkingDirectory=Dir;
            shortcut.IconLocation=Path.Combine(Dir,"VLStream.ico")+",0";
            shortcut.Description=Product;
            shortcut.Save();
        }
    }
    static void Register(){
        Directory.CreateDirectory(Path.GetDirectoryName(Removal));
        File.Copy(Path.Combine(Dir,"Uninstall.exe"),Removal,true);
        using(var key=Registry.CurrentUser.CreateSubKey(UninstallKey)){
            key.SetValue("DisplayName",Product);
            key.SetValue("DisplayVersion","0.1.2");
            key.SetValue("DisplayIcon",Exe);
            key.SetValue("Publisher","OortCloud");
            key.SetValue("InstallLocation",Dir);
            key.SetValue("UninstallString","\""+Removal+"\"");
            key.SetValue("NoModify",1);key.SetValue("NoRepair",1);
        }
        Shortcuts(true);
    }
    static void RemoveFiles(string folder){
        // Only paths in our own installation manifest. User data and foreign files stay untouched.
        if(!IsOurDir(folder))throw new Exception("找不到可安全卸载的程序目录。");
        string index=Path.Combine(folder,"integrity.txt");
        var dirs=new SortedSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach(var line in File.ReadAllLines(index)){
            if(line.Length<67)continue;
            string file=Child(folder,line.Substring(66));
            if(File.Exists(file))File.Delete(file);
            for(var d=Path.GetDirectoryName(file);d!=folder;d=Path.GetDirectoryName(d))dirs.Add(d);
        }
        File.Delete(index);
        foreach(string d in dirs.Reverse())if(Directory.Exists(d)&&Directory.GetFileSystemEntries(d).Length==0)Directory.Delete(d);
        if(Directory.GetFileSystemEntries(folder).Length==0)Directory.Delete(folder);
    }
    static void Remove(){
        if(!Application.ExecutablePath.Equals(Removal,StringComparison.OrdinalIgnoreCase))throw new Exception("请从 Windows「已安装的应用」中卸载。");
        CheckClosed();
        if(Directory.Exists(Dir))RemoveFiles(Dir);
        Shortcuts(false);
        Registry.CurrentUser.DeleteSubKeyTree(UninstallKey,false);
    }
    static void Install(Action<int,string> update){
        CheckClosed();
        if(new DriveInfo(Path.GetPathRoot(Dir)).AvailableFreeSpace<6L*1024*1024*1024)throw new Exception("请在系统盘预留至少 6 GB 空间。");
        Directory.CreateDirectory(Path.GetDirectoryName(Dir));
        string suffix=Guid.NewGuid().ToString("N");
        string temp=Dir+".new-"+suffix;
        string prev=Dir+".previous-"+suffix;
        var made=new List<string>();
        try{
            using(var input=File.OpenRead(Application.ExecutablePath))
            using(var zip=new ZipArchive(input,ZipArchiveMode.Read)){
                var expected=new Dictionary<string,string>(StringComparer.OrdinalIgnoreCase);
                using(var reader=new StreamReader(zip.GetEntry("integrity.txt").Open())){
                    string line;
                    while((line=reader.ReadLine())!=null)expected.Add(line.Substring(66),line.Substring(0,64));
                }
                if(zip.Entries.Count!=expected.Count+1||!expected.ContainsKey("VLStream CMS.exe")||!expected.ContainsKey("cms/backend/vls-stream.jar")||!expected.ContainsKey("devices/devices.jar")||!expected.ContainsKey("devices/initialize.sql")||!expected.ContainsKey("media/MediaServer.exe"))throw new InvalidDataException("安装文件不完整。");
                long done=0,total=0;
                foreach(var f in zip.Entries)total+=f.Length;
                int prevProgress=-1;
                var buf=new byte[262144];
                foreach(var entry in zip.Entries){
                    var target=Child(temp,entry.FullName);
                    Directory.CreateDirectory(Path.GetDirectoryName(target));
                    using(var source=entry.Open())
                    using(var dst=new FileStream(target,FileMode.CreateNew,FileAccess.Write,FileShare.None))
                    using(var hash=SHA256.Create()){
                        made.Add(target);
                        for(int count;(count=source.Read(buf,0,buf.Length))>0;){
                            dst.Write(buf,0,count);hash.TransformBlock(buf,0,count,buf,0);
                            done+=count;
                            int p=(int)(done*97/total);
                            if(p!=prevProgress){update(p,"正在安装并校验文件");prevProgress=p;}
                        }
                        hash.TransformFinalBlock(buf,0,0);
                        if(entry.FullName!="integrity.txt"&&!String.Equals(expected[entry.FullName],BitConverter.ToString(hash.Hash).Replace("-",""),StringComparison.OrdinalIgnoreCase))
                            throw new InvalidDataException("文件校验失败，请重新下载安装包。");
                    }
                }
            }
            update(98,"正在创建快捷方式");
            CheckClosed();
            if(Directory.Exists(Dir))Directory.Move(Dir,prev);
            try{
                Directory.Move(temp,Dir);
                Register();
            }catch{
                if(IsOurDir(Dir))RemoveFiles(Dir);
                if(Directory.Exists(prev)){Directory.Move(prev,Dir);Register();}
                else{Shortcuts(false);Registry.CurrentUser.DeleteSubKeyTree(UninstallKey,false);}
                throw;
            }
            if(Directory.Exists(prev))RemoveFiles(prev);
            update(100,"安装完成");
        }finally{
            if(Directory.Exists(temp)){
                foreach(string f in made)if(File.Exists(f))File.Delete(f);
                foreach(string folder in new SortedSet<string>(Directory.GetDirectories(temp,"*",SearchOption.AllDirectories)).Reverse())
                    if(Directory.GetFileSystemEntries(folder).Length==0)Directory.Delete(folder);
                if(Directory.GetFileSystemEntries(temp).Length==0)Directory.Delete(temp);
            }
        }
    }
    public Setup(){
        Text=remove?"卸载 VLStream CMS":"VLStream CMS 安装";
        Icon=Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        StartPosition=FormStartPosition.CenterScreen;
        FormBorderStyle=FormBorderStyle.FixedSingle;MaximizeBox=false;DoubleBuffered=true;
        AutoScaleMode=AutoScaleMode.None;
        using(var g=CreateGraphics())scale=Math.Min(g.DpiX/96f,(Screen.PrimaryScreen.WorkingArea.Height-70)/504f);
        ClientSize=new Size(Px(420),Px(504));
        action=new Button{Text=remove?"确认卸载":(IsOurDir(Dir)?"重新安装":"立即安装"),FlatStyle=FlatStyle.Flat,
          Location=new Point(Px(57),Px(329)),Size=new Size(Px(306),Px(50)),BackColor=Color.FromArgb(15,94,239),ForeColor=Color.White,
          Font=new Font("Microsoft YaHei UI",17*scale,FontStyle.Bold,GraphicsUnit.Pixel),Cursor=Cursors.Hand};
        action.FlatAppearance.BorderSize=0;
        using(var p=new GraphicsPath()){
            int radius=Px(20);var r=action.Size;
            p.AddArc(0,0,radius,radius,180,90);p.AddArc(r.Width-radius,0,radius,radius,270,90);
            p.AddArc(r.Width-radius,r.Height-radius,radius,radius,0,90);p.AddArc(0,r.Height-radius,radius,radius,90,90);p.CloseFigure();
            action.Region=new Region(p);
        }
        action.Click+=Begin;Controls.Add(action);AcceptButton=action;
        FormClosing+=(s,e)=>{if(busy)e.Cancel=true;};
        note=remove?"将保留本机账户、数据和配置":"智能视频管理桌面端";
    }
    int Px(int n){return (int)Math.Round(n*scale);}
    async void Begin(object sender,EventArgs e){
        if(busy)return;
        busy=true;action.Hide();Invalidate();
        try{
            if(remove){note="正在卸载应用";await Task.Run((Action)Remove);}
            else{
                await Task.Run(()=>Install((p,s)=>BeginInvoke(new Action(()=>{progress=p;note=s;Invalidate();}))));
                Process.Start(new ProcessStartInfo(Exe){WorkingDirectory=Dir,UseShellExecute=false});
            }
            exit=0;busy=false;
            if(remove)MessageBox.Show("已卸载 VLStream CMS。本机数据已保留。",Product);
            Close();
        } catch(Exception ex) {
            busy=false;MainError(ex);progress=0;note="请检查后重试";action.Show();Invalidate();
        }
    }
    void LabelAt(Graphics g,string s,float y,float size,Color color,bool bold=false){
        using(var f=new Font(bold?"Segoe UI":"Microsoft YaHei UI",size,bold?FontStyle.Bold:FontStyle.Regular,GraphicsUnit.Pixel))
        using(var brush=new SolidBrush(color))
        using(var fmt=new StringFormat{Alignment=StringAlignment.Center,LineAlignment=StringAlignment.Center})
          g.DrawString(s,f,brush,new RectangleF(0,y-24,420,48),fmt);
    }
    protected override void OnPaint(PaintEventArgs e){
        var g=e.Graphics;g.SmoothingMode=SmoothingMode.AntiAlias;g.ScaleTransform(scale,scale);
        using(var bg=new LinearGradientBrush(new Rectangle(0,0,420,505),Color.FromArgb(230,241,255),Color.White,76))g.FillRectangle(bg,0,0,420,505);
        using(var w=new GraphicsPath()){
            w.AddBezier(0,433,130,444,294,390,420,403);w.AddLine(420,403,420,504);w.AddLine(420,504,0,504);w.CloseFigure();
            using(var b=new SolidBrush(Color.FromArgb(230,241,255)))g.FillPath(b,w);
            w.Reset();w.AddBezier(0,470,132,386,290,457,420,485);w.AddLine(420,485,420,504);w.AddLine(420,504,0,504);w.CloseFigure();
            using(var b=new SolidBrush(Color.FromArgb(210,230,255)))g.FillPath(b,w);g.DrawPath(Pens.White,w);
        }
        Mark.Draw(g,144,80,132);
        LabelAt(g,Product,226,36,Color.FromArgb(15,32,63),true);
        LabelAt(g,note,273,16,Color.FromArgb(73,96,129));
        if(busy){
            g.FillRectangle(Brushes.White,57,341,306,6);
            using(var b=new SolidBrush(Color.FromArgb(22,97,237)))g.FillRectangle(b,57,341,progress*306/100,6);
            LabelAt(g,progress+"%",375,14,Color.FromArgb(28,76,168));
        }
        LabelAt(g,"Windows 64 位   ·   v0.1.2",472,13,Color.FromArgb(65,90,128));
    }
}
