package de.scanraum;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import java.util.zip.*;
import java.io.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProjectTest {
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
