# Architectural Decision Log (ADR)

This document records the accepted foundational decisions for Whitelist Request Mod. Update it when a decision materially changes; do not create a competing undocumented architecture.

---

## ADR-001 — Minecraft 1.21.1 Fabric / Java 21 initial target

- **Status:** Accepted
- **Context:** The project is intended to match the modern baseline of HeapHammer and target a concrete modded-server environment rather than over-generalizing before the first working release.
- **Decision:** v1 targets Minecraft **1.21.1**, Fabric, Java 21. Bootstrap dependency pins from HeapHammer's 1.21.1 trunk, then pin any necessary compatible updates explicitly.
- **Rejected:** Multi-loader from day one; multiple Minecraft versions in one implementation milestone.
- **Consequences:** Faster convergence, simpler Mixin verification, smaller E2E matrix. Future ports must preserve core boundaries.

---

## ADR-002 — Raw `online-mode=false` is the primary supported deployment

- **Status:** Accepted
- **Context:** The target servers intentionally run without Mojang authentication and without an authentication proxy.
- **Decision:** Raw offline mode is a first-class product requirement and release test configuration.
- **Rejected:** Requiring `online-mode=true`, Velocity, or a client auth mod.
- **Consequences:** Offline username/UUID must be documented as unauthenticated. Username impersonation remains possible by design of Minecraft offline mode.

---

## ADR-003 — Exact offline profile + normalized-name workflow key

- **Status:** Accepted
- **Context:** Offline UUIDs are deterministic from username and therefore casing can produce different UUIDs. Pure UUID deduplication allows casing spam; pure lowercase identity would lose the exact profile Minecraft expects.
- **Decision:** Store both exact username/UUID and `Locale.ROOT` normalized username. The first exact profile owns an active request; the normalized name prevents simultaneous pending case variants.
- **Consequences:** Approval whitelists the first exact requested profile. Later case variants are audit/attempt context, not silent approval-target changes.

---

## ADR-004 — Vanilla whitelist remains canonical access control

- **Status:** Accepted
- **Context:** Replacing vanilla whitelist would reduce compatibility with other mods/tools and create a split-brain access model.
- **Decision:** The workflow DB stores requests, not an alternative allowlist. Approval mutates Minecraft's own `Whitelist` through a Fabric adapter.
- **Rejected:** Custom allow/deny check that bypasses `PlayerManager`; direct JSON ownership of `whitelist.json`.
- **Consequences:** Other vanilla-compatible tools continue to see approved players. Manual admin whitelist changes remain authoritative.

---

## ADR-005 — Hexagonal architecture with a pure Java core

- **Status:** Accepted
- **Context:** Login mappings, Discord APIs, Telegram transport, and persistence will evolve independently.
- **Decision:** Core domain/application logic is pure Java behind ports. Minecraft, SQLite, Discord, and Telegram are adapters.
- **Rejected:** `MainMod.java` orchestration with direct calls from bot listeners to Minecraft/SQL.
- **Consequences:** Unit-testable state machine and future provider/loader portability at the cost of explicit interfaces.

---

## ADR-006 — Observe `PlayerManager#checkCanJoin` whitelist return

- **Status:** Accepted, subject to live 1.21.1 bytecode verification
- **Context:** A generic disconnect event cannot distinguish whitelist denial from bans/server-full/etc. Redirecting the whitelist call is more conflict-prone.
- **Decision:** Preferred Mixin injects at return of 1.21.1 `PlayerManager#checkCanJoin(SocketAddress, GameProfile)`, identifies the vanilla translatable key `multiplayer.disconnect.not_whitelisted`, enqueues the request attempt, and may replace only the rejection message.
- **Rejected:** Generic disconnect listener; wholesale overwrite of `checkCanJoin`; primary `@Redirect` of `isWhitelisted`.
- **Consequences:** Minimal interference with vanilla admission ordering. If compatibility evidence invalidates the return-key approach, update this ADR before changing strategy.

