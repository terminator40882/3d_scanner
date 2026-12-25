package de.scanraum;

import android.graphics.*;
import android.hardware.*;
import android.view.*;
import android.widget.*;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import java.io.*;
import java.util.*;
import static java.lang.Math.*;

final class Capture implements SensorEventListener {
    final MainActivity a;
    final Project project;
    final boolean under,lid;
    final SensorManager sensors;
    final Sensor rotation;
    final PreviewView preview;
    final TextView message,control,stats;
    final View guide;
    final ImageCapture camera=new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setTargetAspectRatio(AspectRatio.RATIO_4_3).build();
    ProcessCameraProvider provider;
    boolean running,ready,closed,shooting,located;
    double yaw,elevation,roll;

    Capture(MainActivity a,boolean under,boolean lid) {
        this.a=a; project=a.project;
        this.under=under; this.lid=lid;
        sensors=(SensorManager)a.getSystemService(MainActivity.SENSOR_SERVICE);
        rotation=sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        listen();
        LinearLayout row=a.row(a.page);
        a.action(row,"‹   Pause & zurück",false,()->{if(!shooting) a.details();});
        stats=a.text(a.page,"",15,MainActivity.MINT);
        preview=new PreviewView(a);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        FrameLayout frame=new FrameLayout(a);
        a.page.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        guide=new View(a) {
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float n=getWidth(),cy=getHeight()*.5f;
                pen.setStyle(Paint.Style.STROKE); pen.setStrokeWidth(a.dp(2));
                pen.setColor(0xaaffffff);
                if(lid) c.drawRoundRect(n*.07f,cy-.304f*n,n*.93f,cy+.304f*n,18,18,pen);
                else {
                    int bits=project.coverage(under);
                    float pad=n*.045f;
                    for(int i=0;i<24;i++) {
                        pen.setColor((bits&(1<<i))!=0?MainActivity.MINT:0x86ffffff);
                        c.drawArc(pad,pad,n-pad,n-pad,-96+i*15,12,false,pen);
                    }
                }
                pen.setColor(MainActivity.MINT);
                c.drawLine(n/2-14,cy,n/2+14,cy,pen); c.drawLine(n/2,cy-14,n/2,cy+14,pen);
            }
        };
        frame.addView(preview); frame.addView(guide);
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int n=min(r-l,b-t);
            if(n>0 && preview.getLayoutParams().width!=n) {
                for(View child:new View[]{preview,guide})
                    child.setLayoutParams(new FrameLayout.LayoutParams(n,n,Gravity.CENTER));
            }
        });
        message=a.text(a.page,lid?"Von oben auf den geschlossenen Deckel. Lange Kante waagerecht, Objekt mittig.":"Seitlich beginnen. Handy aufrecht halten und langsam um das Objekt gehen.",15,MainActivity.WHITE);
        message.setMinLines(2);
        LinearLayout controls=a.row(a.page);
        control=a.action(controls,lid?"Referenz erfassen":"Automatik starten",true,()->{
            if(lid) { snap(false); return; }
            if(running) pauseCapture();
            else { running=true; controlLabel(); a.ui.post(tick); }
        });
        if(!lid) a.action(controls,"Einzelfoto",false,()->snap(false));
        refresh();
        var future=ProcessCameraProvider.getInstance(a);
        future.addListener(()->{
            if(closed) return;
            try {
                provider=future.get();
                Preview output=new Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_4_3).build();
                output.setSurfaceProvider(preview.getSurfaceProvider());
                androidx.camera.core.Camera bound=provider.bindToLifecycle(a,CameraSelector.DEFAULT_BACK_CAMERA,output,camera);
                preview.setOnTouchListener((v,e)->{
                    if(e.getAction()==MotionEvent.ACTION_UP) {
                        MeteringPoint p=preview.getMeteringPointFactory().createPoint(e.getX(),e.getY());
                        bound.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(p).build());
                    }
                    return true;
                });
                ready=true;
            } catch(Exception e) { message.setText("Kamera nicht verfügbar. Fotoimport verwenden."); a.error(e); }
        },a.getMainExecutor());
    }

    void controlLabel() { if(!lid) control.setText(running?"Pausieren":"Automatik starten"); }
    void pauseCapture() { running=false; a.ui.removeCallbacks(tick); controlLabel(); }
    void pause() { pauseCapture(); sensors.unregisterListener(this); }
    void listen() { if(rotation!=null) sensors.registerListener(this,rotation,SensorManager.SENSOR_DELAY_UI); }
    void close() { closed=true; pause(); if(provider!=null) provider.unbindAll(); }
    void refresh() {
        stats.setText(lid?"MacBook Pro 14″  ·  312,6 × 221,2 mm":
            (under?"Unterseite":"Oberseite")+"    "+project.enabled()+" Fotos    "+Integer.bitCount(project.coverage(under))+"/24 Winkel");
        guide.invalidate();
    }

    public void onAccuracyChanged(Sensor s,int value) {}
    public void onSensorChanged(SensorEvent event) {
        float[] r=new float[9];
        SensorManager.getRotationMatrixFromVector(r,event.values);
        elevation=toDegrees(asin(max(-1,min(1,r[8]))));
        yaw=toDegrees(abs(elevation)>74?atan2(r[1],r[4]):atan2(-r[2],-r[5]));
        roll=toDegrees(atan2(r[6],r[7]));
        located=true;
    }
    final Runnable tick=new Runnable() {
        @Override public void run() {
            if(!running || closed) return;
            if(ready && !shooting) snap(true);
            a.ui.postDelayed(this,850);
        }
    };
    void snap(boolean automatic) {
        if(shooting || !ready || closed) return;
        if(lid && located && elevation<80) {message.setText("Handy parallel zum Deckel halten"); return;}
        if(automatic && !located) {message.setText("Kein Richtungssensor. Einzelbilder mit Winkeln verwenden."); return;}
        if(automatic && abs(roll)>9 && abs(elevation)<74) {message.setText("Handy aufrecht halten");return;}
        double current=located?yaw:project.enabled()*15;
        if(project.data.has("origin")) current-=project.data.optDouble("origin",0);
        else current=0;
        final double az=IEEEremainder(current,360),el=elevation,origin=yaw;
        if(automatic) for(int i=0;i<project.shots.length();i++) {
            var s=project.shots.optJSONObject(i);
            if(s.optBoolean("under")==under && s.optBoolean("enabled") &&
                abs(IEEEremainder(az-s.optDouble("yaw"),360))<11 && abs(el-s.optDouble("elevation"))<12) {
                message.setText("Winkel erfasst. Zum nächsten hellen Abschnitt gehen.");
                return;
            }
        }
        shooting=true;
        File f=new File(project.dir,UUID.randomUUID()+".jpg");
        camera.takePicture(new ImageCapture.OutputFileOptions.Builder(f).build(),a.getMainExecutor(),
            new ImageCapture.OnImageSavedCallback(){
                public void onError(ImageCaptureException e) { shooting=false; if(!closed) message.setText("Aufnahme fehlgeschlagen. Noch einmal versuchen."); }
                public void onImageSaved(ImageCapture.OutputFileResults result) {
                    if(closed) return;
                    a.worker.execute(()->{
                        try {
                            if(lid) { reference(f); return; }
                            Silhouette s=Project.read(f,320);
                            a.ui.post(()->{
                                shooting=false;
                                if(closed) return;
                                if(!s.issue.isEmpty() && automatic) { f.delete(); message.setText(s.issue); return; }
                                a.safe(()->{
                                    if(!project.data.has("origin")) project.data.put("origin",origin);
                                    project.add(f,az,el,under);
                                    refresh();
                                    message.setText(s.issue.isEmpty()?"Gespeichert · Abstand beibehalten":s.issue);
                                });
                            });
                        } catch(Exception e) {
                            a.ui.post(()->{shooting=false; if(!closed) message.setText(e.getMessage());});
                        }
                    });
                }
            });
    }
    void reference(File f) throws Exception {
        Bitmap image=Project.bitmap(f,1200);
        double scale=Silhouette.lidScale(Project.pixels(image),1200);
        if(scale==0) {f.delete(); throw new IOException("Deckel nicht eindeutig. Alle Kanten am Rahmen ausrichten.");}
        Bitmap crop=Bitmap.createBitmap(image,336,336,528,528);
        Silhouette s=new Silhouette(Project.pixels(crop),528);
        if(!s.issue.isEmpty()) { f.delete(); throw new IOException(s.issue); }
        double diameter=0;
        for(int angle=0;angle<180;angle+=3) {
            double c=cos(toRadians(angle)),d=sin(toRadians(angle)),lo=1000,hi=-1000;
            for(int i=0;i<s.mask.length;i++) if(s.mask[i]) {
                double pos=i%528*c+i/528*d;
                lo=min(lo,pos); hi=max(hi,pos);
            }
            diameter=max(diameter,hi-lo+1);
        }
        double mm=diameter*scale;
        a.ui.post(()->{
            shooting=false;
            if(closed) return;
            a.safe(()->{
                java.nio.file.Files.move(f.toPath(),new File(project.dir,"reference.jpg").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                project.data.remove("fieldMm");
                project.data.put("footprintMm",mm).put("source","Mac15,6");
                project.save(); a.hint(String.format(Locale.GERMANY,"Objektbreite von oben ≈ %.1f mm",mm));
                a.details();
            });
        });
    }
}
