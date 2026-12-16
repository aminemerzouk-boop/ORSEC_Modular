# ORSEC refactoring report

The delivered repository separates the existing JavaFX application from the real Python RAG backend. It gives team members and future assistants a feature-level starting point while preserving existing Java binary names, package-private collaboration, records, database formats and launcher entry points.

## Changes and purpose

| Change | Why / compatibility |
|---|---|
| Original desktop under orsec-desktop; independent RAG under orsec-ai | Separate application lifecycles, dependencies and ownership; no new AI integration |
| 60 core classes assigned to 11 feature source sets | Smaller ownership/navigation units; original dz.orsec.core class names and visibility retained |
| AppPaths delegates to platform.config.ProfilePaths | Isolate profile policy; exact existing profile names and demo precedence preserved |
| Discovery delegates to platform.network.UdpDiscovery | Isolate UDP implementation; old Found and Responder public types/protocol remain |
| OrsecAiClient delegates to assistant.legacy.LegacyChatClient | Isolate experimental HTTP chat; unchanged /chat URL, timeout, response contract and behavior |
| ClientService delegates SQL load/save to platform.cache.SqliteCache | Separate persistence from replay/network synchronization; unchanged tables, Codec blobs and ordering |
| Maven build-helper registers source sets; offline source traversal updated | Keep the original core + seven-PC reactor and existing launch scripts usable |
| Added Maven preparation scripts | Supplied ZIP lacks documented runtime libraries/precompiled build; prepare dependencies/classes before existing launchers |
| Added navigation/dependency/ownership/change/test documentation and architecture checks | Locate relevant code without rereading both applications; keep declared source ownership reviewable |
| Added cache/API compatibility and 15 offline RAG contract tests | Verify extracted storage/HTTP boundaries and document the independent API without models or vector writes |

Only seven original desktop files have content changes. The file-by-file migration map covers all 302 original files with old/new SHA-256 values. Of those, 295 are byte-identical, including every RAG source/config/data/backup file, all SQL, resources, templates and licenses. The original README is preserved as orsec-desktop/README-before-refactoring.md. Historical sprint labels, Maven coordinates and original SHA256SUMS.txt were not silently rewritten. Uploaded archives remain untouched reference inputs.

## Implemented boundaries and deliberate limits

Feature roots use valid separate Maven source roots ending in java/dz/orsec/core. They are ownership/source organization boundaries, not independent Maven artifacts or isolated Java packages. Four extracted infrastructure packages have conventional package paths; architecture checks prevent them from depending on legacy features except SqliteCache's Domain/Codec contracts.

Many existing feature classes use package-private members and reflection-based tests. Bulk package renaming would require widened visibility or compatibility rewrites. It was deliberately avoided. DesktopApp, ServerEngine, WorkshopPane and MissionWorkspace remain large and cross-feature; the dependency guide explicitly records remaining cycles, including platform-to-feature rule calls. Domain and Codec remain shared contracts. This is a verified incremental architecture, not a claim that those remaining classes have been decomposed completely.

ServerEngine continues authoritative validation and atomic persistence/derived effects. ClientService keeps its existing synchronization monitor, optimistic replay, conflicts and profile switching. The SQLite extraction adds connection cleanup on schema-initialization failure, with no schema or successful-operation behavior change. No production records, ports, network headers, database schema, models, embedding dimensions, collection names or sample data were migrated.

The new RAG remains independent and byte-identical. /api/ask is not compatible with the existing /chat client. Its current supported query region is Tichy; Setif has three pending OCR samples only. Runtime model/image/vector/document dependencies are missing from the provided archive. Source-based readiness and the complete future adapter/contract/security/test roadmap are in docs/architecture/. No service was exposed, no vectors reindexed and no operational data path added.

## Validation and delivery

Both Maven reactors and the Linux build-preparation script pass. Public signatures match for all 128 original core class files. The full existing suite was attempted on baseline and final code, with focused reruns for a slow integration test and differing UX outcome; added regression checks were also executed. Final results: 19 desktop executable suites pass, two existing UI assertions fail on both versions, and the PostgreSQL test is not run. All 15 independent offline RAG tests pass. All seven Linux launch scripts pass a limited headless startup smoke check. Full details and platform/runtime limitations are in TEST_REPORT.md.

The ZIP is a source project with original assets and concise evidence. Generated target/build/lib/work directories, local toolchains, virtual environments, raw logs and test screenshots are excluded. Run the application-specific build/setup instructions to restore dependencies; this delivery does not fabricate missing runtime models or documents. Original archives are not duplicated inside the ZIP.

## How to modify one module next

1. Read AGENTS.md and docs/MODULE_INDEX.md; choose the feature/application.
2. Read its README and first class/method; inspect only direct dependencies that the change touches.
3. Keep changes local; coordinate shared records, Codec, persistence, authorization, shared UI and build-root edits with the affected owners.
4. Run the focused tests and architecture check; broaden to dependent/full suites for shared changes.
5. Update source ownership/migration guidance when paths or interfaces change. Prepare separate, narrow follow-up extractions for large coupled classes; keep the unactivated RAG integration in its next milestone.
