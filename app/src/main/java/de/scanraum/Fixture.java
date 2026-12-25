package de.scanraum;

/** Orthographic reference images of a 60 x 40 mm spacer with a 16 mm bore. */
final class Fixture {
    static int[] image(int n,boolean top) {
        int[] pixels=new int[n*n];
        for(int i=0;i<n*n;i++) {
            double x=(i%n+.5)*100/n-50, y=(i/n+.5)*100/n-50;
            double radius=Math.hypot(x,y);
            boolean inside=top ? radius<=30 && radius>=8 : Math.abs(x)<=30 && Math.abs(y)<=20;
            pixels[i]=inside?0xff259880:0xfff1f3f5;
        }
        return pixels;
    }
}
