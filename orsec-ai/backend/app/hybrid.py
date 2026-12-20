"""ORSEC hybrid retrieval — exact Arabic fiche ID first; semantic fallback.

Read-only Qdrant access. Does not access synthetic data or mutate collections.
"""
import os
import re
import threading
import time
import unicodedata
from collections import OrderedDict
from typing import Any

from .common import embed, qdrant
from .keyword_rank import keyword_score


def _cache_ttl() -> float:
    try:
        return max(0.0, min(3600.0, float(os.getenv("RAG_SCROLL_CACHE_TTL_SECONDS", "30"))))
    except ValueError:
        return 30.0


_SCROLL_CACHE_TTL_SECONDS = _cache_ttl()
_SCROLL_CACHE_MAX_KEYS = 8
_SCROLL_CACHE: OrderedDict[tuple[str, str], tuple[float, tuple[dict, ...]]] = OrderedDict()
_SCROLL_CACHE_LOCK = threading.Lock()

# Regex handles Arabic suffixes and a limited variety of dashes/spaces.
DASH = r"[-‐‑‒–—−]"
FICHE_RE = re.compile(
    rf"(?<!\d)(0?9)\s*{DASH}\s*(\d{{1,2}})\s*{DASH}\s*([\u0621-\u064a])(?=\W|$)"
)
ARABIC_NORMALIZE = str.maketrans("أإآٱى", "ااااي")


def normalize_letter(letter: str) -> str:
    txt = str(letter).translate(ARABIC_NORMALIZE)
    txt = re.sub(r"[\u064b-\u065f\u0670\u0640]", "", txt)
    return txt


def fiche_id(text: str) -> str | None:
    if not text:
        return None
    m = FICHE_RE.search(unicodedata.normalize("NFKC", str(text)))
    if not m:
        return None
    return f"{int(m.group(1)):02d}-{int(m.group(2)):02d}-{normalize_letter(m.group(3))}"


def section_fiche_id(section: str) -> str | None:
    # Metadata is a heading. Only its first line should determine identity.
    return fiche_id(str(section or "").split("\n", 1)[0])


def _fetch_scroll_payloads(collection: str, region: str) -> tuple[dict, ...]:
    """Read the current region once; returned payloads are read-only by convention."""
    offset = None
    points = []
    while True:
        body: dict[str, Any] = {
            "limit": 100, "with_payload": True, "with_vector": False,
            "filter": {"must": [{"key": "region", "match": {"value": region}}]},
        }
        if offset is not None:
            body["offset"] = offset
        batch = qdrant("POST", f"/collections/{collection}/points/scroll", body)["result"]
        for point in batch.get("points", []):
            payload = point.get("payload") or {}
            if (payload.get("region") == region
                    and payload.get("review_status") != "synthetic_only"
                    and not payload.get("synthetic")):
                # Avoid retaining any extra Qdrant response data in the cache.
                points.append({"id": point.get("id"), "payload": dict(payload)})
        offset = batch.get("next_page_offset")
        if offset is None:
            break
    return tuple(points)


def clear_scroll_cache() -> None:
    """Clear the in-process read cache (also useful after a deliberate reindex)."""
    with _SCROLL_CACHE_LOCK:
        _SCROLL_CACHE.clear()


def scroll_payloads(collection: str, region: str):
    """Return non-synthetic payloads from a short-lived read-through cache.

    The current approved Tichy collection is small and only changes through
    deliberate operator ingestion. A short TTL avoids rescanning every Qdrant
    point for both lexical ranking and exact-fiche lookups on every question.
    Set RAG_SCROLL_CACHE_TTL_SECONDS=0 to disable caching during diagnostics.
    """
    ttl = _SCROLL_CACHE_TTL_SECONDS
    key = (collection, region)
    cached = None
    now = time.monotonic()
    if ttl > 0:
        with _SCROLL_CACHE_LOCK:
            entry = _SCROLL_CACHE.get(key)
            if entry is not None:
                cached_at, cached_points = entry
                if now - cached_at < ttl:
                    _SCROLL_CACHE.move_to_end(key)
                    cached = cached_points
                else:
                    _SCROLL_CACHE.pop(key, None)
    if cached is None:
        points = _fetch_scroll_payloads(collection, region)
        if ttl > 0:
            now = time.monotonic()
            with _SCROLL_CACHE_LOCK:
                # A concurrent request may have finished the same scan first.
                entry = _SCROLL_CACHE.get(key)
                if entry is not None and now - entry[0] < ttl:
                    points = entry[1]
                    _SCROLL_CACHE.move_to_end(key)
                else:
                    _SCROLL_CACHE[key] = (now, points)
                    _SCROLL_CACHE.move_to_end(key)
                    while len(_SCROLL_CACHE) > _SCROLL_CACHE_MAX_KEYS:
                        _SCROLL_CACHE.popitem(last=False)
    yield from points


def exact_fiche_matches(collection: str, region: str, identifier: str):
    results = []
    for point in scroll_payloads(collection, region):
        payload = point["payload"]
        if section_fiche_id(payload.get("section", "")) == identifier:
            results.append({"id": point.get("id"), "score": None,
                            "payload": payload, "retrieval": "exact_fiche"})
    # Tables are the main evidence for structured fiches.
    results.sort(key=lambda x: (x["payload"].get("kind") != "table",
                                x["payload"].get("block", 0),
                                x["payload"].get("segment", 0)))
    return results


