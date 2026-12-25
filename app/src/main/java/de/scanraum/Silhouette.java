package de.scanraum;

import java.util.Arrays;

/** Square, centre-cropped input. Sample the surround, keep the central component. */
final class Silhouette {
    final int size;
    final boolean[] mask;
    final int[] pixels;
    int x0, y0, x1, y1;
    double sharpness, area;
    String issue = "";

    private static int distance(int a, int b) {
        return Math.max(Math.abs((a & 255) - (b & 255)),
            Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)),
                Math.abs((a >> 16 & 255) - (b >> 16 & 255))));
    }

    Silhouette(int[] rgb, int n) {
        pixels = rgb;
        size = n;
        mask = new boolean[n*n];
        int[] border = new int[n*4];
        int pad = n/20;
        for (int i=0; i<n; i++) {
            border[4*i] = rgb[pad*n+i];
            border[4*i+1] = rgb[(n-1-pad)*n+i];
            border[4*i+2] = rgb[i*n+pad];
            border[4*i+3] = rgb[i*n+n-1-pad];
        }
        int[] samples = new int[border.length];
        int background = 0;
        for (int bit=0; bit<=16; bit+=8) {
            for (int i=0; i<border.length; i++) samples[i] = border[i] >> bit & 255;
            Arrays.sort(samples);
            background |= samples[samples.length/2] << bit;
        }
        for (int i=0; i<border.length; i++) samples[i] = distance(background,border[i]);
        Arrays.sort(samples);
        int noise = samples[samples.length*3/4];
        int threshold = Math.max(26, noise * 2 + 10);
        if (noise > 40) issue = "Ruhigeren Hintergrund wählen";
        boolean[] raw = new boolean[n*n];
        for (int i=0; i<raw.length; i++) raw[i] = distance(background,rgb[i]) > threshold;
        // A 3x3 majority removes single noisy pixels without filling larger holes.
        boolean[] candidate = new boolean[n*n];
        for (int y=1; y<n-1; y++) for (int x=1; x<n-1; x++) {
            int k=y*n+x, votes=0;
            for (int j=-n; j<=n; j+=n)
                for (int i=-1; i<=1; i++) if (raw[k+j+i]) votes++;
            candidate[k] = votes >= 5;
        }
        int[] queue = new int[n*n];
        double best = 0;
        int[] offsets = {-1,1,-n,n};
        for (int seed=0; seed<raw.length; seed++) {
            if (!candidate[seed]) continue;
            int count=1, nearest=n*n;
            queue[0]=seed;
            candidate[seed]=false;
            for (int j=0; j<count; j++) {
                int k=queue[j], x=k%n-n/2, y=k/n-n/2;
                nearest=Math.min(nearest,x*x+y*y);
                for (int d: offsets) if (candidate[k+d]) {
                    candidate[k+d]=false;
                    queue[count++]=k+d;
                }
            }
            double score=count/(1.0+100.0*nearest/(n*n));
            if (score <= best) continue;
            best=score;
            Arrays.fill(mask,false);
            for (int i=0; i<count; i++) mask[queue[i]]=true;
            area=(double)count/(n*n);
        }
        x0=y0=n;
        int edges=0;
        for (int i=0; i<mask.length; i++) if (mask[i]) {
            int x=i%n, y=i/n;
            x0=Math.min(x,x0); x1=Math.max(x,x1);
            y0=Math.min(y,y0); y1=Math.max(y,y1);
            for (int d: offsets) if (!mask[i+d]) {
                sharpness += distance(rgb[i],rgb[i+d]);
                edges++;
            }
        }
        sharpness /= Math.max(1,edges);
        if (area<0.008) issue="Objekt näher und kontrastreich aufnehmen";
        else if (x0<3 || y0<3 || x1>=n-3 || y1>=n-3) issue="Mehr Abstand zum Rand lassen";
        else if (sharpness<12) issue="Ruhig halten und scharfstellen";
    }

    int width() { return x1-x0+1; }
    int height() { return y1-y0+1; }

    /** Centreline of a horizontal, near-normal lid view. Reject ambiguous borders. */
    static double lidScale(int[] image, int n) {
        int[][] edges = new int[4][21];
        for (int side=0; side<4; side++) {
            boolean horizontal=side<2;
            for (int sample=0; sample<21; sample++) {
                int across=n*(30+sample*2)/100;
                int strongest=28, where=-1;
                for (int i=n/40; i<n*(horizontal?23:32)/100; i++) {
                    int axis=side%2==0?i:n-1-i;
                    int k=horizontal?across*n+axis:axis*n+across;
                    int step=horizontal?1:n;
                    int contrast=distance(image[k-step],image[k+step]);
                    if (contrast>strongest) { strongest=contrast; where=axis; }
                }
                edges[side][sample]=where;
            }
            Arrays.sort(edges[side]);
            if (edges[side][3]<0 || edges[side][17]-edges[side][3]>n*0.018) return 0;
        }
        double w=edges[1][10]-edges[0][10], h=edges[3][10]-edges[2][10];
        if (Math.abs(w/h-312.6/221.2)>0.025 || w<n*.66) return 0;
        return (312.6/w+221.2/h)/2;
    }
}
