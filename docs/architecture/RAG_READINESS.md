# RAG readiness and limitations

Current integration milestone: the JavaFX documentary adapter is implemented and tested with a mock API. Backend runtime/inference readiness is still not live-verified; see ../RAG_INTEGRATION_TEST_REPORT.md.

Assessment is source-based plus offline mocked contract tests; no live Ollama/Qdrant inference or document indexing was performed.

| Area | Implemented | Missing / limit |
|---|---|---|
| API | FastAPI v0.4.0, /health, /api/ask; bounded question length | No authentication, streaming, cancellation or API contract version negotiation. |
| Regions | Only tichy accepted by ask | Setif returns 400; OCR samples do not enable a Setif RAG collection. |
| Exact fiche | Arabic identifier normalization, heading-based matching; table preference; exact miss returns no evidence | Limited regex/formats; requires indexed heading metadata. |
| General retrieval | Keyword and semantic candidates, weighted fusion, text/block diversity | Collection scrolling per query; not an indexed lexical engine. Semantics/model quality and corpus completeness need live evaluation. |
| Responses | Deterministic table-column extraction for explicit fields questions; otherwise Llama with provisional prompt | No automated claim verification; sanitized citation text is not fact-checking. |
| Sources | Block/segment ref, section/kind/excerpt/review/retrieval fields | No serialized document hash/page/approval authority; 500-char excerpts can omit needed context. |
| Ingestion | DOCX paragraph/table blocks, stable UUID5 IDs from collection+document hash+block+segment; dimensionality check before upsert | Default limit is 10; document changes leave old-version chunks in place. No approval/version-retirement workflow. |
| OCR | PyMuPDF/Tesseract utility; Setif pages 14, 36, 70 with pending metadata, 250 DPI, ara+fra+eng | Original PDF absent; no complete Setif ingestion/retrieval path; quality unreviewed. |
| Offline operation | Named model/vector volumes, offline image policy, PowerShell backup/import/restore tools | Images, model blobs, Qdrant data and backups absent from archive. Offline capability depends on restoring them. |
| Testing | 15 added service-free API/retrieval/provenance tests | No measured live accuracy, latency, memory, native desktop integration or LAN security validation. |

## Active dependency map

main → hybrid + answering + common; hybrid → common + keyword_rank; common → httpx/Ollama/Qdrant. ingest → python-docx/common; ingestion → PyMuPDF/python-docx; ocr → PyMuPDF/subprocess Tesseract. fiche_test is a manual service utility including synthetic collection writes. rag.py and retrieval.py contain zero bytes. *.backup.py files are preserved historical code and are not active API modules.

compose.yaml defines Ollama image orsec-ollama:0.33.3 and Qdrant qdrant/qdrant:v1.20.3, both pull_policy=never, with named volumes orsec-ai-models and orsec-ai-vectors. compose.rag.yaml adds a locally built API with llama3.2:latest, qwen3-embedding:0.6b and orsec_tichy_dev_v3. Exact embedding size is not recoverable from this archive: it is derived from the runtime output and checked against the collection. common.py defaults to orsec_tichy_dev_v1 outside Compose. Preserve that original inconsistency; explicitly configure v3 to run the current ingestion/API path. Older START-HERE embedding guidance is not the active Compose setting.

The archive includes OCR sample data but no documents/approved/tichy DOCX, documents/approved/setif PDF, Docker images, GGUF/Ollama blobs, model/vector archives or persistent Qdrant collections. requirements.txt omits PyMuPDF; the separate OCR Dockerfile installs it and Tesseract languages. No single dependency file locks the entire document-inspection/OCR toolchain. These are readiness gaps, not changes made by this refactoring.

Manage-Data.ps1 supports ImportModels, Backup and Restore; it names models.tar, vectors.tar and images.tar, checks volume use and invokes volume-tool.sh. Restore/import are writes, not validation. Test-Stack.ps1 also creates a test collection; do not treat it as a read-only health check. None of those tools were executed. Their code and original data are byte-identical in the delivery.

Prompt evidence is capped at 5200 characters, with per-source fragments capped at 2600; generation requests num_ctx=2048 and num_predict=280. That does not ensure full evidence fits into the model's token window. The API's synchronous generation can be slow. /health only checks service/list/collection access; ready=true does not certify model tags, corpus quality or official document review. Development API publication remains localhost only.

The Java local assistant calculates from Domain state and local excerpts; the experimental Python /chat uses qwen2.5:7b without retrieval. Neither is equivalent to this Llama/Qdrant implementation. The implemented adapter/contract is documented in AI_INTEGRATION_PLAN.md; remaining remote deployment protections are in PC07_RAG_DEPLOYMENT.md. Documentary integration is active, with no operational data mutation path.