def semantic_matches(collection: str, region: str, question: str, limit: int = 12):
    query = embed(question)
    data = qdrant("POST", f"/collections/{collection}/points/query", {
        "query": query, "limit": limit, "with_payload": True,
        "filter": {"must": [{"key": "region", "match": {"value": region}}]},
    })["result"]
    results = []
    for point in data.get("points", []):
        payload = point.get("payload") or {}
        if payload.get("synthetic") or payload.get("review_status") == "synthetic_only":
            continue
        results.append({"id": point.get("id"), "score": point.get("score"),
                        "payload": payload, "retrieval": "semantic"})
    return results


def keyword_matches(collection: str, region: str, question: str, limit: int = 18):
    """Keyword rank over the current small, read-only Tichy collection.

    At ~468 points a scroll is acceptable; for larger indexes use a Qdrant
    text index or dedicated BM25 engine rather than scanning every question.
    """
    results = []
    for point in scroll_payloads(collection, region):
        payload = point.get("payload") or {}
        score = keyword_score(question, payload.get("text", ""))
        if score > 0:
            results.append({"id": point.get("id"), "score": None,
                            "keyword_score": score, "payload": payload,
                            "retrieval": "keyword"})
    results.sort(key=lambda x: (-x["keyword_score"],
                                x["payload"].get("kind") == "table",
                                x["payload"].get("block", 0)))
    return results[:limit]


def hybrid_semantic_keyword(collection: str, region: str, question: str, max_sources: int = 5):
    """Fuse relevance signals and diversify by DOCX block.

    Exact fiche flow is unchanged and will still retrieve the correct table.
    """
    lexical = keyword_matches(collection, region, question)
    semantic = semantic_matches(collection, region, question, limit=24)
    candidates = {}
    for rank, item in enumerate(semantic):
        key = str(item["id"])
        # Weak contribution from semantic-only matches because these often
        # repeat unrelated tabular sections.
        x = dict(item)
        x["hybrid_score"] = 0.4 / (rank + 1)
        candidates[key] = x
    for rank, item in enumerate(lexical):
        key = str(item["id"])
        x = candidates.get(key, dict(item))
        # Keyword score favors 'مركز القيادة الثابت' and 'مهام ...' in body.
        x["hybrid_score"] = x.get("hybrid_score", 0.0) + item["keyword_score"]
        x["retrieval"] = "hybrid_keyword" if key in candidates else "keyword"
        candidates[key] = x
    ordered = sorted(candidates.values(), key=lambda x: -x["hybrid_score"])
    chosen, seen_blocks, seen_text = [], set(), set()
    for item in ordered:
        p = item["payload"]
        block = p.get("block")
        content = re.sub(r"\s+", " ", p.get("text", "")).strip()
        if not content or content in seen_text or block in seen_blocks:
            continue
        # Exclude weak semantic-only matches when strong keyword evidence exists.
        if lexical and item["hybrid_score"] < 0.7:
            continue
        seen_blocks.add(block)
        seen_text.add(content)
        chosen.append(item)
        if len(chosen) == max_sources:
            break
    return chosen


def choose_context(candidates: list[dict], max_sources: int = 5):
    """Retain tables, minimize near-duplicate headings and repeated chunks."""
    chosen = []
    seen_text = set()
    for item in candidates:
        p = item["payload"]
        content = (p.get("text") or "").strip()
        if not content:
            continue
        # Short repeated headings often crowd out table evidence.
        normalized = re.sub(r"\s+", " ", content).casefold()
        if normalized in seen_text:
            continue
        seen_text.add(normalized)
        chosen.append(item)
        if len(chosen) >= max_sources:
            break
    return chosen


def retrieve(collection: str, region: str, question: str):
    target = fiche_id(question)
    if target:
        exact = exact_fiche_matches(collection, region, target)
        if exact:
            return choose_context(exact), "exact_fiche", target
        # Crucial: do not substitute another fiche's table when an exact
        # identifier was requested but absent.
        return [], "exact_fiche_not_found", target
    return hybrid_semantic_keyword(collection, region, question), "hybrid_semantic_keyword", None


def format_sources(chosen: list[dict]):
    results = []
    for item in chosen:
        p = item["payload"]
        block = p.get("block", "?")
        segment = p.get("segment", 0)
        results.append({
            "ref": f"TICHY-B{block}-S{segment}",
            "score": item.get("score"),
            "kind": p.get("kind", "unknown"),
            "section": p.get("section", ""),
            "excerpt": (p.get("text") or "")[:500],
            "review_status": p.get("review_status", "provisional"),
            "retrieval": item.get("retrieval"),
        })
    return results


def evidence(chosen: list[dict], max_chars: int = 5200) -> str:
    """Keep prompt bounded for CPU Ollama with small context window."""
    fragments = []
    used = 0
    for item in chosen:
        p = item["payload"]
        label = f"SOURCE TICHY-B{p.get('block', '?')}-S{p.get('segment', 0)} [{p.get('kind', '')}]\n"
        chunk = p.get("text", "")
        remaining = max_chars - used - len(label) - 2
        if remaining < 150:
            break
        chunk = chunk[:min(2600, remaining)]
        fragment = label + chunk
        fragments.append(fragment)
        used += len(fragment) + 2
    return "\n\n".join(fragments)
