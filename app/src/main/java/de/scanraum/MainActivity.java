package de.scanraum;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.activity.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class MainActivity extends ComponentActivity {
    static final int MINT=0xff75e4c3,WHITE=0xfff0f5f8,MUTED=0xffadbbc9,PANEL=0xff1d2b37,BG=0xff101820;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler ui=new Handler(Looper.getMainLooper());
    LinearLayout page;
    Project project;
    Hull hull;
    Capture capture;
    File projects;
    String format,update;
    int screen;
    boolean busy;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        projects=new File(getFilesDir(),"scans");
        projects.mkdirs();
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if(busy) return;
                if(screen==0) finish();
                else if(screen==1) home();
                else details();
            }
        });
        home();
        checkUpdate(false);
    }
    @Override protected void onPause() {
        if(capture!=null) capture.pause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if(capture!=null) capture.listen();
    }
    @Override protected void onDestroy() {
        if(capture!=null) capture.close();
        worker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    int dp(int size) { return Math.round(size*getResources().getDisplayMetrics().density); }
    LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout row(LinearLayout to) { LinearLayout r=new LinearLayout(this); to.addView(r,-1,-2); return r; }
    void reset(int id,boolean scroll) {
        if(capture!=null) { capture.close(); capture=null; }
        screen=id;
        page=column();
        LinearLayout outer=column();
        outer.setBackgroundColor(BG);
        outer.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),
                in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());
            return in;
        });
        if(scroll) { ScrollView sc=new ScrollView(this); outer.addView(sc,-1,-1); sc.addView(page,-1,-2); }
        else outer.addView(page,-1,-1);
        page.setPadding(dp(18),dp(10),dp(18),dp(12));
        setContentView(outer);
    }
    TextView text(LinearLayout parent,String value,int size,int color) {
        TextView t=new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0,dp(6),0,dp(6)); t.setLineSpacing(dp(2),1);
        if(size>=22) t.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(t,-1,-2);
        return t;
    }
    TextView action(LinearLayout parent,String label,boolean primary,Runnable click) {
        TextView t=new TextView(this);
        t.setText(label); t.setTextSize(15); t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD); t.setMinHeight(dp(50)); t.setPadding(dp(7),dp(9),dp(7),dp(9));
        t.setTextColor(primary?BG:WHITE);
        GradientDrawable bg=new GradientDrawable(); bg.setColor(primary?MINT:PANEL); bg.setCornerRadius(dp(14));
        t.setBackground(bg);
        t.setOnClickListener(v->{ if(!busy) click.run(); });
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?0:-1,-2,row?1:0);
        lp.setMargins(dp(2),dp(4),dp(2),dp(4));
        parent.addView(t,lp); return t;
    }
    void hint(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    void safe(Job job) {
        try { job.run(); }
        catch(Exception e) { error(e); }
    }
    void error(Exception e) {
        android.util.Log.e("Scanraum","Vorgang fehlgeschlagen",e);
        hint(e.getMessage()==null?"Vorgang fehlgeschlagen":e.getMessage());
    }
    interface Job { void run() throws Exception; }
    void work(String message,Job job,Runnable done) {
        busy=true;
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(message).setView(bar).setCancelable(false).show();
        progress=bar;
        worker.execute(()->{
            Exception failure=null;
            try { job.run(); } catch(Exception e) { failure=e; }
            Exception result=failure;
            ui.post(()->{
                busy=false;
                if(isDestroyed()) return;
                dialog.dismiss();
                if(result!=null) error(result);
                else done.run();
            });
        });
    }
    ProgressBar progress;
    void home() {
        project=null; hull=null; reset(0,true);
        text(page,"SCANRAUM   /   LOKAL",13,MINT);
        text(page,"Deine Scans",31,WHITE);
        action(page,"＋   Neuer Scan",true,()->{
            EditText name=new EditText(this);
            name.setSingleLine(); name.setHint("Name des Bauteils");
            new AlertDialog.Builder(this).setTitle("Neuer Scan").setView(name)
                .setPositiveButton("Anlegen",(d,i)->safe(()->{
                    project=new Project(new File(projects,UUID.randomUUID().toString()));
                    String title=name.getText().toString().trim();
                    project.data.put("title",title.isEmpty()?"Scan "+new SimpleDateFormat("dd.MM. HH:mm",Locale.GERMANY).format(new Date()):title);
                    project.save(); details();
                })).setNegativeButton("Abbrechen",null).show();
        });
        if(update!=null) action(page,"Update "+update+" herunterladen",false,this::download);
        File[] dirs=projects.listFiles(File::isDirectory);
        if(dirs!=null) {
            Arrays.sort(dirs,Comparator.comparingLong(File::lastModified).reversed());
            for(File dir:dirs) safe(()->{
                Project p=new Project(dir);
                LinearLayout r=row(page);
                if(p.shots.length()>0) {
                    ImageView image=new ImageView(this);
                    r.addView(image,dp(64),dp(64));
                    worker.execute(()->{
                        try { Bitmap b=Project.bitmap(p.file(0),100); ui.post(()->image.setImageBitmap(b)); }
                        catch(Exception ignored) {}
                    });
                }
                action(r,p.title()+"\n"+p.enabled()+" Fotos",false,()->{project=p; details();});
            });
        }
        text(page,"Zum Ausprobieren",18,WHITE);
        text(page,"Die Testhülse ist 60 mm breit, 40 mm hoch und hat eine 16-mm-Bohrung.",14,MUTED);
        action(page,"Testscan öffnen",false,()->safe(()->{
            project=new Project(new File(projects,"demo"));
            if(project.shots.length()==25) details();
            else work("Prüfkörper vorbereiten",()->{while(project.shots.length()>0) project.shots.remove(0); project.demo();},this::details);
        }));
        action(page,"Auf Updates prüfen",false,()->checkUpdate(true));
    }
    void details() {
        reset(1,true);
        action(page,"‹   Alle Scans",false,this::home);
        text(page,project.title(),26,WHITE);
        text(page,project.enabled()+" aktive Fotos    ·    "+Integer.bitCount(project.coverage(false))+"/24 Seitenwinkel",15,MINT);
        text(page,"Einfarbiger Hintergrund, gleichmäßiges Licht. Objekt mittig halten und mit gleichem Abstand umrunden. Auch von oben aufnehmen.",15,MUTED);
        action(page,project.enabled()==0?"Aufnahme starten":"Weiterscannen",true,()->camera(false,false));
        LinearLayout row=row(page);
        action(row,"Unterseite",false,()->new AlertDialog.Builder(this).setTitle("Objekt umdrehen")
            .setMessage("Vom ersten Blickwinkel aus nach hinten kippen, bis die Unterseite oben liegt. Mit der gleichen Ausrichtung und Entfernung fortfahren. Bei Bedarf den Drehwinkel in der Fotoübersicht korrigieren.")
            .setPositiveButton("Weiter",(d,i)->camera(true,false)).setNegativeButton("Abbrechen",null).show());
        action(row,"Importieren",false,this::pick);
        if(project.shots.length()>0) action(page,"Fotos und Winkel bearbeiten",false,this::photos);
        text(page,"Maßstab",18,WHITE);
        text(page,project.data.has("footprintMm")?"MacBook Pro 14″ · geschätzt":project.data.has("fieldMm")?"Referenz gesetzt":"Relativ · noch keine Referenz",14,MUTED);
        LinearLayout modes=row(page);
        action(modes,"MacBook",false,()->camera(false,true));
        action(modes,"Zwei Punkte",false,()->{
            if(project.shots.length()==0) hint("Zuerst ein Foto aufnehmen");
            else reference(0);
        });
        text(page,"Qualität",18,WHITE);
        TextView quality=text(page,"",15,MINT);
        SeekBar slider=new SeekBar(this);
        slider.setMax(3);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int i,boolean user) {
                quality.setText(new String[]{"Entwurf","Standard","Fein","Maximum"}[i]+"   ·   "+new int[]{48,80,112,144}[i]+" Rasterpunkte je Achse");
                safe(()->project.data.put("quality",i));
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { safe(project::save); }
        });
        slider.setProgress(project.quality());
        if(project.quality()==0) quality.setText("Entwurf   ·   48 Rasterpunkte je Achse");
        page.addView(slider,-1,dp(48));
        action(page,"3D-Modell berechnen",true,()->work("Modell berechnen",()->{
            hull=project.build(p->ui.post(()->{progress.setIndeterminate(false); progress.setProgress(p);}));
        },this::viewer));
        text(page,"Die Vorschau bildet sichtbare Umrisse ab. Tiefe Aussparungen und verdeckte Details bitte am Original prüfen.",14,MUTED);
    }

    void camera(boolean under,boolean lid) {
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA},lid?12:under?11:10);
            return;
        }
        reset(2,false);
        capture=new Capture(this,under,lid);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if(code<10 || code>12 || project==null) return;
        if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) camera(code==11,code==12);
        else hint("Kamera nicht freigegeben. Fotoimport ist weiterhin möglich.");
    }

    void photos() {
        reset(3,true);
        action(page,"‹   Zum Scan",false,this::details);
        text(page,"Aufnahmen",24,WHITE);
        text(page,"Tippe auf ein Bild, um seine Kontur zu prüfen. Ausgeschaltete Fotos bleiben erhalten.",14,MUTED);
        action(page,"Drehung der Unterseite ändern",false,()->number("Versatz in Grad",project.data.optDouble("offset",0),value->{
            project.data.put("offset",value); project.save();
        }));
        for(int i=0;i<project.shots.length();i++) {
            int id=i;
            JSONObject s=project.shots.optJSONObject(id);
            LinearLayout r=row(page);
            ImageView image=new ImageView(this);
            r.addView(image,dp(68),dp(68));
            image.setOnClickListener(v->reference(id));
            File source=project.file(id);
            worker.execute(()->{
                try { Bitmap b=Project.bitmap(source,128); ui.post(()->image.setImageBitmap(b)); }
                catch(Exception ignored) {}
            });
            action(r,String.format(Locale.GERMANY,"%s %.0f° / %.0f°",s.optBoolean("under")?"U":"",s.optDouble("yaw"),s.optDouble("elevation")),false,()->
                number("Blickrichtung in Grad",s.optDouble("yaw"),yaw->number("Höhenwinkel in Grad",s.optDouble("elevation"),el->{
                    if(Math.abs(el)>90) throw new IOException("Höhe zwischen −90° und 90° eingeben");
                    s.put("yaw",yaw).put("elevation",el); project.save(); photos();
                })));
            CheckBox active=new CheckBox(this); active.setChecked(s.optBoolean("enabled"));
            active.setOnCheckedChangeListener((btn,on)->safe(()->{s.put("enabled",on); project.save();}));
            r.addView(active,dp(48),dp(60));
        }
    }
    interface NumberResult { void set(double value) throws Exception; }
    void number(String label,double preset,NumberResult result) {
        EditText input=new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);
        input.setText(String.valueOf(preset)); input.selectAll();
        new AlertDialog.Builder(this).setTitle(label).setView(input).setNegativeButton("Abbrechen",null)
            .setPositiveButton("Weiter",(d,i)->safe(()->{
                double value=Double.parseDouble(input.getText().toString().replace(',','.'));
                if(!Double.isFinite(value)) throw new IOException("Ungültige Eingabe");
                result.set(value);
            })).show();
    }
    void reference(int index) {
        safe(()->{
            Bitmap raw=Project.bitmap(project.file(index),900);
            Silhouette s=new Silhouette(Project.pixels(raw),900);
            Bitmap original=raw.copy(Bitmap.Config.ARGB_8888,true);
            for(int i=901;i<s.mask.length-901;i++) if(s.mask[i] && (!s.mask[i-1] || !s.mask[i+1] || !s.mask[i-900] || !s.mask[i+900]))
                original.setPixel(i%900,i/900,MINT);
            reset(4,false);
            action(page,"‹   Zum Scan",false,this::details);
            text(page,s.issue.isEmpty()?"Erkannte Kontur":s.issue,18,MINT);
            text(page,"Zwei Punkte mit bekanntem Abstand im Bild antippen. Die Referenz sollte auf Höhe des Bauteils liegen.",15,WHITE);
            ImageView image=new ImageView(this);
            image.setImageBitmap(original);
            page.addView(image,-1,0);
            ((LinearLayout.LayoutParams)image.getLayoutParams()).weight=1;
            float[] a={-1,0};
            image.setOnTouchListener((v,e)->{
                if(e.getAction()!=MotionEvent.ACTION_UP) return true;
                Matrix inv=new Matrix();
                if(!image.getImageMatrix().invert(inv)) return true;
                float[] p={e.getX(),e.getY()}; inv.mapPoints(p);
                if(p[0]<0 || p[1]<0 || p[0]>=900 || p[1]>=900) return true;
                Bitmap marked=original.copy(Bitmap.Config.ARGB_8888,true);
                Canvas c=new Canvas(marked); Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG); pen.setColor(0xffffb860); pen.setStrokeWidth(5);
                c.drawCircle(p[0],p[1],11,pen); image.setImageBitmap(marked);
                if(a[0]<0) { a[0]=p[0]; a[1]=p[1]; }
                else {
                    c.drawLine(a[0],a[1],p[0],p[1],pen);
                    double dist=Math.hypot(a[0]-p[0],a[1]-p[1]);
                    a[0]=-1;
                    if(dist<15) { hint("Punkte weiter auseinander wählen"); return true; }
                    number("Abstand in mm",10,value->{
                        if(value<=0) throw new IOException("Abstand muss positiv sein");
                        project.data.remove("footprintMm");
                        project.data.put("fieldMm",900*value/dist).put("source","reference").put("referenceImage",index);
                        project.save(); details();
                    });
                }
                return true;
            });
        });
    }

    void pick() {
        new AlertDialog.Builder(this).setTitle("Geordnete Bildserie")
            .setMessage("Wähle die Fotos in Aufnahmereihenfolge aus. Angenommen wird ein gleichmäßig verteilter Rundgang auf gleicher Höhe. Einzelne Winkel lassen sich nachträglich ändern.")
            .setPositiveButton("Fotos wählen",(d,i)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addCategory(Intent.CATEGORY_OPENABLE),21))
            .setNegativeButton("Abbrechen",null).show();
    }
    void viewer() {
        reset(5,false);
        action(page,"‹   Zum Scan",false,this::details);
        text(page,String.format(Locale.GERMANY,"≈ %.2f × %.2f × %.2f %s",hull.dimension(0),hull.dimension(1),hull.dimension(2),hull.metric?"mm":"rel."),18,WHITE);
        text(page,hull.directions+"/24 Seitenwinkel   ·   "+project.data.optInt("rejected")+" ungeeignete Fotos",14,MUTED);
        TextView measure=text(page,"Drehen, zoomen oder zwei Punkte antippen",14,MINT);
        ModelView model=new ModelView(this,hull,measure::setText);
        page.addView(model,new LinearLayout.LayoutParams(-1,0,1));
        text(page,(hull.overhead?"":"Oben oder unten nachscannen. ")+
            "Orange markiert unsichere Stellen. Verdeckte Vertiefungen können fehlen.",13,0xffefbf85);
        LinearLayout formats=row(page);
        for(String ext:new String[]{"stl","obj","glb"}) action(formats,ext.toUpperCase(Locale.ROOT),false,()->export(ext));
        action(page,"Für SolidCraft teilen  ·  ZIP",true,()->export("zip"));
    }
    void export(String ext) {
        format=ext;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(ext.equals("zip")?"application/zip":"application/octet-stream")
            .putExtra(Intent.EXTRA_TITLE,project.title()+"."+ext);
        startActivityForResult(intent,22);
    }
    @Override public void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK || data==null || project==null) return;
        if(request==21) {
            List<Uri> uris=new ArrayList<>();
            if(data.getClipData()!=null) for(int i=0;i<data.getClipData().getItemCount();i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if(data.getData()!=null) uris.add(data.getData());
            number("Höhenwinkel der Bilder in Grad",0,el->{
                if(Math.abs(el)>90) throw new IOException("Höhenwinkel außerhalb des Bereichs");
                work("Bilder übernehmen",()->{
                    for(int i=0;i<uris.size();i++) {
                        File f=new File(project.dir,UUID.randomUUID()+".img");
                        try(InputStream input=getContentResolver().openInputStream(uris.get(i))) {
                            java.nio.file.Files.copy(Objects.requireNonNull(input),f.toPath());
                        }
                        Project.bitmap(f,96).recycle();
                        project.add(f,i*360.0/uris.size(),el,false);
                    }
                },this::details);
            });
        } else if(request==22 && data.getData()!=null && hull!=null) {
            work("Export speichern",()->{
                try(OutputStream out=new BufferedOutputStream(Objects.requireNonNull(getContentResolver().openOutputStream(data.getData())))) {
                    project.export(hull,format,out);
                }
            },()->hint("Export gespeichert"));
        }
    }
    void checkUpdate(boolean explicit) {
        String base="https://api.github.com/repos/terminator40882/3d_scanner/releases/latest";
        new Thread(()->{
            try {
                HttpURLConnection con=(HttpURLConnection)new URL(base).openConnection();
                con.setConnectTimeout(5000); con.setReadTimeout(6000);
                if(con.getResponseCode()==404) { if(explicit) ui.post(()->hint("Noch kein Release verfügbar")); return; }
                StringBuilder json=new StringBuilder();
                try(BufferedReader in=new BufferedReader(new InputStreamReader(con.getInputStream()))) {
                    for(String line;(line=in.readLine())!=null;) json.append(line);
                } finally {con.disconnect();}
                String tag=new JSONObject(json.toString()).getString("tag_name");
                long current=getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode();
                if(tag.matches("v0[.]1[.][0-9]+") && Long.parseLong(tag.substring(5))>current)
                    ui.post(()->{update=tag; if(screen==0 && !busy && !isDestroyed()) home();});
                else if(explicit) ui.post(()->hint("Aktuelle Version installiert"));
            } catch(Exception e) { if(explicit) ui.post(()->hint("GitHub derzeit nicht erreichbar")); }
        }).start();
    }
    void download() {
        safe(()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(
            "https://github.com/terminator40882/3d_scanner/releases/download/"+update+"/Scanraum.apk"))));
    }
}
