"""Index Tichy DOCX as a *provisional* development knowledge base.

Usage: python -m app.ingest --limit 10
Never use the resulting collection for live crisis decisions.
"""
import argparse
import hashlib
from pathlib import Path
import uuid

from docx import Document
from docx.table import Table
from docx.text.paragraph import Paragraph

from .common import COLLECTION, embed, qdrant

SOURCE = Path('/data/approved/tichy/ORSEC TICHY 2026.docx')


def iter_blocks(path: Path):
    document = Document(path)
    for block_index, item in enumerate(document.iter_inner_content(), start=1):
        if isinstance(item, Paragraph):
            text = item.text.strip()
            kind = 'paragraph'
        elif isinstance(item, Table):
            lines = []
            for row in item.rows:
                cells = [cell.text.replace('\n', ' / ').strip() for cell in row.cells]
                if any(cells):
                    lines.append(' | '.join(cells))
            text = '\n'.join(lines)
            kind = 'table'
        else:
            continue
        if text:
            yield block_index, kind, text



def pieces(block_index: int, kind: str, text: str, size: int = 1200, overlap: int = 120):
    start = 0
    segment = 0

    while start < len(text):
        chunk = text[start:start + size]
        cleaned = chunk.strip()

        # Skip very short or meaningless passages
        if len(cleaned) >= 100:
            yield block_index, kind, segment, cleaned

        if start + size >= len(text):
            break

        start += size - overlap
        segment += 1



def ensure_collection(dim: int):
    path = f'/collections/{COLLECTION}'
    try:
        info = qdrant('GET', path)
        actual = info['result']['config']['params']['vectors']['size']
        if actual != dim:
            raise RuntimeError(f'Collection dimension {actual} differs from embedding dimension {dim}')
    except Exception as exc:
        # Only create if the collection is truly absent.
        import httpx
        if not isinstance(exc, httpx.HTTPStatusError) or exc.response.status_code != 404:
            raise
        qdrant('PUT', path, {'vectors': {'size': dim, 'distance': 'Cosine'}})


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--limit', type=int, default=10, help='Maximum chunks to index (0 means all)')
    args = parser.parse_args()
    if args.limit < 0:
        parser.error('--limit must be >= 0')
    if not SOURCE.is_file():
        raise SystemExit(f'Missing document: {SOURCE}')

    sha = hashlib.sha256(SOURCE.read_bytes()).hexdigest()
    vector_size = len(embed('Procédure ORSEC'))
    ensure_collection(vector_size)
    count = 0
    for block_number, kind, text in iter_blocks(SOURCE):
        for block, block_kind, segment, chunk in pieces(block_number, kind, text):
            if args.limit and count >= args.limit:
                print(f'Indexed {count} chunks (test limit reached).')
                return
            point_id = str(uuid.uuid5(uuid.NAMESPACE_URL, f'tichy:{sha}:{block}:{segment}'))
            point = {
                'id': point_id,
                'vector': embed(chunk),
                'payload': {
                    'region': 'tichy',
                    'document': SOURCE.name,
                    'document_sha256': sha,
                    'block': block,
                    'segment': segment,
                    'kind': block_kind,
                    'review_status': 'provisional',
                    'text': chunk,
                },
            }
            qdrant('PUT', f'/collections/{COLLECTION}/points?wait=true', {'points': [point]})
            count += 1
            print(f'Indexed chunk {count}: block={block}, segment={segment}', flush=True)
    print(f'Index complete: {count} chunks')


if __name__ == '__main__':
    main()
