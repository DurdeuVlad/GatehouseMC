# Runtime libraries and modpack compatibility

## The problem

Gatehouse needs SQLite, and JDA with Kotlin and OkHttp for Discord. Forge and NeoForge give every Jar-in-Jar library its own Java module, and two modules may not export the same package. When another mod ships the same library, the game stops before any mod loads. This happened with GriefLogger (SQLite and protobuf) and with Iris (commons-collections4).

## The rule since 1.3.0

Gatehouse never puts a library where another mod can see it.

- The build writes each library to `META-INF/libraries/` inside the jar as a plain file, plus an `index.txt` with SHA-256 checksums (`gradle/private-libraries.gradle`).
- At start, `PrivateLibraries` unpacks them to `libraries/gatehousemc` in the server folder and checks them.
- `IsolatedClassLoader` loads them child first, so the copy of another mod is never used by mistake, in either direction.
- JDA and its libraries are loaded only when Discord is turned on.
- Gson and SLF4J come from the game.
- Fabric nests one public library, `fabric-permissions-api`, which is meant to be shared.

The special GriefLogger build of 1.2 is gone. The normal jar shares no package with GriefLogger any more.

## Checks

`tools/release/validate_artifact.py` fails when the index and the libraries differ, a checksum is wrong, a library sits in the outer jar or in Jar-in-Jar, or the loader metadata is wrong:

```bash
python -m unittest discover -s tools/release -p 'test_*.py'
python tools/release/validate_artifact.py \
  --artifact platform-neoforge/build/libs/gatehousemc-neoforge-mc1.21.1-1.4.0.jar \
  --loader neoforge --minecraft 1.21.1 --version 1.4.0
```

CI also boots the built jars on the oldest and a recent version of every loader and runs the whole workflow.

Boot a real pack after any change to the libraries. For 1.3.0 this was NeoForge 21.1.268 with 192 other mods: it started, recorded requests, and approve, deny, block and undo changed the whitelist correctly.

`tools/release/validate_server_modpack.py` finds empty or broken jars and duplicate mod ids in a server's `mods/` folder.
