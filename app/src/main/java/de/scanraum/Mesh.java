package de.scanraum;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class Mesh {
    // Each corner is encoded as x + 2y + 4z. Winding points outwards.
    static final int[][] CORNERS={{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6}};
    static final int[] TRI={0,1,2,0,2,3};
    static int faces(Hull h) {
        int[] count={0};
        h.surfaces((x,y,z,f,id)->count[0]++);
        return count[0];
    }
    static void write(Hull h, OutputStream out, String ext) throws IOException {
        boolean obj=ext.equals("obj"), glb=ext.equals("glb");
        int faces=faces(h);
        ByteBuffer b=ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        float factor=glb && h.metric?.001f:1;
        if(glb) {
            float edge=(float)(h.step*h.n*.5*factor);
            String dims=String.format(Locale.ROOT,"%s,%s,%s",edge,edge,edge);
            String min="-"+dims.replace(",",",-");
            String json="{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],"+
                "\"nodes\":[{\"mesh\":0}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"COLOR_0\":1}}]}],"+
                "\"buffers\":[{\"byteLength\":"+faces*96+"}],\"bufferViews\":[{\"buffer\":0,\"byteLength\":"+faces*96+",\"byteStride\":16}],"+
                "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":"+faces*6+",\"type\":\"VEC3\",\"min\":["+min+"],\"max\":["+dims+"]},"+
                "{\"bufferView\":0,\"byteOffset\":12,\"componentType\":5121,\"normalized\":true,\"count\":"+faces*6+",\"type\":\"VEC4\"}]}";
            while(json.length()%4!=0) json+=" ";
            b.putInt(0x46546c67).putInt(2).putInt(28+json.length()+faces*96).putInt(json.length()).putInt(0x4e4f534a);
            out.write(b.array(),0,b.position());
            out.write(json.getBytes(StandardCharsets.US_ASCII));
            b.clear(); b.putInt(faces*96).putInt(0x004e4942);
            out.write(b.array(),0,b.position());
        } else if(!obj) {
            b.position(80); b.putInt(faces*2); out.write(b.array(),0,84);
        }
        try {
            h.surfaces((x,y,z,f,id)->{
                try {
                    b.clear();
                    StringBuilder text=obj?new StringBuilder():null;
                    for(int i=0;i<(obj?4:6);i++) {
                        int c=CORNERS[f][obj?i:TRI[i]];
                        float px=h.position(x+(c&1))*factor;
                        float py=h.position(y+((c>>1)&1))*factor;
                        float pz=h.position(z+(c>>2))*factor;
                        if(obj) {
                            text.append("v ").append(px).append(' ').append(py).append(' ').append(pz).append('\n');
                            continue;
                        }
                        if(!glb && i%3==0)
                            for(int a=0;a<3;a++) b.putFloat(f/2==a?(f%2==0?-1:1):0);
                        b.putFloat(px).putFloat(py).putFloat(pz);
                        if(glb) {
                            int rgb=h.color[id];
                            b.put((byte)(rgb>>16)).put((byte)(rgb>>8)).put((byte)rgb).put((byte)255);
                        } else if(i%3==2) b.putShort((short)0);
                    }
                    if(obj) out.write(text.append("f -4 -3 -2\nf -4 -2 -1\n").toString().getBytes(StandardCharsets.US_ASCII));
                    else out.write(b.array(),0,b.position());
                } catch(IOException e) { throw new UncheckedIOException(e); }
            });
        } catch(UncheckedIOException e) { throw e.getCause(); }
    }
}
