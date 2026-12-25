package de.scanraum;

import java.util.List;
import java.util.function.IntConsumer;
import static java.lang.Math.*;

/** Calibrated scale, weak perspective: camera distance must stay constant. */
final class Hull {
    static final class View {
        final Silhouette photo;
        final double azimuth, elevation, c, s, tilt, up;
        final boolean flipped;
        View(Silhouette photo, double azimuth, double elevation, boolean flipped) {
            this.photo=photo;
            this.azimuth=azimuth;
            this.elevation=elevation;
            this.flipped=flipped;
            c=cos(toRadians(azimuth)); s=sin(toRadians(azimuth));
            tilt=sin(toRadians(elevation)); up=cos(toRadians(elevation));
        }

        int project(double x,double y,double z) {
            double u=c*x+s*z, v=up*y+tilt*(s*x-c*z);
            // Turning around the first camera's horizontal axis also inverts
            // the effective image plane when expressed in object coordinates.
            if(flipped) { u=-u; v=-v; }
            int i=(int)round((photo.x0+photo.x1)*.5+u*photo.size);
            int j=(int)round((photo.y0+photo.y1)*.5-v*photo.size);
            return i<0 || j<0 || i>=photo.size || j>=photo.size ? -1 : j*photo.size+i;
        }
    }

    final int n;
    final double step;
    final boolean metric;
    final int[] color;
    final boolean[] uncertain;
    final int[] low,high;
    int count, weak;
    final int directions;
    final boolean overhead;

    static int coverage(List<View> views) {
        int bits=0;
        for (View v:views) if (abs(v.elevation)<65)
            bits|=1<<floorMod((int)round(v.azimuth/15),24);
        return bits;
    }

    Hull(List<View> views,int n,double fieldMm,IntConsumer progress) {
        if (views.size()<3) throw new IllegalArgumentException("Mindestens drei Ansichten aufnehmen");
        int bits=coverage(views);
        directions=Integer.bitCount(bits);
        overhead=views.stream().anyMatch(v->abs(v.elevation)>70);
        if (Integer.bitCount((bits | bits>>12)&4095)<3)
            throw new IllegalArgumentException("Mehr unterschiedliche Seiten aufnehmen");
        this.n=n;
        metric=fieldMm>0;
        double extent=0;
        for (View v:views) extent=max(extent,(double)max(v.photo.width(),v.photo.height())/v.photo.size);
        double span=min(1.0,extent*1.12);
        step=span*(metric?fieldMm:1)/n;
        color=new int[n*n*n];
        uncertain=new boolean[color.length];
        low=new int[]{n,n,n}; high=new int[3];
        long deadline=System.nanoTime()+170_000_000_000L;
        double centre=(n-1)*.5;
        // Never vote away a unique direction, especially a top view into a bore.
        boolean[] redundant=new boolean[views.size()];
        for(int i=0;i<views.size();i++) {
            View a=views.get(i);
            int neighbours=0;
            for(View b:views) if(a!=b && abs(a.elevation-b.elevation)<5 &&
                    abs(IEEEremainder(a.azimuth-b.azimuth,360))<6) neighbours++;
            redundant[i]=neighbours>=2;
        }
        for(int k=0;k<n;k++) {
            if (Thread.currentThread().isInterrupted() || System.nanoTime()>deadline)
                throw new IllegalStateException("Zeitlimit erreicht. Qualität reduzieren.");
            double z=(k-centre)*span/n;
            for (int j=0;j<n;j++) {
                double y=(j-centre)*span/n;
                next: for (int i=0;i<n;i++) {
                    double x=(i-centre)*span/n;
                    int misses=0,best=0;
                    double closest=-2;
                    for (int index=0;index<views.size();index++) {
                        View v=views.get(index);
                        int p=v.project(x,y,z);
                        if (p<0 || !v.photo.mask[p]) {
                            if (!redundant[index] || ++misses>1) continue next;
                        } else {
                            double near=(z*v.c-x*v.s)*v.up+y*v.tilt;
                            if (near>closest) {
                                closest=near;
                                best=v.photo.pixels[p];
                            }
                        }
                    }
                    int id=id(i,j,k);
                    color[id]=best|0xff000000;
                    uncertain[id]=misses>0;
                }
            }
            progress.accept((k+1)*95/n);
        }
        // Strip disconnected specks; do not close gaps or infer symmetric features.
        int[] component=new int[color.length];
        int[] group=new int[color.length];
        int[] delta={-1,1,-n,n,-n*n,n*n};
        int largest=0, keep=0;
        for (int a=0;a<color.length;a++) {
            if (group[a]!=0 || color[a]==0) continue;
            int len=1;
            component[0]=a;
            group[a]=a+1;
            for (int b=0;b<len;b++) {
                int id=component[b];
                for(int d:delta) {
                    int other=id+d;
                    if (other<0 || other>=color.length || group[other]!=0 || color[other]==0) continue;
                    if (abs(d)==1 && id/n!=other/n || abs(d)==n && id/(n*n)!=other/(n*n)) continue;
                    group[other]=a+1;
                    component[len++]=other;
                }
            }
            if (len>largest) {
                largest=len;
                keep=a+1;
            }
        }
        if (largest<8) throw new IllegalArgumentException("Keine gemeinsame Form. Aufnahmen und Ausrichtung prüfen.");
        for(int id=0;id<color.length;id++) {
            if(group[id]!=keep) { color[id]=0; continue; }
            color[id]|=0xff000000;
            int x=id%n,y=id/n%n,z=id/(n*n);
            low[0]=min(low[0],x); low[1]=min(low[1],y); low[2]=min(low[2],z);
            high[0]=max(high[0],x); high[1]=max(high[1],y); high[2]=max(high[2],z);
            count++;
            if(uncertain[id]) weak++;
        }
        progress.accept(100);
    }

    int id(int x,int y,int z) { return x+n*(y+n*z); }
    double dimension(int i) { return step*(high[i]-low[i]+1); }
    float position(int index) { return (float)((index-n*.5)*step); }

    interface Surface { void accept(int x,int y,int z,int face,int id); }
    void surfaces(Surface surface) {
        for(int id=0;id<color.length;id++) if(color[id]!=0) {
            int x=id%n,y=id/n%n,z=id/(n*n);
            if(x==0 || color[id-1]==0) surface.accept(x,y,z,0,id);
            if(x==n-1 || color[id+1]==0) surface.accept(x,y,z,1,id);
            if(y==0 || color[id-n]==0) surface.accept(x,y,z,2,id);
            if(y==n-1 || color[id+n]==0) surface.accept(x,y,z,3,id);
            if(z==0 || color[id-n*n]==0) surface.accept(x,y,z,4,id);
            if(z==n-1 || color[id+n*n]==0) surface.accept(x,y,z,5,id);
        }
    }
}