---

## ADR-007 — Async persistence worker + admission cache

- **Status:** Accepted
- **Context:** The login check occurs on latency-sensitive Minecraft/network execution paths. SQLite/network calls must not block them.
- **Decision:** Login hook reads an in-memory admission cache and offers a bounded command to a dedicated worker. SQLite transactions run off-thread.
- **Rejected:** JDBC call inside Mixin; waiting for Discord/Telegram before returning kick response.
- **Consequences:** Very short crash window exists between enqueue and DB commit; queue saturation must fail visibly/degraded rather than block.

---

## ADR-008 — SQLite workflow store with persistent outbox

- **Status:** Accepted
- **Context:** Single-server deployment needs durable requests, audit, restart recovery, and provider retry without external infrastructure.
- **Decision:** Use SQLite with migrations and a persistent integration outbox.
- **Rejected:** JSON flat files; external database as mandatory v1 dependency; integration-only message state.
- **Consequences:** Simple deployment, transactional compare-and-set, easy backup. DB I/O must be isolated from Minecraft threads.

---

## ADR-009 — `RESOLVING` approval state for cross-system consistency

- **Status:** Accepted
- **Context:** Approval must atomically win against other decisions but also perform a Minecraft-side whitelist mutation outside the SQLite transaction.
- **Decision:** CAS `PENDING -> RESOLVING`, perform vanilla whitelist mutation on server thread, then finalize `APPROVED`; on failure reset `PENDING`. Startup recovery inspects interrupted `RESOLVING` requests.
- **Rejected:** Whitelist first then update DB; DB approve first then best-effort whitelist with no recovery.
- **Consequences:** Slightly more state complexity, but no contradictory approve/deny race and crash behavior is recoverable.

---

## ADR-010 — Strategy-based approval interfaces; Discord primary / Telegram fallback

- **Status:** Accepted
- **Context:** External admin interfaces must be extensible. Discord is preferred operationally; Telegram is desired as backup, with more providers later.
- **Decision:** Define an `ApprovalInterface` port and router. Default `PRIMARY_FALLBACK` order is Discord → Telegram. Also support configurable `FANOUT`.
- **Rejected:** Hard-coded Discord bot; duplicated per-provider business logic.
- **Consequences:** Core does not care which UI resolves a request. Additional providers can be added without changing decision semantics.

---

## ADR-011 — JDA for Discord, JDK `HttpClient` for Telegram

- **Status:** Accepted
- **Context:** Discord gateway protocol is complex and mature JDA support exists; Telegram Bot API is simple HTTP/long polling and does not require a wrapper for the v1 surface.
- **Decision:** Use pinned JDA 6.x for Discord. Implement Telegram with Java 21 `HttpClient` + JSON handling against official Bot API.
- **Rejected:** Hand-written Discord gateway; extra Telegram framework dependency.
- **Consequences:** Mature Discord behavior with minimal Telegram dependency surface.

---

## ADR-012 — JSON configuration + environment secret expansion

- **Status:** Accepted
- **Context:** The config needs nested provider settings and secret references. Adding a TOML parser is not necessary for v1.
- **Decision:** `config/whitelistrequest/config.json`, with `${ENV_VAR}` expansion performed in memory and strict validation.
- **Rejected:** Storing secrets only as literals; adding a config parser solely for syntax preference.
- **Consequences:** Low dependency count, predictable schema. Expanded tokens must never be persisted or logged.

---

## ADR-013 — `BLOCKED` controls request creation, not vanilla bans

- **Status:** Accepted
- **Context:** “Block request spam” and “ban a player from the server” are different administrative actions.
- **Decision:** Block inserts `identity_blocks` for normalized username and prevents future request creation. It does not write vanilla ban lists in v1.
- **Consequences:** Clear separation of concerns and no accidental punishment beyond request workflow.

---

## ADR-014 — No player IP persistence

