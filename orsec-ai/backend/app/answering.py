"""Pure, offline answer validation helpers for the ORSEC prototype.

These functions do not contact Ollama or Qdrant and never claim that an
unreviewed DOCX table is operationally authoritative.
"""
import re

NO_INFO = "Information non trouvée dans les passages consultés."

# Explicit table-column questions only; other requests still go through Ollama.
FIELDS_QUESTION = re.compile(
    r"(?:الحقول|الأعمدة|اعمدة|champs|colonnes|en[- ]?têtes|rubriques)", re.IGNORECASE
)
SOURCE_LINE = re.compile(r"(?im)^\s*(?:(?:source|sources|المصدر|المراجع)\s*[:：]|\[\s*source\s*[:：])[^\n]*$", re.IGNORECASE)
REF_TOKEN = re.compile(r"(?i)\b(?:SOURCE\s+)?TICHY-B\d+-S\d+\b")


def is_fields_question(question: str) -> bool:
    return bool(FIELDS_QUESTION.search(question or ""))


def extract_table_headers(text: str) -> list[str]:
    """Read actual `Première ligne:` from v3 extracted table chunks.

    We do not derive headers from subsequent row values, which can include
    private names or numbers, and we do not infer missing fields.
    """
    for line in (text or "").splitlines():
        marker = re.match(r"\s*Premi[eè]re ligne\s*:\s*(.*)$", line, re.IGNORECASE)
        if marker:
            fields = [re.sub(r"\s+", " ", x).strip() for x in marker.group(1).split("|")]
            return [x for x in fields if x]
    return []


def table_headers_answer(question: str, selected: list[dict]):
    """Return deterministic field names & exact table reference if available.

    Only handles questions explicitly asking for table columns. A valid answer
    derives solely from the actual retrieved table header, not language-model
    inference or the adjacent heading.
    """
    if not is_fields_question(question):
        return None
    for item in selected:
        payload = item.get("payload") or {}
        if payload.get("kind") != "table":
            continue
        headers = extract_table_headers(payload.get("text", ""))
        if not headers:
            continue
        ref = f"TICHY-B{payload.get('block', '?')}-S{payload.get('segment', 0)}"
        if sum('\u0600' <= c <= '\u06ff' for c in question) >= 4:
            answer = "الحقول الواردة في رأس الجدول هي: " + "، ".join(headers) + "."
        else:
            answer = "Les colonnes figurant dans le tableau sont : " + " ; ".join(headers) + "."
        return {"answer": answer, "citation_refs": [ref], "answer_method": "extracted_table_headers",
                "citation_status": "indexed_table_header"}
    return None


def sanitize_model_answer(answer: str) -> str:
    """Remove model-written citation strings: backend alone sets citation_refs.

    This does not fact-check model claims. Those remain flagged unverified.
    """
    clean = SOURCE_LINE.sub("", answer or "")
    clean = REF_TOKEN.sub("", clean)
    clean = re.sub(r"\n{3,}", "\n\n", clean).strip(" \n:-")
    return clean or NO_INFO
