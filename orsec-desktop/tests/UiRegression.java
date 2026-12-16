import dz.orsec.core.*;import dz.orsec.core.Domain.*;import dz.orsec.core.Domain.Record;
import javafx.application.*;import javafx.scene.*;import javafx.scene.control.*;import javafx.scene.image.*;import javafx.stage.*;import javafx.scene.layout.*;
import java.lang.reflect.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.awt.image.BufferedImage;import javax.imageio.ImageIO;
/** Headless JavaFX/Monocle interaction and rendering checks. Run with Linux JavaFX jars. */
public class UiRegression {
 static DesktopApp app;static Stage stage;static Path out;static int checks;
 static Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 static Object call(Object o,String name,Class<?>[] types,Object...args)throws Exception{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args);}
 static void yes(boolean b,String m){if(!b)throw new AssertionError(m);System.out.println("UI PASS "+(++checks)+": "+m);}
 static void fx(Throwing f)throws Exception{CompletableFuture<Void> done=new CompletableFuture<>();Platform.runLater(()->{try{f.run();done.complete(null);}catch(Throwable e){done.completeExceptionally(e);}});done.get(20,TimeUnit.SECONDS);}
 interface Throwing{void run()throws Exception;}
 static void screenshot(Scene scene,String name)throws Exception{scene.getRoot().applyCss();scene.getRoot().layout();WritableImage img=scene.snapshot(null);BufferedImage b=new BufferedImage((int)img.getWidth(),(int)img.getHeight(),BufferedImage.TYPE_INT_ARGB);var r=img.getPixelReader();for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++)b.setRGB(x,y,r.getArgb(x,y));java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();ImageIO.write(b,"png",bytes);Path temp=out.resolve(name+".png.tmp");Files.write(temp,bytes.toByteArray(),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.SYNC);Files.move(temp,out.resolve(name+".png"),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
 public static void main(String[] args)throws Exception{UxRegression.main(args);}
}
