package de.scanraum;

import android.graphics.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import org.json.*;

final class Project {
    final File dir;
    final JSONObject data;
    final JSONArray shots;
    final AtomicFile manifest;
    Project(File dir) throws Exception {
        this.dir=dir;
        dir.mkdirs();
        manifest=new AtomicFile(new File(dir,"scan.json"));
        data=manifest.getBaseFile().exists()?new JSONObject(new String(manifest.readFully(),StandardCharsets.UTF_8)):new JSONObject();
        shots=data.has("shots")?data.getJSONArray("shots"):new JSONArray();
        data.put("shots",shots);
    }
    void save() throws Exception {
        FileOutputStream out=manifest.startWrite();
        try { out.write(data.toString(2).getBytes(StandardCharsets.UTF_8)); manifest.finishWrite(out); }
        catch(Exception e) { manifest.failWrite(out); throw e; }
    }
    String title() { return data.optString("title","Scan"); }
    int quality() { return data.optInt("quality",3); }
    File file(int index) { return new File(dir,shots.optJSONObject(index).optString("file")); }
    static Bitmap bitmap(File file,int n) throws IOException {
        ImageDecoder.Source source=ImageDecoder.createSource(file);
        Bitmap image=ImageDecoder.decodeBitmap(source,(decoder,info,s)->{
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int min=Math.min(info.getSize().getWidth(),info.getSize().getHeight());
            decoder.setTargetSampleSize(Math.max(1,min/n));
        });
        int w=image.getWidth(),h=image.getHeight(),d=Math.min(w,h);
        Bitmap crop=Bitmap.createBitmap(image,(w-d)/2,(h-d)/2,d,d);
        Bitmap result=Bitmap.createScaledBitmap(crop,n,n,true);
        if(crop!=result) crop.recycle();
        if(image!=crop) image.recycle();
        return result;
    }
    static int[] pixels(Bitmap b) {
        int n=b.getWidth();
        int[] p=new int[n*n];
        b.getPixels(p,0,n,0,0,n,n);
        return p;
    }
    static Silhouette read(File f,int n) throws IOException {
        Bitmap b=bitmap(f,n);
        int[] p=pixels(b);
        b.recycle();
        return new Silhouette(p,n);
    }
    void add(File f,double yaw,double elevation,boolean under) throws Exception {
        shots.put(new JSONObject().put("file",f.getName()).put("yaw",yaw)
            .put("elevation",elevation).put("under",under).put("enabled",true));
        save();
    }
    int enabled() {
        int count=0;
        for(int i=0;i<shots.length();i++) if(shots.optJSONObject(i).optBoolean("enabled")) count++;
        return count;
    }
    int coverage(boolean under) {
        int bits=0;
        for(int i=0;i<shots.length();i++) {
            JSONObject s=shots.optJSONObject(i);
            if(s.optBoolean("under")==under && s.optBoolean("enabled") && Math.abs(s.optDouble("elevation"))<65)
                bits|=1<<Math.floorMod((int)Math.round(s.optDouble("yaw")/15),24);
        }
        return bits;
    }
    void demo() throws Exception {
        data.put("title","Prüfkörper · Distanzhülse").put("fieldMm",100).put("source","synthetic");
        for(int i=0;i<=24;i++) {
            File f=new File(dir,i+".png");
            Bitmap b=Bitmap.createBitmap(Fixture.image(400,i==24),400,400,Bitmap.Config.ARGB_8888);
            try(OutputStream out=new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG,100,out); }
            b.recycle();
            add(f,i*15,i==24?90:0,false);
        }
    }

    Hull build(java.util.function.IntConsumer progress) throws Exception {
        int resolution=new int[]{48,80,112,144}[quality()];
        int maxPixels=(int)Math.min(16_000_000,Runtime.getRuntime().maxMemory()/18);
        int side=Math.min(quality()*96+192,(int)Math.sqrt(maxPixels/Math.max(1,enabled())));
        if(side<128) throw new IOException("Zu viele Fotos für den verfügbaren Speicher. Einige deaktivieren.");
        List<Hull.View> views=new ArrayList<>();
        int rejected=0;
        for(int i=0;i<shots.length();i++) {
            JSONObject s=shots.getJSONObject(i);
            if(!s.getBoolean("enabled")) continue;
            Silhouette image=read(file(i),side);
            if(!image.issue.isEmpty()) { rejected++; continue; }
            double yaw=s.getDouble("yaw"), el=s.getDouble("elevation");
            boolean flip=s.optBoolean("under");
            // Turn over around the horizontal axis seen from the first camera.
            if(flip) { yaw=180-yaw+data.optDouble("offset",0); el=-el; }
            views.add(new Hull.View(image,yaw,el,flip));
            progress.accept((i+1)*20/shots.length());
        }
        double field=data.optDouble("fieldMm",0);
        if(data.has("footprintMm")) {
            double extent=0;
            for(Hull.View v:views) if(Math.abs(v.elevation)<60)
                extent=Math.max(extent,(double)v.photo.width()/v.photo.size);
            if(extent>0) field=data.getDouble("footprintMm")/extent;
        }
        Hull h=new Hull(views,resolution,field,p->progress.accept(20+p*80/100));
        data.put("rejected",rejected);
        save();
        return h;
    }

    void export(Hull hull,String format,OutputStream output) throws Exception {
        if(!format.equals("zip")) { Mesh.write(hull,output,format); return; }
        try(ZipOutputStream zip=new ZipOutputStream(output)) {
            JSONObject info=new JSONObject(data.toString());
            info.put("units",hull.metric?"mm":"relative").put("grid",hull.n).put("cell",hull.step)
                .put("sizeXYZ",new JSONArray().put(hull.dimension(0)).put(hull.dimension(1)).put(hull.dimension(2)))
                .put("directionCount",hull.directions).put("disputedCells",hull.weak)
                .put("accuracyMm",JSONObject.NULL).put("method","Orthographic visual hull. Concavities may be missing. Verify fit before manufacture.");
            zip.putNextEntry(new ZipEntry("scan.json"));
            zip.write(info.toString(2).getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            zip.putNextEntry(new ZipEntry("model.obj")); Mesh.write(hull,zip,"obj"); zip.closeEntry();
            for(int i=0;i<shots.length();i++) {
                File f=file(i);
                zip.putNextEntry(new ZipEntry(f.getName())); Files.copy(f.toPath(),zip); zip.closeEntry();
            }
            File lid=new File(dir,"reference.jpg");
            if(lid.exists()) { zip.putNextEntry(new ZipEntry(lid.getName())); Files.copy(lid.toPath(),zip); zip.closeEntry(); }
        }
    }
}
