package dz.orsec.platform.config;
import java.nio.file.*;
/** Exercise data never replaces the user's normal prototype profile. */
public final class ProfilePaths {
 private ProfilePaths(){}
 public static boolean fire(){return Boolean.getBoolean("orsec.demo");}
 public static boolean presentation(){return !fire()&&Boolean.getBoolean("orsec.dataset");}
 public static Path data(){return Path.of(System.getProperty("user.home"),fire()?".orsec-fire-demo-v35":presentation()?".orsec-tichy-presentation-v7":".orsec-sprint3-v31");}
}
