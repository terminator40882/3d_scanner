package de.scanraum;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.Arrays;
import java.util.function.Consumer;
import static java.lang.Math.*;

final class ModelView extends View {
    private final Hull h;
    private final Consumer<String> result;
    private final ScaleGestureDetector scale;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final int[] ids;
    private int first=-1,second=-1;
    private float yaw=.42f, pitch=.3f, zoom=1, lastX,lastY;
    private boolean moved;
    private int[] hit, pixels;
    private float[] depths;
    private Bitmap buffer;

    ModelView(Context context,Hull hull,Consumer<String> result) {
        super(context);
        h=hull;
        this.result=result;
        boolean[] surface=new boolean[h.color.length];
        hull.surfaces((x,y,z,f,i)->surface[i]=true);
        int count=0;
        for(boolean visible:surface) if(visible) count++;
        ids=new int[count];
        int k=0;
        for(int i=0;i<surface.length;i++) if(surface[i]) ids[k++]=i;
        scale=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector d) {
                moved=true;
                zoom=max(.4f,min(4f,zoom*d.getScaleFactor())); invalidate(); return true;
            }
        });
    }

    @Override protected void onDraw(Canvas canvas) {
        int n=h.n,w=min(720,getWidth()),height=w*getHeight()/max(1,getWidth());
        if(w==0||height==0) return;
        if(buffer==null || w!=buffer.getWidth() || height!=buffer.getHeight()) {
            buffer=Bitmap.createBitmap(w,height,Bitmap.Config.ARGB_8888);
            hit=new int[w*height]; pixels=new int[w*height]; depths=new float[w*height];
        }
        Arrays.fill(hit,-1); Arrays.fill(pixels,0xff0b1219); Arrays.fill(depths,-Float.MAX_VALUE);
        float unit=min(w,height)*zoom*.82f/n;
        int radius=max(1,(int)ceil(unit*.65f));
        float a=(float)cos(yaw),b=(float)sin(yaw),c=(float)cos(pitch),d=(float)sin(pitch);
        float mid=(n-1)*.5f;
        int x0=-1,y0=0,x1=-1,y1=0;
        for(int id:ids) {
            float x=id%n-mid,y=id/n%n-mid,z=id/(n*n)-mid;
            float depth=z*a-x*b;
            int u=round(w*.5f+(x*a+z*b)*unit),v=round(height*.5f-(y*c-depth*d)*unit);
            if(id==first) { x0=u; y0=v; }
            if(id==second) { x1=u; y1=v; }
            float distance=y*d+depth*c;
            int rgb=h.color[id];
            float light=max(.3f,min(1f,.68f+.6f*(distance+.4f*y)/n));
            int shade=0xff000000|((int)((50+(rgb>>16&255)*.7f)*light)<<16)|
                    ((int)((68+(rgb>>8&255)*.7f)*light)<<8)|(int)((75+(rgb&255)*.7f)*light);
            if(h.uncertain[id] || (!h.overhead && (id/n%n==h.high[1] || id/n%n==h.low[1]))) shade=0xffefa844;
            for(int j=max(0,v-radius);j<=min(height-1,v+radius);j++)
                for(int i=max(0,u-radius);i<=min(w-1,u+radius);i++) {
                    int p=j*w+i;
                    if(depths[p]>=distance) continue;
                    hit[p]=id; depths[p]=distance; pixels[p]=shade;
                }
        }
        buffer.setPixels(pixels,0,w,0,0,w,height);
        canvas.scale(getWidth()/(float)w,getHeight()/(float)height);
        canvas.drawBitmap(buffer,0,0,paint);
        paint.setColor(0xff79ffe0); paint.setStrokeWidth(3);
        if(first>=0) canvas.drawCircle(x0,y0,7,paint);
        if(second>=0) { canvas.drawLine(x0,y0,x1,y1,paint); canvas.drawCircle(x1,y1,7,paint); }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        scale.onTouchEvent(event);
        float x=event.getX(), y=event.getY();
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN) moved=false;
        if(event.getActionMasked()==MotionEvent.ACTION_MOVE && !scale.isInProgress()) {
            if(abs(x-lastX)+abs(y-lastY)>2) moved=true;
            yaw+=(x-lastX)*.009f; pitch+=(y-lastY)*.009f; invalidate();
        }
        if(event.getActionMasked()==MotionEvent.ACTION_UP && !moved && hit!=null) {
            int w=buffer.getWidth(),height=buffer.getHeight();
            int u=(int)(x*w/getWidth()),v=(int)(y*height/getHeight());
            if(u<0 || v<0 || u>=w || v>=height) return true;
            int p=hit[v*w+u];
            if(p>=0) {
                if(first<0 || second>=0) { first=p; second=-1; result.accept("Zweiten Punkt wählen"); }
                else {
                    second=p;
                    int n=h.n;
                    double dist=h.step*sqrt(pow(first%n-p%n,2)+pow(first/n%n-p/n%n,2)+pow(first/(n*n)-p/(n*n),2));
                    result.accept(String.format(java.util.Locale.GERMANY,"Abstand ≈ %.2f %s",dist,h.metric?"mm":"rel."));
                }
                invalidate();
            }
        }
        lastX=x; lastY=y;
        return true;
    }
}