- **Status:** Accepted
- **Context:** IP address is unnecessary for the core request workflow and increases privacy/security responsibility.
- **Decision:** Do not store IP addresses in v1.
- **Consequences:** Smaller data footprint; operators needing network-level controls use existing server/firewall/ban tooling.

---

## ADR-015 — Real dedicated-server E2E is a release gate

- **Status:** Accepted
- **Context:** Unit tests cannot prove Mixins, loader packaging, offline login protocol, or vanilla whitelist behavior.
- **Decision:** The acceptance suite must boot a real Minecraft 1.21.1 Fabric dedicated server and connect an offline-mode protocol client. Build success alone is never release proof.
- **Consequences:** CI is slower and more operationally involved, but runtime confidence is materially higher.

---

## ADR-016 — Full Project Rebrand to GatehouseMC

- **Status:** Accepted
- **Context:** The project transitioned from the generic working title `Whitelist Request Mod` (`whitelistrequest`) to the canonical product identity **GatehouseMC** (`gatehousemc`), accompanied by distinct brand assets (gatehouse pixel logo and banner).
- **Decision:**
  - Official mod id is `gatehousemc`.
  - Jar output name is `gatehousemc-<version>.jar`.
  - Java base package is `com.gatehousemc`.
  - Primary and only public textual command root is `/gatehouse`; the 1.2.0
    command contract intentionally removes `/gh` and `/wlreq` aliases.
  - Default config path is `config/gatehousemc/` with transparent automatic migration from legacy `config/whitelistrequest/`.
  - In-jar assets and translation bundles are housed under `/assets/gatehousemc/`.
- **Consequences:** Consistent, unified branding across repository, jar metadata, fabric loader, documentation, and operational interfaces while retaining 100% backward compatibility for existing deployments.

---

## ADR-017 — Loader-neutral core with isolated loader build lanes

- **Status:** Accepted
- **Context:** GatehouseMC needs Fabric, Forge, and NeoForge artifacts without copying request, decision, persistence, or provider logic into each loader adapter. ForgeGradle 6 also rejects the Gradle 9 toolchain used by modern Fabric/NeoForge builds.
- **Decision:** Keep business logic in a loader-neutral `core` module. Each loader owns only its lifecycle, command, whitelist, and Mixin adapter. Fabric and NeoForge use the Gradle 9.5 wrapper; Forge 1.20.1 is an explicitly isolated Gradle 8.8 lane selected with `-PenableForge`. Every distributable jar is checked for its own loader metadata, exact Minecraft dependency, entrypoint, and nested runtime dependencies before release.
- **Rejected:** One shared loader project with conditional source hacks; publishing a jar for a loader/version that only compiled but did not pass artifact and dedicated-server gates; silently using Gradle 9 for ForgeGradle.
- **Consequences:** The 1.2.0 proof targets are Fabric 1.21.1, Forge 1.20.1, and NeoForge 1.21.1. Older artifacts remain historical compatibility entries until their per-version source builds and live-server tests are restored. CI builds the proof targets, while the support matrix prevents planned rows from being published accidentally.

---

## ADR-018 — Loader-qualified support branches and release tags

- **Status:** Superseded by ADR-019 for GitHub release-page identity; the
  support-branch portion remains accepted.
- **Context:** A Minecraft version alone does not identify a distributable artifact. Fabric, Forge, and NeoForge have different APIs, toolchains, metadata, and server proofs, so a version-only branch or tag can publish the wrong binary.
- **Decision:** Maintain active targets on `support/<loader>/<minecraft>` branches. The former loader-qualified GitHub tags remain historical provenance only.
- **Rejected:** Merging support branches into one loader-specific implementation or using a tag to publish a target that has not passed its own gates.
- **Consequences:** The support-branch, build-lane, clean-server-proof, and artifact-provenance requirements remain per target.

## ADR-019 — One GitHub release page per mod version

