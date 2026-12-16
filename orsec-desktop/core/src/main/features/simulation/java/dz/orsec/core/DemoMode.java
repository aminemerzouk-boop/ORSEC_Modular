package dz.orsec.core;
import javafx.beans.property.*;
import javafx.scene.Node;
/** UI assistance can be paused without deleting records or changing the data profile. */
public final class DemoMode {
 private static final BooleanProperty active=new SimpleBooleanProperty(AppPaths.fire());
 private DemoMode(){}
 public static boolean active(){return active.get();}
 public static void set(boolean value){active.set(value);}
 public static void bind(Node node){node.visibleProperty().bind(active);node.managedProperty().bind(active);}
}
