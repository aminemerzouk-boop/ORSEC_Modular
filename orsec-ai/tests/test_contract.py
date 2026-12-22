"""Offline contract checks. All HTTP clients are replaced; no vector writes or models."""
import json
import unittest
from pathlib import Path
from unittest.mock import patch

import httpx
from fastapi.testclient import TestClient
from app import answering, hybrid, main


def table(block=12, text='Première ligne: Unité | Responsable | Téléphone'):
    return {'id': str(block), 'score': 0.9, 'retrieval': 'exact_fiche', 'payload': {
        'region': 'tichy', 'kind': 'table', 'section': 'Fiche 09-07-س',
        'block': block, 'segment': 0, 'text': text, 'review_status': 'provisional'}}


def scenario_template():
    return {
        'schemaVersion': 1, 'id': 'scenario-test', 'exerciseOnly': True,
        'modules': [{'code': 'secours-evacuation'}], 'timeline': [{}, {}],
    }


def editorial_snapshot():
    return {
        'schemaVersion': 1,
        'plan': {'id': 'PLAN-TEST', 'version': 2, 'title': 'Plan de test isolé', 'status': 'BROUILLON'},
        'modules': [{
            'id': 'secours-evacuation', 'title': 'Secours et évacuation',
            'phases': [{'phase': 'Urgence', 'lead': 'Équipe A', 'deputy': 'Équipe B', 'contact': '',
                        'procedure': 'Transmettre les informations disponibles.'}],
        }],
        'facts': [{'ref': 'module.secours-evacuation.phase.0.lead', 'label': 'Responsable · urgence', 'value': 'Équipe A'}],
        'locations': [{
            'ref': 'module.secours-evacuation.phase.0.contact', 'planId': 'PLAN-TEST',
            'moduleId': 'secours-evacuation', 'moduleTitle': 'Secours et évacuation',
            'sectionId': 'responsibilities', 'fieldKey': 'phase.0.contact',
            'label': 'Contact · Urgence', 'value': '',
        }],
    }


def editorial_analysis_output():
    return {
        'summary': 'Une donnée de contact est absente et doit être confirmée.',
        'findings': [{
            'category': 'responsibility', 'severity': 'high',
            'location_ref': 'module.secours-evacuation.phase.0.contact',
            'issue': 'Aucun contact n’est renseigné pour la phase Urgence.',
            'correction': 'Demander au service responsable de confirmer le contact à inscrire.',
            'evidence_refs': ['module.secours-evacuation.phase.0.lead'],
            'confidence': 0.71, 'uncertainty': 'La donnée peut être conservée dans une fiche non transmise.',
        }],
        'missing_information': [],
    }


def scenario_example():
    modules = ['secours-evacuation']
    step = lambda title, minute, completion: {
        'id': f'example-step-{minute}', 'title': title, 'minutesFromStart': minute,
        'briefing': 'Situation fictive de test.', 'instruction': 'Action de jeu uniquement.',
        'participantModules': modules, 'expectedActions': ['Partager une synthèse fictive.'],
        'completion': {'type': completion},
    }
    return {
        'schemaVersion': 1, 'id': 'example-flood', 'title': 'Exemple fictif de crue',
        'language': 'fr-DZ', 'source': 'Test', 'exerciseOnly': True,
        'hazardType': 'Inondation', 'description': 'Exercice entièrement fictif.',
        'area': 'Lieu de test imaginaire', 'durationMinutes': 120, 'safetyNotice': 'Exercice uniquement.',
        'weather': {},
        'modules': [{'code': modules[0], 'required': True, 'responsibility': 'Coordination fictive.'}],
        'objectives': ['Coordonner les informations de jeu.'], 'zones': [], 'populationGroups': [],
        'teams': [], 'resources': [], 'facilities': [], 'shelters': [], 'reports': [], 'events': [],
        'missions': [], 'timeline': [step('Briefing', 0, 'participants-ready'), step('Bilan', 60, 'manual')],
        'successCriteria': ['Partager une synthèse fictive.'], 'debriefQuestions': [], 'facilitatorNotes': [],
    }


