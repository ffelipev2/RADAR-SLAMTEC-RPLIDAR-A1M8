package cl.felipe.rplidar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import java.util.Locale;

public final class RadarView extends View {
    public static final int BG = Color.rgb(8,15,25), PANEL = Color.rgb(16,29,43),
        TEXT = Color.rgb(227,237,245), MUTED = Color.rgb(131,153,174),
        GREEN = Color.rgb(69,226,176), RED = Color.rgb(255,109,126), AMBER = Color.rgb(255,197,107);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Scan scan;
    private double range = 6000, threshold = 500;
    private int rotation;
    private String caption = "CONECTA EL LIDAR PARA COMENZAR";
    private boolean synthetic, paused;
    public RadarView(Context context) { super(context); setContentDescription("Radar LiDAR de 360 grados"); }
    public void frame(Scan scan, double range, int rotation, double threshold, String caption, boolean synthetic, boolean paused) {
        this.scan=scan; this.range=range; this.rotation=rotation; this.threshold=threshold;
        this.caption=caption; this.synthetic=synthetic; this.paused=paused; invalidate();
    }
    public Bitmap capture() {
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1,getWidth()), Math.max(1,getHeight()), Bitmap.Config.ARGB_8888);
        draw(new Canvas(bitmap)); return bitmap;
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas); canvas.drawColor(BG);
        float density = getResources().getDisplayMetrics().density;
        float width=getWidth(), height=getHeight(), cx=width/2, cy=height/2;
        float radius=Math.max(20,Math.min(width,height)/2-34*density);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setStrokeWidth(density); paint.setTextSize(10*density);
        for (int i=1;i<=4;i++) {
            float r=radius*i/4;
            paint.setStyle(Paint.Style.STROKE); paint.setColor(Color.rgb(33,56,74));
            canvas.drawCircle(cx,cy,r,paint);
            paint.setStyle(Paint.Style.FILL); paint.setColor(MUTED);
            String text = range<=1000 ? number(range*i/40)+" cm" : number(range*i/4000)+" m";
            canvas.drawText(text,cx+5*density,cy-r+12*density,paint);
        }
        for(int angle=0;angle<360;angle+=30) {
            double a=Math.toRadians(angle);
            float x=cx+radius*(float)Math.sin(a), y=cy-radius*(float)Math.cos(a);
            paint.setColor(Color.rgb(24,42,59)); canvas.drawLine(cx,cy,x,y,paint);
            String text=angle+"°";
            float tx=cx+(radius+18*density)*(float)Math.sin(a), ty=cy-(radius+18*density)*(float)Math.cos(a);
            paint.setColor(MUTED); canvas.drawText(text,tx-paint.measureText(text)/2,ty+3*density,paint);
        }
        paint.setStyle(Paint.Style.STROKE); paint.setColor(Color.rgb(112,56,69));
        canvas.drawCircle(cx,cy,(float)(radius*Math.min(1,threshold/range)),paint);
        paint.setStyle(Paint.Style.FILL);
        if(scan!=null) for(Scan.Point point:scan.points) {
            if(point.distance>range) continue;
            double a=Math.toRadians(point.angle+rotation), r=point.distance/range*radius;
            paint.setColor(point.distance<threshold?RED:GREEN);
            canvas.drawCircle(cx+(float)(r*Math.sin(a)),cy-(float)(r*Math.cos(a)),(range<=1000?1.2f:2f)*density,paint);
        }
        paint.setColor(TEXT); canvas.drawCircle(cx,cy,4*density,paint);
        paint.setColor(GREEN); canvas.drawLine(cx,cy-7*density,cx,cy-15*density,paint);
        paint.setTextSize(10*density); paint.setColor(synthetic||paused?AMBER:MUTED);
        String label=caption+(paused?" · VISTA PAUSADA":"");
        canvas.drawText(label,10*density,17*density,paint);
        if(range<=1000) {
            paint.setColor(MUTED); paint.setTextSize(9*density);
            canvas.drawText("DETALLE CERCANO · radio "+number(range/10)+" cm",10*density,height-8*density,paint);
        }
    }
    private static String number(double n) { return String.format(Locale.ROOT,"%s",n==Math.rint(n)?Long.toString((long)n):Double.toString(n)); }
}