- **Status:** Accepted
- **Context:** A loader-qualified GitHub page made users choose among three pages for one mod version, even though each page was already a separately validated asset. GitHub Releases supports multiple downloadable assets on one release page.
- **Decision:** Use one canonical GitHub tag `v<mod-version>` on the reviewed `main` commit. The release workflow resolves the ready targets from `.github/support-matrix.json`, builds and smoke-tests Fabric, Forge, and NeoForge independently, then uploads one loader-qualified JAR per target and one combined `checksums.txt` to that single page. Modrinth versions and CurseForge files retain loader-qualified names and metadata.
- **Rejected:** A single ambiguous JAR, silently replacing loader-qualified filenames, or continuing to create one GitHub page per loader.
- **Consequences:** Release-page discovery is version-wide, while target provenance and storefront compatibility remain explicit in asset names, support branches, matrix rows, and per-loader validation evidence. Existing loader-qualified 1.2.1 pages are migration history and are removed only after the combined `v1.2.1` page is verified.

---

## ADR-020: Private runtime libraries

- **Status:** Accepted (1.3.0)
- **Context:** Jar-in-Jar libraries collided with the same libraries in other mods and stopped the server before any mod loaded.
- **Decision:** Ship libraries as plain files with checksums and load them in a child-first class loader. Load JDA only when Discord is on.
- **Rejected:** Relocating packages, because SQLite binds native code to its class names and Kotlin metadata breaks; a special build per conflicting mod.
- **Consequences:** Gatehouse cannot collide with another mod's library. The Discord adapter must live in the private loader and is created by reflection.

---

## ADR-021: Whitelist the profile the server saw

- **Status:** Accepted (1.3.0), extends ADR-002 and ADR-003
- **Context:** Computing the offline UUID from the name whitelisted the wrong profile on online-mode servers, behind proxies and with Floodgate.
- **Decision:** Store the UUID of the refused login and whitelist exactly that profile. Requests from 1.2 without one get it on the next attempt.
- **Consequences:** Every login setup the server accepts is supported.

---

## ADR-022: Pair a chat with a one-time code

- **Status:** Accepted (1.3.0)
- **Context:** Setup asked for guild, channel and user IDs, which needs Discord's developer mode, and Telegram has no visible IDs at all.
- **Decision:** The bot connects with only a token. An operator gets a code in the game that works once, for 10 minutes. Entering it in a chat stores that chat and makes the sender a manager. Telegram uses its `?start=` links for the same code.
- **Rejected:** Binding to the first chat that writes to the bot, because anyone can find a public bot.
- **Consequences:** Whoever has the code within 10 minutes becomes a manager, so only `gatehousemc.manage` can ask for one.

---

## ADR-023: Fabric 1.20.1 is a second build of the same source

- **Status:** Accepted (1.4.0)
- **Context:** Fabric 1.20.1 was last served by 1.0.2 from its own branch. Fixes had to be copied to that branch by hand, and were not. Every Minecraft class Gatehouse uses on Fabric has the same Yarn name in 1.20.1 and 1.21.1.
- **Decision:** `platform-fabric-1201` compiles the root source tree against Minecraft 1.20.1 for Java 17. It has no source files of its own. Both Fabric jars leave in the same release, and CI plays the full workflow on a real server for each.
- **Rejected:** A `support/fabric/1.20.1` branch, because it drifts; one jar for both versions, because the 1.21.1 jar is Java 21 and an untested Minecraft range would hide breakage.
- **Consequences:** Shared Fabric code must compile on Java 17 and against both versions. If a class ever differs, the project gets its own copy of that one file.

## ADR-024: Mojang names everywhere, and Minecraft 26.x as shared source plus a few overrides

