package de.scanraum;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import android.view.*;
import android.widget.TextView;
import static org.junit.Assert.*;
import java.util.zip.*;
import java.io.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProjectTest {
    private static View find(View view,String label) {
        if(view instanceof TextView text && text.getText().toString().contains(label)) return view;
        if(view instanceof ViewGroup group) for(int i=0;i<group.getChildCount();i++) {
            View child=find(group.getChildAt(i),label);
            if(child!=null) return child;
        }
        return null;
    }

    @Test public void galleryOpensAndRendersSavedModelWithoutCamera() throws Exception {
        File dir=new File(RuntimeEnvironment.getApplication().getFilesDir(),"scans/preview");
        new Project(dir).demo();
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity a=controller.get();
            assertTrue(find(a.page,"Prüfkörper").performClick());
            assertTrue(find(a.page,"3D-Modell berechnen").performClick());
            a.worker.submit(()->{}).get(30,java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNotNull(find(a.page,"SolidCraft"));
            assertNotNull(find(a.page,"mm"));
            a.page.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2200,View.MeasureSpec.EXACTLY));
            a.page.layout(0,0,1080,2200);
            android.graphics.Bitmap frame=android.graphics.Bitmap.createBitmap(1080,2200,android.graphics.Bitmap.Config.ARGB_8888);
            a.page.draw(new android.graphics.Canvas(frame));
            File preview=new File("build/reports/preview.png");
            preview.getParentFile().mkdirs();
            try(OutputStream output=new FileOutputStream(preview)) {
                assertTrue(frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output));
            }
            assertTrue(find(a.page,"Zum Scan").performClick());
            assertNotNull(find(a.page,"Weiterscannen"));
        }
    }

    @Test public void demoContinuesAfterRestartAndExports() throws Exception {
        File dir=new File(RuntimeEnvironment.getApplication().getFilesDir(),"fixture");
        Project first=new Project(dir);
        first.demo();
        Project opened=new Project(dir);
        assertEquals(25,opened.enabled());
        Hull model=opened.build(p->{});
        assertEquals(60,model.dimension(0),.55);
        assertEquals(40,model.dimension(1),.55);
        assertEquals(0,model.color[model.id(72,72,72)]);
        File zip=new File(dir,"export.zip");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(zip))) {
            opened.export(model,"zip",out);
        }
        try(ZipFile archive=new ZipFile(zip)) {
            assertEquals(27,archive.size());
            assertTrue(archive.getEntry("model.obj").getSize()>10000);
            assertNotNull(archive.getEntry("scan.json"));
        }
        opened.shots.getJSONObject(0).put("enabled",false);
        opened.save();
        assertEquals(24,new Project(dir).enabled());
        assertTrue(opened.file(0).isFile());
    }
}
