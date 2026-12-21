"""Local Ollama/Qdrant clients with connection reuse; no operational writes."""
import atexit
import os
import threading

import httpx

OLLAMA = os.getenv("OLLAMA_URL", "http://ollama:11434").rstrip("/")
QDRANT = os.getenv("QDRANT_URL", "http://qdrant:6333").rstrip("/")
CHAT_MODEL = os.getenv("CHAT_MODEL", "llama3.2:latest")
EMBED_MODEL = os.getenv("EMBED_MODEL", "qwen3-embedding:0.6b")
COLLECTION = os.getenv("COLLECTION", "orsec_tichy_dev_v1")
EMBED_KEEP_ALIVE = os.getenv("EMBED_KEEP_ALIVE", "0").strip() or "0"

# Reuse local HTTP connections instead of opening and closing a TCP connection
# for each embedding or Qdrant request. Short connect deadlines fail fast when
# Docker is stopped; the existing longer read deadlines are retained.
_OLLAMA_HTTP = httpx.Client(
    timeout=httpx.Timeout(180.0, connect=5.0),
    limits=httpx.Limits(max_connections=4, max_keepalive_connections=2, keepalive_expiry=30.0),
    follow_redirects=False,
)
_QDRANT_HTTP = httpx.Client(
    timeout=httpx.Timeout(120.0, connect=3.0),
    limits=httpx.Limits(max_connections=8, max_keepalive_connections=4, keepalive_expiry=30.0),
    follow_redirects=False,
)
_CLIENTS_LOCK = threading.Lock()
_CLIENTS_CLOSED = False


def _keep_alive_value(value: str):
    """Keep numeric Ollama values numeric while allowing durations such as 5m."""
    try:
        return int(value)
    except (TypeError, ValueError):
        return value


def embed(text: str) -> list[float]:
    response = _OLLAMA_HTTP.post(
        f"{OLLAMA}/api/embed",
        json={"model": EMBED_MODEL, "input": text, "keep_alive": _keep_alive_value(EMBED_KEEP_ALIVE)},
    )
    response.raise_for_status()
    data = response.json()["embeddings"]
    if not data or not data[0]:
        raise ValueError("Ollama returned no embedding")
    return data[0]


def qdrant(method: str, path: str, payload: dict | None = None):
    response = _QDRANT_HTTP.request(method, f"{QDRANT}{path}", json=payload)
    response.raise_for_status()
    return response.json()


def close_clients() -> None:
    """Close pooled sockets on process shutdown; safe to call more than once."""
    global _CLIENTS_CLOSED
    with _CLIENTS_LOCK:
        if _CLIENTS_CLOSED:
            return
        _CLIENTS_CLOSED = True
        _OLLAMA_HTTP.close()
        _QDRANT_HTTP.close()


atexit.register(close_clients)
