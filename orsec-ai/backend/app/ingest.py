"""ORSEC Tichy development index v3.

Preserves DOCX block order, carries section/fiche context into chunks and
serializes tables with row labels. Does not certify that the underlying plan
is official/approved. Run --preview first.

Compatible with existing app.common (embed, qdrant, COLLECTION).
"""
import argparse
import hashlib
import re
import uuid
from pathlib import Path

from docx import Document
from docx.table import Table
from docx.text.paragraph import Paragraph

from .common import COLLECTION, embed, qdrant

SOURCE = Path('/data/approved/tichy/ORSEC TICHY 2026.docx')
REGION = 'tichy'
MIN_CHARS = 70
MAX_CHARS = 1400


def clean(text: str) -> str:
    text = text.replace('\u00a0', ' ')
    text = re.sub(r'[ \t]+', ' ', text)
    text = re.sub(r'\n{3,}', '\n\n', text)
    return text.strip()


def heading(text: str, style: str) -> bool:
    s = clean(text)
    if not s or len(s) > 220:
        return False
    st = (style or '').lower()
    if st.startswith(('heading', 'titre')):
        return True
    return bool(re.search(r'(?:البطاقة\s*رقم|fiche\s*(?:n[°o.]|numéro)|المقياس\s*رقم)', s, re.I))


def iter_blocks(path: Path):
    document = Document(path)
    for number, block in enumerate(document.iter_inner_content(), 1):
        if isinstance(block, Paragraph):
            txt = clean(block.text)
            if txt:
                yield number, 'paragraph', txt, block.style.name if block.style else ''
        elif isinstance(block, Table):
            rows = []
            for row in block.rows:
                cells = [clean(cell.text.replace('\n', ' / ')) for cell in row.cells]
                if any(cells):
                    rows.append(cells)
            if rows:
                yield number, 'table', rows, ''


def chunks(path: Path):
    """Stream coherent text chunks. Metadata block indices are 1-based DOCX blocks."""
    current_heading = ''
    buffer = []
    begin = None
    end = None
    kind = 'text'
    segment_by_block = {}

    def output():
        nonlocal buffer, begin, end, kind
        if not buffer:
            return None
        content = clean('\n\n'.join(buffer))
        result = None
        if len(content) >= MIN_CHARS:
            segment = segment_by_block.get(begin, 0)
            segment_by_block[begin] = segment + 1
            result = {'block': begin, 'block_end': end,
                      'segment': segment, 'kind': kind,
                      'section': current_heading, 'text': content}
        buffer = []
        begin = end = None
        kind = 'text'
        return result

    for number, typ, data, style in iter_blocks(path):
        if typ == 'paragraph':
            text = data
            if heading(text, style):
                emitted = output()
                if emitted:
                    yield emitted
                current_heading = text
                continue
            # Skip meaningless isolated page numbers and punctuation, but retain
            # substantial short labels by grouping them with following text.
            if re.fullmatch(r'[\d\s\-–—./]+', text):
                continue
            prefix = f'القسم / Section: {current_heading}\n' if current_heading else ''
            if not buffer:
                begin = number
                kind = 'text'
                buffer = [prefix] if prefix else []
            if len(clean('\n\n'.join(buffer) + '\n\n' + text)) > MAX_CHARS and len(buffer) > 1:
                emitted = output()
                if emitted:
                    yield emitted
                begin = number
                buffer = [prefix] if prefix else []
            # Split unusually long paragraphs instead of losing their end.
            if len(text) > MAX_CHARS:
                emitted = output()
                if emitted:
                    yield emitted
                for start in range(0, len(text), 1050):
                    part = text[start:start + 1100]
                    seg = segment_by_block.get(number, 0)
                    segment_by_block[number] = seg + 1
                    yield {'block': number, 'block_end': number, 'segment': seg,
                           'kind': 'text', 'section': current_heading,
                           'text': clean(prefix + part)}
                continue
            buffer.append(text)
            end = number
        else:
            emitted = output()
            if emitted:
                yield emitted
            rows = data
            # Repeat first row as potential table header, never as guaranteed
            # header: many ORSEC tables lack explicit column-header markup.
            raw_header = ' | '.join(rows[0])
            for start in range(0, len(rows), 5):
                group = rows[start:start + 5]
                prefix = f'القسم / Section: {current_heading}\n' if current_heading else ''
                lines = [f'Ligne {start + i + 1}: ' + ' | '.join(row)
                         for i, row in enumerate(group)]
                doc_text = clean(prefix + 'Tableau (texte extrait, vérifier la disposition originale):\n'
                                 + 'Première ligne: ' + raw_header + '\n' + '\n'.join(lines))
                # If a table group is huge, split it while keeping context.
                for part_index, offset in enumerate(range(0, len(doc_text), MAX_CHARS)):
                    part = doc_text[offset:offset + MAX_CHARS]
                    if len(part) < MIN_CHARS:
                        continue
                    seg = segment_by_block.get(number, 0)
                    segment_by_block[number] = seg + 1
                    yield {'block': number, 'block_end': number,
                           'segment': seg, 'kind': 'table', 'section': current_heading,
                           'text': part}
    emitted = output()
    if emitted:
        yield emitted


