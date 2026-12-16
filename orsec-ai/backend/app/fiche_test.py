"""Offline ORSEC test: exact-fiche table lookup and isolated fictional RAG.

Run from /code with python -m app.fiche_test <command>.
No modifications to approved documents, production collections or API.
"""
import argparse
import json
import os
import re
import uuid

import httpx
from .common import embed, qdrant

OFFICIAL = 'orsec_tichy_dev_v3'
SYNTHETIC = 'orsec_synthetic_test_v1'
OLLAMA_URL = os.getenv('OLLAMA_URL', 'http://ollama:11434').rstrip('/')
MODEL = os.getenv('CHAT_MODEL', 'llama3.2:latest')

# Fictional scenario ONLY: the values are not actual ORSEC records.
RECORDS = [
    {'id': 'SIM-07', 'fiche': '09-07-س', 'region': 'tichy',
     'unit': 'Unité SIM-07', 'responsable': 'Karim Testani',
     'suppleant': 'Nadia Exemple', 'fonction': 'Responsable d’unité',
     'secteur': 'Hébergement temporaire', 'adresse': 'Site fictif Tichy-SIM-01',
     'telephone': 'SIM-0007 (non joignable)', 'email': 'unite07@example.invalid'},
    {'id': 'SIM-12', 'fiche': '09-07-س', 'region': 'tichy',
     'unit': 'Unité SIM-12', 'responsable': 'Samir Fictif',
     'suppleant': 'Leïla Démo', 'fonction': 'Responsable d’unité',
     'secteur': 'Hébergement temporaire', 'adresse': 'Site fictif Tichy-SIM-12',
     'telephone': 'SIM-0012 (non joignable)', 'email': 'unite12@example.invalid'},
]


def normalized_fiche(value):
    """Normalize Arabic letter variants and fiche punctuation (not meaning)."""
    value = str(value or '').translate(str.maketrans('أإآٱ', 'اااا'))
    value = re.sub(r'[\u064b-\u065f\u0670\u0640]', '', value)
    value = re.sub(r'[\u200c-\u200f]', '', value)
    value = re.sub(r'[‐‑‒–—−]', '-', value)
    value = re.sub(r'\s+', '', value)
    return value


def find_fiche_label(text):
    # Restrict to the heading segment, rather than a body mentioning another fiche.
    lines = str(text or '').splitlines()
    section = lines[0] if lines else ''
    m = re.search(r'09\s*[-–—]\s*07\s*[-–—]\s*([\u0621-\u064a])', section)
    return normalized_fiche('09-07-' + m.group(1)) if m else None


def scroll_all(collection):
    offset = None
    while True:
        req = {'limit': 100, 'with_payload': True, 'with_vector': False}
        if offset is not None:
            req['offset'] = offset
        res = qdrant('POST', f'/collections/{collection}/points/scroll', req)['result']
        for item in res.get('points', []):
            yield item['payload']
        offset = res.get('next_page_offset')
        if offset is None:
            break


def inspect_official():
    desired = normalized_fiche('09-07-س')
    records = [p for p in scroll_all(OFFICIAL)
               if find_fiche_label(p.get('section')) == desired]
    records.sort(key=lambda p: (p.get('block', 0), p.get('segment', 0)))
    print(f'EXACT FICHE 09-07-س: {len(records)} chunks in {OFFICIAL}')
    for p in records:
        print(f"\nBLOCK={p.get('block')} SEGMENT={p.get('segment')} KIND={p.get('kind')}")
        excerpt = p.get('text', '')
        if p.get('kind') == 'table':
            # Mask data rows by default to avoid exposing personal information.
            lines = excerpt.splitlines()
            for line in lines[:3]:
                print(line[:300])
            print('[Table data rows hidden. Inspect locally with source document permissions.]')
        else:
            print(excerpt[:220])
    if not any(p.get('kind') == 'table' for p in records):
        raise SystemExit('No table found for exact fiche; check v3 index completion.')
    print('\nPASS: at least one exact-fiche table is indexed. This is not an accuracy certification.')


def ensure_synthetic_collection(dim):
    try:
        info = qdrant('GET', f'/collections/{SYNTHETIC}')
    except httpx.HTTPStatusError as exc:
        if exc.response.status_code != 404:
            raise
        qdrant('PUT', f'/collections/{SYNTHETIC}',
               {'vectors': {'size': dim, 'distance': 'Cosine'}})
        return
    actual = info['result']['config']['params']['vectors']['size']
    if actual != dim:
        raise RuntimeError(f'Synthetic collection dimension mismatch: {actual} vs {dim}')


def index_synthetic():
    documents = []
    for record in RECORDS:
        fields = '\n'.join(f'{k}: {v}' for k, v in record.items())
        documents.append((record['id'], 'SIMULATION — DONNÉES FICTIVES\n' + fields))
    vectors = [embed(text) for _, text in documents]
    ensure_synthetic_collection(len(vectors[0]))
    for (key, content), vector in zip(documents, vectors):
        point_id = str(uuid.uuid5(uuid.NAMESPACE_URL, f'{SYNTHETIC}:{key}'))
        qdrant('PUT', f'/collections/{SYNTHETIC}/points?wait=true', {'points': [{
            'id': point_id, 'vector': vector,
            'payload': {'record_id': key, 'text': content, 'region': 'tichy',
                        'fiche': '09-07-س', 'kind': 'synthetic_record',
                        'review_status': 'synthetic_only', 'synthetic': True}
        }]})
        print(f'Indexed FICTIONAL record {key} in {SYNTHETIC}')
    print('Official collections were not modified.')


def ask_synthetic(question, record_id):
    # Exact record ID lookup: no semantic-neighbor ambiguity.
    records = [p for p in scroll_all(SYNTHETIC) if p.get('record_id') == record_id]
    if not records:
        print('No matching synthetic record. Information non trouvée dans les passages consultés.')
        return
    context = records[0]['text']
    prompt = ("Tu es un assistant de TEST ORSEC. Les données ci-dessous sont FICTIVES. "
              "Réponds uniquement à la question depuis ces données, en français. "
              "Ne fabrique aucune valeur absente. Si une valeur demandée est absente, "
              "réponds exactement : Information non trouvée dans les passages consultés.\n\n"
              f"CONTEXTE:\n{context}\n\nQUESTION:\n{question}\n\nRÉPONSE:")
    with httpx.Client(timeout=300) as client:
        result = client.post(f'{OLLAMA_URL}/api/generate', json={
            'model': MODEL, 'prompt': prompt, 'stream': False,
            'options': {'temperature': 0, 'num_predict': 180}
        })
        result.raise_for_status()
        answer = result.json().get('response', '').strip()
    print('SOURCE: SIMULATION — DONNÉES FICTIVES / ' + record_id)
    print('ANSWER: ' + answer)


def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest='command', required=True)
    sub.add_parser('inspect-official', help='Read-only check of real fiche 09-07-س')
    sub.add_parser('index-synthetic', help='Index only fictional records into separate collection')
    ask = sub.add_parser('ask-synthetic', help='Exact-record test with Llama 3.2')
    ask.add_argument('--record', default='SIM-07')
    ask.add_argument('--question', default='Qui est le responsable et qui est sa suppléante ?')
    args = parser.parse_args()
    if args.command == 'inspect-official':
        inspect_official()
    elif args.command == 'index-synthetic':
        index_synthetic()
    else:
        ask_synthetic(args.question, args.record)


if __name__ == '__main__':
    main()
