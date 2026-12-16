"""Minimal HTTP clients for Ollama and Qdrant (local development only)."""
import os
import httpx

OLLAMA = os.getenv('OLLAMA_URL', 'http://ollama:11434').rstrip('/')
QDRANT = os.getenv('QDRANT_URL', 'http://qdrant:6333').rstrip('/')
CHAT_MODEL = os.getenv('CHAT_MODEL', 'llama3.2:latest')
EMBED_MODEL = os.getenv('EMBED_MODEL', 'qwen3-embedding:0.6b')
COLLECTION = os.getenv('COLLECTION', 'orsec_tichy_dev_v1')


def embed(text: str) -> list[float]:
    with httpx.Client(timeout=180.0) as client:
        response = client.post(f'{OLLAMA}/api/embed', json={'model': EMBED_MODEL, 'input': text, 'keep_alive': 0})
        response.raise_for_status()
        data = response.json()['embeddings']
    if not data or not data[0]:
        raise ValueError('Ollama returned no embedding')
    return data[0]


def qdrant(method: str, path: str, payload: dict | None = None):
    with httpx.Client(timeout=120.0) as client:
        response = client.request(method, f'{QDRANT}{path}', json=payload)
        response.raise_for_status()
        return response.json()
