package dz.orsec.assistant.rag;

import java.util.Map;

/** Readiness only covers the checks implemented by the backend's /health endpoint. */
public record BackendHealth(boolean ready, Map<String, String> services) {
    public BackendHealth { services = Map.copyOf(services); }
}
