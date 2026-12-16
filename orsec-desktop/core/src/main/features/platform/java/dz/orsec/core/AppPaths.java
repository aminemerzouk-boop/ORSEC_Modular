package dz.orsec.core;
import java.nio.file.Path;
import dz.orsec.platform.config.ProfilePaths;
/** Compatibility entry point; profile policy lives in the configuration package. */
public final class AppPaths {
 private AppPaths() {}
 public static boolean fire() { return ProfilePaths.fire(); }
 public static Path data() { return ProfilePaths.data(); }
}
