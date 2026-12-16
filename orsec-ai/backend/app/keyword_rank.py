"""Arabic/French lexical scoring for already-indexed ORSEC passages.

Use payload TEXT as evidence; never trust stale/incorrect `section` metadata
as evidence for keyword scoring. No third-party dependencies.
"""
import re
import unicodedata

ARABIC_DIACRITICS = re.compile(r"[\u064b-\u065f\u0670\u0640]")
WORD_RE = re.compile(r"[\u0621-\u064a]+|[a-z0-9]+", re.IGNORECASE)
STOP = {
    "ما", "هي", "هو", "عن", "من", "في", "على", "الى", "او", "و", "ل", "كيف", "حسب",
    "خلال", "التي", "الذي", "مخطط", "تيشي", "اورسك", "orsec", "بلدية",
    "quelles", "quels", "quelle", "quel", "sont", "dans", "avec", "pour", "selon",
    "plan", "tichy", "orsec", "des", "les", "une", "sur", "du", "de", "la", "le",
}


def normalize(value: str) -> str:
    s = unicodedata.normalize("NFKC", str(value or "")).lower()
    s = ARABIC_DIACRITICS.sub("", s)
    s = s.translate(str.maketrans("أإآٱىؤئ", "اااايوي"))
    # Tolerate prefixes with small orthographic variations while retaining root tokens.
    s = re.sub(r"[^\w\u0621-\u064a]+", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def terms(question: str) -> list[str]:
    toks = WORD_RE.findall(normalize(question))
    return list(dict.fromkeys(x for x in toks if len(x) > 1 and x not in STOP))


def content_for_scoring(text: str) -> str:
    # v3 writes 'القسم / Section: ...' as first line, often carrying a STALE heading.
    # Drop it to prevent spurious relevance from the metadata.
    s = str(text or "")
    if s.startswith("القسم / Section:"):
        s = "\n".join(s.splitlines()[1:]).strip()
    return s


def keyword_score(question: str, text: str) -> float:
    body = normalize(content_for_scoring(text))
    if not body:
        return 0.0
    qt = terms(question)
    if not qt:
        return 0.0
    tokens = set(WORD_RE.findall(body))
    matches = 0
    for term in qt:
        if term in tokens:
            matches += 1
        elif len(term) >= 5 and any(w.startswith(term) or term.startswith(w) for w in tokens if len(w) >= 5):
            matches += .6
    coverage = matches / len(qt)
    if coverage < .24:
        return 0.0
    score = 4.0 * coverage
    # Key Arabic phrase: matches full topic rather than generic 'leadership' headings.
    question_norm = normalize(question)
    for phrase, weight in (
        ("مركز القيادة الثابت", 2.5),
        ("مهام مركز القيادة الثابت", 4.0),
        ("مركز القيادة العملياتي", 2.0),
    ):
        p = normalize(phrase)
        if p in question_norm and p in body:
            score += weight
    if "مهام" in qt and "مهام" in tokens:
        score += 1.5
    # Document's first page is table of contents: don't present as substantive evidence.
    if re.search(r"(?m)^.{8,120}\s+\d{1,3}$", content_for_scoring(text)) and len(body) < 1000:
        score *= 0.45
    return score
