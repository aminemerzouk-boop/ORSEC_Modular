package dz.orsec.core;
import java.util.List;
import dz.orsec.platform.network.UdpDiscovery;
/** Compatibility facade for unchanged UDP discovery and responder protocol. */
public final class Discovery {
 public record Found(String host, int port, String name) {
  public String toString() { return name + " · " + host + ":" + port; }
 }
 public static List<Found> scan() throws Exception {
  return UdpDiscovery.scan().stream().map(f -> new Found(f.host(), f.port(), f.name())).toList();
 }
 public static final class Responder implements AutoCloseable {
  private final UdpDiscovery.Responder delegate;
  public Responder(int port) throws Exception { delegate = new UdpDiscovery.Responder(port); }
  public void start() { delegate.start(); }
  public void close() { delegate.close(); }
 }
}
