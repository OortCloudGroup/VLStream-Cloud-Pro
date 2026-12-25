using System;
using System.IO;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;

class Mark {
    static LinearGradientBrush Gradient(RectangleF bounds, Color a, Color b, Color c, float angle) {
        var brush=new LinearGradientBrush(bounds,a,c,angle);
        brush.InterpolationColors=new ColorBlend { Colors=new[]{a,b,c}, Positions=new[]{0f,.48f,1f} };
        return brush;
    }
    public static void Draw(Graphics g, float x, float y, float size) {
        var state=g.Save();
        g.TranslateTransform(x,y);g.ScaleTransform(size/104f,size/104f);
        g.SmoothingMode=SmoothingMode.AntiAlias;
        using(var p=new GraphicsPath()) {
            p.AddBezier(4,14,1,8,3,6,9,6);p.AddLine(9,6,21,6);
            p.AddBezier(21,6,25,6,27,8,29,12);p.AddLine(29,12,51,61);
            p.AddLine(51,61,48,70);p.AddLine(48,70,35,70);
            p.AddBezier(35,70,31,70,28,67,26,62);p.CloseFigure();
            using(var brush=Gradient(p.GetBounds(),Color.FromArgb(119,211,255),Color.FromArgb(25,106,250),Color.FromArgb(15,63,209),61))g.FillPath(brush,p);
            p.Reset();p.AddBezier(27,65,32,68,34,63,37,57);p.AddLine(37,57,60,8);
            p.AddBezier(60,8,62,4,64,2,70,2);p.AddLine(70,2,81,2);
            p.AddBezier(81,2,86,2,87,5,85,9);p.AddLine(85,9,58,63);
            p.AddBezier(58,63,56,68,53,70,49,70);p.AddLine(49,70,35,70);
            p.AddBezier(35,70,31,70,29,69,27,65);p.CloseFigure();
            using(var brush=Gradient(p.GetBounds(),Color.FromArgb(13,70,240),Color.FromArgb(61,197,255),Color.FromArgb(33,101,247),115))g.FillPath(brush,p);
            p.Reset();p.AddLine(78,33,96,23);p.AddBezier(96,23,99,21,101,22,101,26);
            p.AddLine(101,26,101,50);p.AddBezier(101,50,101,54,99,55,96,53);
            p.AddLine(96,53,78,43);p.CloseFigure();
            using(var brush=new SolidBrush(Color.FromArgb(29,102,244)))g.FillPath(brush,p);
        }
        g.Restore(state);
    }
#if MAKEICON
    static void Main(string[] args) {
        int[] scales={16,24,32,48,64,128,256};
        using(var w=new BinaryWriter(File.Create(args[0]))) {
            w.Write((ushort)0);w.Write((ushort)1);w.Write((ushort)scales.Length);
            var offset=6+16*scales.Length;var blobs=new byte[scales.Length][];
            for(int i=0;i<scales.Length;i++){
                var n=scales[i];
                using(var b=new Bitmap(n,n))using(var g=Graphics.FromImage(b))using(var s=new MemoryStream()){
                    Draw(g,0,n*.15f,n);b.Save(s,ImageFormat.Png);blobs[i]=s.ToArray();
                }
                w.Write((byte)n);w.Write((byte)n);w.Write((ushort)0);w.Write((ushort)1);w.Write((ushort)32);
                w.Write(blobs[i].Length);w.Write(offset);offset+=blobs[i].Length;
            }
            foreach(var blob in blobs)w.Write(blob);
        }
    }
#endif
}