class ContractTests(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(main.app)

    def test_generation_output_schema_stays_aligned_with_desktop_contract(self):
        repository = Path(__file__).resolve().parents[2]
        desktop = json.loads((repository / 'orsec-desktop/docs/SCENARIO-JSON.schema.json').read_text(encoding='utf-8'))
        generated = main.SCENARIO_GENERATION_SCHEMA

        def resolve(node):
            if '$ref' in node:
                return desktop['$defs'][node['$ref'].rsplit('/', 1)[-1]]
            return node

        self.assertEqual(set(generated['properties']), set(desktop['properties']))
        self.assertEqual(set(generated['required']), set(desktop['required']))
        self.assertFalse(generated['additionalProperties'])
        self.assertFalse(desktop['additionalProperties'])
        self.assertEqual(
            set(generated['properties']['weather']['properties']),
            set(resolve(desktop['properties']['weather'])['properties']),
        )
        for collection in ('modules', 'zones', 'populationGroups', 'teams', 'resources',
                           'facilities', 'shelters', 'reports', 'events', 'missions', 'timeline'):
            source_item = resolve(desktop['properties'][collection]['items'])
            generated_item = generated['properties'][collection]['items']
            self.assertEqual(set(generated_item['properties']), set(source_item['properties']), collection)
            self.assertEqual(set(generated_item['required']), set(source_item['required']), collection)
            self.assertFalse(generated_item['additionalProperties'], collection)
        self.assertTrue(set(generated['properties']['timeline']['items']['properties']['completion']['properties'])
                        <= set(resolve(desktop['$defs']['timelineStep']['properties']['completion'])['properties']))

    def test_unsupported_region_never_retrieves(self):
        with patch.object(main, 'retrieve') as retrieve:
            self.assertEqual(self.client.post('/api/ask', json={'question': 'Bonjour', 'region': 'setif'}).status_code, 400)
            retrieve.assert_not_called()

    def test_empty_question_is_rejected(self):
        self.assertEqual(self.client.post('/api/ask', json={'question': ''}).status_code, 422)

    def test_question_length_limit(self):
        self.assertEqual(self.client.post('/api/ask', json={'question': 'x'*2001}).status_code, 422)

    def test_missing_exact_fiche_does_not_generate(self):
        with patch.object(main, 'retrieve', return_value=([], 'exact_fiche_not_found', '09-07-س')), patch.object(main.httpx, 'Client') as http:
            result = self.client.post('/api/ask', json={'question': 'Fiche 09-07-س'}).json()
        http.assert_not_called()
        self.assertEqual(result['answer'], answering.NO_INFO)
        self.assertEqual(result['citation_refs'], [])
        self.assertEqual(result['review_status'], 'provisional')
        self.assertEqual(result['requested_fiche'], '09-07-س')

    def test_table_headers_are_extracted_with_exact_reference(self):
        with patch.object(main, 'retrieve', return_value=([table()], 'exact_fiche', '09-07-س')), patch.object(main.httpx, 'Client') as http:
            result = self.client.post('/api/ask', json={'question': 'Quelles colonnes de la fiche 09-07-س ?'}).json()
        http.assert_not_called()
        self.assertIn('Responsable', result['answer'])
        self.assertEqual(result['citation_refs'], ['TICHY-B12-S0'])
        self.assertEqual(result['citation_status'], 'indexed_table_header')
        self.assertEqual(result['sources'][0]['review_status'], 'provisional')

    def test_retrieval_failure_is_503(self):
        with patch.object(main, 'retrieve', side_effect=httpx.ConnectError('offline')):
            self.assertEqual(self.client.post('/api/ask', json={'question': 'Bonjour'}).status_code, 503)

    def test_generation_failure_is_503(self):
        with patch.object(main, 'retrieve', return_value=([table()], 'hybrid_semantic_keyword', None)), patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.side_effect = httpx.ConnectError('offline')
            self.assertEqual(self.client.post('/api/ask', json={'question': 'Bonjour'}).status_code, 503)

    def test_generated_citations_are_removed_and_sources_are_provisional(self):
        with patch.object(main, 'retrieve', return_value=([table()], 'hybrid_semantic_keyword', None)), patch.object(main.httpx, 'Client') as client:
            response = client.return_value.__enter__.return_value.post.return_value
            response.json.return_value = {'response': 'Réponse.\nSOURCE: inventée\nTICHY-B99-S0'}
            result = self.client.post('/api/ask', json={'question': 'Bonjour'}).json()
        self.assertEqual(result['answer'], 'Réponse.')
        self.assertEqual(result['citation_status'], 'retrieved_sources_not_claim_verified')
        self.assertEqual(result['citation_refs'], [])
        self.assertEqual(result['sources'][0]['ref'], 'TICHY-B12-S0')

    def test_scenario_generation_uses_local_model_and_does_not_retrieve_or_mutate(self):
        generated = scenario_template()
        generated['title'] = 'Exercice fictif de test'
        example = scenario_example()
        with patch.object(main, 'retrieve') as retrieve, patch.object(main, 'qdrant') as vectors, patch.object(main.httpx, 'Client') as client:
            model = client.return_value.__enter__.return_value.post.return_value
            model.json.return_value = {'response': json.dumps(generated, ensure_ascii=False)}
            response = self.client.post('/api/scenario/generate', json={
                'prompt': 'Crée un exercice fictif de test.', 'template': scenario_template(),
                'examples': [example]})
            legacy_response = self.client.post('/api/scenario/generate', json={
                'prompt': 'Crée un exercice fictif de test.', 'template': scenario_template(),
                'examples': [json.dumps(example, ensure_ascii=False)]})
        payload = client.return_value.__enter__.return_value.post.call_args.kwargs['json']
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()['scenario'], generated)
        self.assertEqual(response.json()['review_status'], 'unverified')
        self.assertEqual(response.json()['examples_used'], 1)
        generation_schema = payload['format']
        self.assertIsInstance(generation_schema, dict)
        self.assertFalse(generation_schema['additionalProperties'])
        self.assertIn('objectives', generation_schema['properties'])
        self.assertNotIn('objective', generation_schema['properties'])
        zone_properties = generation_schema['properties']['zones']['items']['properties']
        self.assertIn('name', zone_properties)
        self.assertNotIn('title', zone_properties)
        self.assertIn('Crée un exercice fictif de test.', payload['prompt'])
        self.assertIn('Exemple fictif de crue', payload['prompt'])
        self.assertIn('EXEMPLES STRUCTURELS', payload['prompt'])
        self.assertIn('objectives (un tableau), jamais dans objective', payload['prompt'])
        self.assertIn('Pour chaque objet de zones', payload['prompt'])
        self.assertIn('name, posture, location, objective', payload['prompt'])
        self.assertIn('zones[]: id, name, posture, location, objective, notes', payload['prompt'])
        self.assertIn('jamais dans title', payload['prompt'])
        self.assertEqual(payload['options']['num_predict'], main.SCENARIO_NUM_PREDICT)
        self.assertEqual(payload['options']['num_ctx'], main.SCENARIO_NUM_CTX)
        self.assertEqual(legacy_response.status_code, 200)
        retrieve.assert_not_called()
        vectors.assert_not_called()

    def test_scenario_generation_falls_back_when_ollama_rejects_schema_format(self):
        generated = scenario_template()
        generated['title'] = 'Exercice de repli JSON'
        request = httpx.Request('POST', 'http://ollama:11434/api/generate')
        schema_rejection = httpx.Response(400, json={'error': 'unsupported JSON Schema format'}, request=request)
        json_reply = httpx.Response(200, json={'response': json.dumps(generated)}, request=request)
        with patch.object(main.httpx, 'Client') as client:
            post = client.return_value.__enter__.return_value.post
            post.side_effect = [schema_rejection, json_reply]
            response = self.client.post('/api/scenario/generate', json={
                'prompt': 'Crue fictive avec deux étapes.', 'template': scenario_template()})
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()['scenario']['title'], 'Exercice de repli JSON')
        calls = post.call_args_list
        self.assertEqual(len(calls), 2)
        self.assertIsInstance(calls[0].kwargs['json']['format'], dict)
        self.assertEqual(calls[1].kwargs['json']['format'], 'json')

    def test_scenario_generation_rejects_blank_oversized_and_non_demo_requests(self):
        template = scenario_template()
        self.assertEqual(self.client.post('/api/scenario/generate', json={'prompt': ' ', 'template': template}).status_code, 422)
        self.assertEqual(self.client.post('/api/scenario/generate', json={'prompt': 'x' * 2001, 'template': template}).status_code, 422)
        template['exerciseOnly'] = False
        self.assertEqual(self.client.post('/api/scenario/generate', json={'prompt': 'test', 'template': template}).status_code, 422)
        template['exerciseOnly'] = True
        template['oversizedTestField'] = 'x' * (48 * 1024)
        self.assertEqual(self.client.post('/api/scenario/generate', json={'prompt': 'test', 'template': template}).status_code, 413)

    def test_scenario_generation_rejects_invalid_examples_and_bounds_the_example_context(self):
        template = scenario_template()
        valid = json.dumps(scenario_example(), ensure_ascii=False)
        for example in ('not JSON', '{}', json.dumps({**scenario_example(), 'exerciseOnly': False}),
                        json.dumps({**scenario_example(), 'schemaVersion': 2})):
            response = self.client.post('/api/scenario/generate', json={
                'prompt': 'test', 'template': template, 'examples': [example]})
            self.assertEqual(response.status_code, 422)

        oversized = {**scenario_example(), 'description': 'x' * (48 * 1024)}
        self.assertEqual(self.client.post('/api/scenario/generate', json={
            'prompt': 'test', 'template': template,
            'examples': [json.dumps(oversized)]}).status_code, 422)
        self.assertEqual(self.client.post('/api/scenario/generate', json={
            'prompt': 'test', 'template': template, 'examples': [valid] * (main.MAX_SCENARIO_EXAMPLES + 1)}).status_code, 422)

        large_valid_example = scenario_example()
        large_valid_example['facilitatorNotes'] = ['x' * 1000] * 40
        large_json = json.dumps(large_valid_example, separators=(',', ':'))
        self.assertLessEqual(len(large_json.encode('utf-8')), main.MAX_SCENARIO_JSON_BYTES)
        self.assertEqual(self.client.post('/api/scenario/generate', json={
            'prompt': 'test', 'template': template, 'examples': [large_valid_example] * 13}).status_code, 413)

    def test_scenario_generation_rejects_invalid_model_json_and_reports_ollama_errors(self):
        for model_reply, expected_detail in (
            ({'response': 'not JSON'}, 'JSON mal formé'),
            ({'response': '{', 'done_reason': 'length'}, 'limite de génération'),
        ):
            with patch.object(main.httpx, 'Client') as client:
                client.return_value.__enter__.return_value.post.return_value.json.return_value = model_reply
                response = self.client.post('/api/scenario/generate', json={
                    'prompt': 'test', 'template': scenario_template()})
            self.assertEqual(response.status_code, 502)
            self.assertIn(expected_detail, response.json()['detail'])
        with patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.side_effect = httpx.ConnectError('offline')
            response = self.client.post('/api/scenario/generate', json={
                'prompt': 'test', 'template': scenario_template()})
            self.assertEqual(response.status_code, 503)
            self.assertIn('Ollama est inaccessible', response.json()['detail'])
        missing_model = httpx.Response(
            404, json={'error': "model 'llama3.2:latest' not found"},
            request=httpx.Request('POST', 'http://ollama:11434/api/generate'))
        with patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.return_value = missing_model
            response = self.client.post('/api/scenario/generate', json={
                'prompt': 'test', 'template': scenario_template()})
            self.assertEqual(response.status_code, 503)
            self.assertIn('model \'llama3.2:latest\' not found', response.json()['detail'])

    def test_editorial_analysis_uses_local_model_without_rag_or_vector_access(self):
        snapshot = editorial_snapshot()
        with patch.object(main, 'retrieve') as retrieve, patch.object(main, 'qdrant') as vectors, patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.return_value.json.return_value = {
                'response': json.dumps(editorial_analysis_output(), ensure_ascii=False)}
            response = self.client.post('/api/editorial/analyze', json={'snapshot': snapshot})
        result = response.json()
        self.assertEqual(response.status_code, 200)
        self.assertEqual(result['analysis_method'], 'local_model_no_rag')
        self.assertEqual(result['review_status'], 'unverified')
        self.assertEqual(result['findings'][0]['location_ref'], 'module.secours-evacuation.phase.0.contact')
        self.assertEqual(result['findings'][0]['evidence_refs'], ['module.secours-evacuation.phase.0.lead'])
        prompt = client.return_value.__enter__.return_value.post.call_args.kwargs['json']['prompt']
        self.assertIn('PLAN STRUCTURÉ LOCAL', prompt)
        self.assertIn('Équipe A', prompt)
        self.assertEqual(client.return_value.__enter__.return_value.post.call_args.args[0], f'{main.OLLAMA_URL}/api/generate')
        retrieve.assert_not_called()
        vectors.assert_not_called()

    def test_editorial_analysis_rejects_model_references_not_in_the_plan_copy(self):
        output = editorial_analysis_output()
        output['findings'][0]['evidence_refs'] = ['TICHY-B999-S0']
        with patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.return_value.json.return_value = {
                'response': json.dumps(output, ensure_ascii=False)}
            response = self.client.post('/api/editorial/analyze', json={'snapshot': editorial_snapshot()})
        self.assertEqual(response.status_code, 502)
        self.assertIn('donnée absente', response.json()['detail'])

    def test_editorial_analysis_rejects_unknown_locations_and_oversized_context(self):
        output = editorial_analysis_output()
        output['findings'][0]['location_ref'] = 'module.invente.procedure'
        with patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.return_value.json.return_value = {
                'response': json.dumps(output, ensure_ascii=False)}
            response = self.client.post('/api/editorial/analyze', json={'snapshot': editorial_snapshot()})
        self.assertEqual(response.status_code, 502)
        self.assertIn('emplacement absent', response.json()['detail'])
        snapshot = editorial_snapshot()
        snapshot['plan']['description'] = 'x' * (main.EDITORIAL_MAX_SNAPSHOT_BYTES + 1)
        response = self.client.post('/api/editorial/analyze', json={'snapshot': snapshot})
        self.assertEqual(response.status_code, 413)

    def test_editorial_suggestion_is_grounded_and_refuses_unknown_target(self):
        snapshot = editorial_snapshot()
        proposal = {
            'proposal': 'Le contact de la phase Urgence est à confirmer par le service responsable.',
            'evidence_refs': ['module.secours-evacuation.phase.0.lead'],
            'missing_information': ['Nom ou canal de contact à confirmer.'],
            'uncertainty': 'Le contexte ne précise pas de contact.',
        }
        with patch.object(main, 'retrieve') as retrieve, patch.object(main, 'qdrant') as vectors, patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.return_value.json.return_value = {
                'response': json.dumps(proposal, ensure_ascii=False)}
            response = self.client.post('/api/editorial/suggest', json={
                'snapshot': snapshot,
                'location_ref': 'module.secours-evacuation.phase.0.contact',
                'request': 'Proposer une formulation pour la section.'})
            unknown = self.client.post('/api/editorial/suggest', json={
                'snapshot': snapshot, 'location_ref': 'module.invente.contact', 'request': 'Rédiger.'})
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()['generation_method'], 'local_model_no_rag')
        self.assertIn('[À CONFIRMER PAR LE SERVICE COMPÉTENT]', client.return_value.__enter__.return_value.post.call_args.kwargs['json']['prompt'])
        self.assertEqual(unknown.status_code, 422)
        retrieve.assert_not_called()
        vectors.assert_not_called()

    def test_editorial_model_unavailability_returns_no_fallback(self):
        with patch.object(main.httpx, 'Client') as client:
            client.return_value.__enter__.return_value.post.side_effect = httpx.ConnectError('offline')
            response = self.client.post('/api/editorial/analyze', json={'snapshot': editorial_snapshot()})
        self.assertEqual(response.status_code, 503)
        self.assertIn('Aucun résultat de remplacement', response.json()['detail'])

    def test_health_fails_closed_when_services_are_down(self):
        with patch.object(main.httpx, 'Client', side_effect=httpx.ConnectError('offline')), patch.object(main, 'qdrant', side_effect=httpx.ConnectError('offline')):
            result = self.client.get('/health').json()
        self.assertFalse(result['ready'])

    def test_fiche_normalization(self):
        self.assertEqual(hybrid.fiche_id('Fiche 9 – 7 – أ'), '09-07-ا')

    def test_exact_fiche_miss_never_falls_back(self):
        with patch.object(hybrid, 'exact_fiche_matches', return_value=[]), patch.object(hybrid, 'hybrid_semantic_keyword') as fallback:
            self.assertEqual(hybrid.retrieve('test', 'tichy', 'Fiche 09-07-س'), ([], 'exact_fiche_not_found', '09-07-س'))
        fallback.assert_not_called()

    def test_context_deduplicates_text(self):
        self.assertEqual(len(hybrid.choose_context([table(), table(13)])), 1)

    def test_source_excerpts_are_bounded(self):
        source = hybrid.format_sources([table(text='a'*900)])[0]
        self.assertEqual(len(source['excerpt']), 500)
        self.assertEqual(source['review_status'], 'provisional')

    def test_synthetic_points_are_excluded(self):
        points = [table(), {**table(13), 'payload': {**table(13)['payload'], 'synthetic': True}}]
        with patch.object(hybrid, 'qdrant', return_value={'result': {'points': points, 'next_page_offset': None}}):
            self.assertEqual([p['id'] for p in hybrid.scroll_payloads('test', 'tichy')], ['12'])

    def test_semantic_points_exclude_synthetic_metadata(self):
        points = [table(), {**table(13), 'payload': {**table(13)['payload'], 'review_status': 'synthetic_only'}}]
        with patch.object(hybrid, 'embed', return_value=[0.1]), patch.object(hybrid, 'qdrant', return_value={'result': {'points': points}}):
            self.assertEqual([p['id'] for p in hybrid.semantic_matches('test', 'tichy', 'question')], ['12'])


if __name__ == '__main__':
    unittest.main()