- **Status:** Accepted (1.5.0)
- **Context:** Minecraft 26.1 and later ship without obfuscation, and Yarn has no build for them. The login check, the whitelist types, chat click events and operator levels also changed there. The calls Gatehouse makes are the same on 26.1.2 and 26.3.
- **Decision:**
  - The Fabric source uses Mojang's official names on every version. Fabric and NeoForge code now share class names.
  - `platform-fabric-2612`, `platform-fabric-263`, `platform-neoforge-2612` and `platform-neoforge-263` compile the shared source. A file in `platform-fabric-26` or `platform-neoforge-26` replaces the shared file with the same path (`gradle/shared-sources.gradle`).
  - Each Minecraft version gets its own jar, and all jars leave in one release (ADR-019).
  - The Fabric 26.x jars bundle `fabric-permissions-api` 0.7.0, not a newer one. 0.7.1 changed the callback that permission mods implement, and Fabric loads the newest bundled copy for every mod, so a newer copy breaks all permission checks of LuckPerms 5.5.85.
  - The chat buttons keep running commands directly. On Fabric 26.x the Minecraft client asks the player to confirm. Gatehouse does not work around it, because the screen protects staff from commands hidden in chat.
- **Rejected:** One branch per Minecraft version, because fixes had to be copied by hand and were not (ADR-023); one jar for 26.1.2 and 26.3, because the store and the server owner both look for an exact version, and a wide range hides breakage.
- **Consequences:** Building needs Java 25 and Gradle 9.9 or newer; the older targets still compile for Java 21 and 17. Two NeoForge set-ups at once can run out of memory, so builds use `--max-workers=2`. A change to a shared file that has an override must be made in both.

## ADR-025: One list of settings, and texts a server can replace

- **Status:** Accepted (1.6.0)
- **Context:** Server owners and modpack makers want to change behaviour and wording without code. Settings were read one by one in `ConfigLoader`, explained only in the README, and changed only by editing JSON. Texts were fixed inside the jar.
- **Decision:**
  - `Settings` lists every setting once: key, type, default, limits, explanation, and whether a command may change it. The loader, the default file, `SETTINGS.txt`, `/gatehouse config` and tab completion all read that list. `SettingsTest` fails when `ModConfig` or the README has a setting the list lacks, or the other way round.
  - A change by command parses the whole new file first and writes it only if it is valid, then reloads. Everything else in the file stays, including `${NAME}` placeholders and unknown keys.
  - Tokens are `SECRET`: commands say only whether one is set. `database.path` and `minecraft.configCommand` are `FILE`, because the first needs a restart and the second is the lock for the command itself.
  - `lang/<language>.json` holds only the texts a server changed. `lang/defaults/` is a copy for reading, rewritten at every start. A broken file or an unknown key is reported and the original text is used.
  - Changing settings from Discord or Telegram is refused, whatever the person may do there.
- **How others do it:** Carpet lists, sets and resets rules by command and can lock them; EssentialsX has a commented file and its own message file.
- **Rejected:** Moving to TOML, because every server would need a migration; copying all texts into an editable file, because an update could then no longer fix or add a text.
- **Consequences:** A new setting is one entry in `Settings` plus one field in `ModConfig`. Its default must keep what servers do today.

## ADR-026: Permission mods are asked only after the player has joined

- **Status:** Accepted (1.6.0)
- **Context:** Minecraft sends the first command list while the player is still joining. A permission mod may not know the player yet, and an exception at that point ends the login. No official LuckPerms file is known to fail because of Gatehouse: 1.5.0 works with LuckPerms 5.4.150 on NeoForge 1.21.1. This is a precaution.
- **Decision:** While the player list does not have the player, Forge and NeoForge use the operator levels. After the login event Gatehouse sends the command list again if the permission mod says something else. A respawn is not a join: the player list still has the player, so the permission mod is asked.
- **Rejected:** Catching the exception, because it hides real faults; checking whether the player is in the world, because that is also false during a respawn.
- **Consequences:** Checked with LuckPerms 5.4.102 on Forge 1.20.1, 5.4.150 on NeoForge 1.21.1, 5.5.85 on 26.1.2 and 5.5.87 on 26.3. LuckPerms 5.4.140 fails every join on NeoForge 21.1.201 even as the only mod.
