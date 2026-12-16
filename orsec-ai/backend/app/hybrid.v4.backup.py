"""ORSEC hybrid retrieval — exact Arabic fiche ID first; semantic fallback.

Read-only Qdrant access. Does not access synthetic data or mutate collections.
"""
import re
import unicodedata
from typing import Any

from .common import embed, qdrant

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


def scroll_payloads(collection: str, region: str):
    offset = None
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
            if payload.get("region") == region and payload.get("review_status") != "synthetic_only" and not payload.get("synthetic"):
                yield point
        offset = batch.get("next_page_offset")
        if offset is None:
            break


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
    return choose_context(semantic_matches(collection, region, question)), "semantic", None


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