def ensure_collection(dim: int):
    import httpx
    route = f'/collections/{COLLECTION}'
    try:
        info = qdrant('GET', route)
        actual = info['result']['config']['params']['vectors']['size']
        if actual != dim:
            raise RuntimeError(f'Existing collection uses {actual} dimensions, current model has {dim}')
    except httpx.HTTPStatusError as exc:
        if exc.response.status_code != 404:
            raise
        qdrant('PUT', route, {'vectors': {'size': dim, 'distance': 'Cosine'}})


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--preview', action='store_true', help='Inspect chunks without calling Ollama or Qdrant')
    parser.add_argument('--limit', type=int, default=10, help='0 = entire document')
    args = parser.parse_args()
    if args.limit < 0:
        parser.error('--limit must be 0 or positive')
    if not SOURCE.exists():
        raise SystemExit(f'Source not found: {SOURCE}')
    if COLLECTION != 'orsec_tichy_dev_v3':
        raise SystemExit(f'For safety, set COLLECTION=orsec_tichy_dev_v3 (currently: {COLLECTION})')

    sha = hashlib.sha256(SOURCE.read_bytes()).hexdigest()
    if not args.preview:
        ensure_collection(len(embed('مخطط ORSEC للنجدة')))

    count = 0
    for piece in chunks(SOURCE):
        if args.limit and count >= args.limit:
            break
        point_id = str(uuid.uuid5(uuid.NAMESPACE_URL,
                                 f'{COLLECTION}:{sha}:{piece["block"]}:{piece["segment"]}'))
        if args.preview:
            print(f'\n#{count + 1} [{piece["kind"]}] DOCX blocks {piece["block"]}-{piece["block_end"]}, '
                  f'section={piece["section"][:85]!r}\n{piece["text"][:400]}', flush=True)
        else:
            payload = {**piece, 'region': REGION, 'document': SOURCE.name,
                       'document_sha256': sha, 'review_status': 'provisional',
                       'pipeline': 'orsec_rag_v3'}
            qdrant('PUT', f'/collections/{COLLECTION}/points?wait=true',
                   {'points': [{'id': point_id, 'vector': embed(piece['text']), 'payload': payload}]})
            print(f'Indexed {count + 1}: block={piece["block"]}, type={piece["kind"]}', flush=True)
        count += 1
    print(f'\n{ "Previewed" if args.preview else "Indexed" } {count} chunks in {COLLECTION}.')
    if args.limit:
        print('Limited run: --limit 0 processes all available chunks.')


if __name__ == '__main__':
    main()
