package de.scanraum;

import java.io.*;
import java.util.*;
import java.nio.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScanTest {
    @Test public void turnedPartPreservesAsymmetricPoint() {
        Silhouette s=new Silhouette(Fixture.image(400,false),400);
        Hull.View camera=new Hull.View(s,35,20,false);
        Hull.View underside=new Hull.View(s,145,-20,true);
        assertEquals(camera.project(.15,-.09,.12),underside.project(.15,.09,-.12));
    }
    private List<Hull.View> spacer() {
        List<Hull.View> views=new ArrayList<>();
        for(int i=0;i<=24;i++) {
            int[] p=Fixture.image(400,i==24);
            p[23]=0xff000000;
            Silhouette s=new Silhouette(p,400);
            assertEquals("",s.issue);
            assertFalse(s.mask[23]);
            views.add(new Hull.View(s,i*15,i==24?90:0,false));
        }
        return views;
    }

    @Test public void visibleBoreAndScale() {
        Hull h=new Hull(spacer(),144,100,v->{});
        assertEquals(60,h.dimension(0),.55);
        assertEquals(40,h.dimension(1),.55);
        assertEquals(60,h.dimension(2),.55);
        for(int y=0;y<h.n;y++) assertEquals(0,h.color[h.id(72,y,72)]);
        assertNotEquals(0,h.color[h.id(112,72,72)]);
        double volume=Math.PI*(30*30-8*8)*40;
        assertEquals(volume,h.count*Math.pow(h.step,3),volume*.03);
    }

    @Test public void scaleAndConfidence() {
        List<Hull.View> views=spacer();
        views.remove(24);
        Hull h=new Hull(views,64,0,v->{});
        assertFalse(h.metric);
        assertFalse(h.overhead);
        assertNotEquals(0,h.color[h.id(32,32,32)]);
    }

    @Test public void insufficientRotation() {
        Hull.View one=spacer().get(0);
        assertThrows(IllegalArgumentException.class,()->new Hull(Arrays.asList(one,one,one),60,100,v->{}));
    }

    @Test public void formats() throws IOException {
        Hull h=new Hull(spacer(),48,100,v->{});
        int faces=Mesh.faces(h);
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        Mesh.write(h,data,"stl");
        assertEquals(84+faces*100,data.size());
        assertEquals(faces*2,ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).getInt(80));
        data.reset();
        Mesh.write(h,data,"glb");
        ByteBuffer b=ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x46546c67,b.getInt());
        assertEquals(2,b.getInt());
        assertEquals(data.size(),b.getInt());
        assertEquals(data.size(),28+b.getInt()+faces*96);
        data.reset();
        Mesh.write(h,data,"obj");
        assertEquals(faces*2,data.toString().lines().filter(s->s.startsWith("f ")).count());
    }

    @Test public void lidOrReject() {
        int n=1000;
        int[] p=new int[n*n];
        assertEquals(0,Silhouette.lidScale(p,n),0);
        for(int y=217;y<783;y++) Arrays.fill(p,y*n+100,y*n+900,0xffdddddd);
        assertEquals(312.6/800,Silhouette.lidScale(p,n),.001);
        assertTrue(new Silhouette(new int[40000],200).issue.length()>0);
    }
}
