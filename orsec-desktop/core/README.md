# Core Maven module

Artifact/name/version remain unchanged. `src/main/features/<feature>/java` contains the eleven documented compatibility source sets; their package remains dz.orsec.core. `src/main/java/dz/orsec` contains the extracted configuration, network, cache and documentary RAG packages. Maven build-helper registers every feature root from architecture.json. Resources remain at their original classpath locations.

Dependencies remain PostgreSQL JDBC 42.7.4, Gson 2.11.0, JavaFX Controls 21.0.2, SQLite JDBC 3.46.1.0 and slf4j-nop 1.7.36, plus their Maven transitive dependencies. The new build-helper plugin is 3.6.0.

Build from the desktop root with `mvn package`. Run `python3 scripts/check-architecture.py` and focused `python3 scripts/run-tests.py <TestName>` checks after preparing runtime dependencies. Each feature README identifies its first files and tests. Source-set separation preserves existing access and binary compatibility; remaining business/UI coupling is documented in the shared dependency guide.
