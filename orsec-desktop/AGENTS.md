# Desktop scope

Follow ../AGENTS.md and ../docs/MODULE_INDEX.md. Build from this directory.
`architecture.json` maps every existing core class to one feature source root.
Keep compatibility classes in dz.orsec.core until a separate migration is reviewed.
Maven build-helper registers all feature roots; both offline builders traverse them.
Resources stay in core/src/main/resources/dz/orsec/core so class-relative lookup remains valid.
Run `python3 scripts/check-architecture.py` after moves and `python3 scripts/run-tests.py <TestName>` after focused changes.
Shared platform changes need sync, Codec and persistence regression checks. The existing database test writes data: use only a disposable PostgreSQL instance.
