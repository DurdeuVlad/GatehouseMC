# Testing & Empirical Verification Strategy

This project uses the HeapHammer-style rule:

> **Nothing works until it has been proven in a real environment.**

Unit tests are necessary but cannot prove Fabric loader behavior, Mixins, offline-mode protocol login, packaged dependencies, or vanilla whitelist persistence.

The machine-validated release manifest is [`.github/support-matrix.json`](../.github/support-matrix.json); the YAML file is its human-readable target summary. For 1.5.0 the source-build targets are Fabric and NeoForge on 26.3, 26.1.2 and 1.21.1, and Fabric and Forge on 1.20.1. A historical 1.0.1 download is compatibility evidence, not 1.5.0 release proof.

## 0. Loader build and artifact gates

Run the modern lanes with Java 25 and the repository wrapper. Two NeoForge set-ups at once can run out of memory, hence the worker limit:

```bash
./gradlew clean build --max-workers=2
python tools/release/validate_artifact.py \
  --artifact build/libs/gatehousemc-1.6.1.jar \
  --loader fabric --minecraft 1.21.1 --version 1.6.1
python tools/release/validate_artifact.py \
  --artifact platform-fabric-1201/build/libs/gatehousemc-fabric-mc1.20.1-1.6.1.jar \
  --loader fabric --minecraft 1.20.1 --version 1.6.1
python tools/release/validate_artifact.py \
  --artifact platform-neoforge/build/libs/gatehousemc-neoforge-mc1.21.1-1.6.1.jar \
  --loader neoforge --minecraft 1.21.1 --version 1.6.1
```

Validate `platform-fabric-2612`, `platform-fabric-263`, `platform-neoforge-2612` and `platform-neoforge-263` the same way.

Run the Forge lane with Java 17 and Gradle 8.8:

```bash
gradle -PenableForge :platform-forge:build
python tools/release/validate_artifact.py \
  --artifact platform-forge/build/libs/gatehousemc-forge-mc1.20.1-1.6.1-all.jar \
  --loader forge --minecraft 1.20.1 --version 1.6.1
```

The validator checks the exact loader metadata, Minecraft dependency, entrypoint, icon, core classes, and nested SQLite runtime. It is intentionally fail-closed: no loader/version pair is publishable until its build, artifact validation, and clean dedicated-server E2E columns are all green.

---

## 1. Verification tiers

### Tier 1 — Pure unit/domain tests

Fast tests that do not boot Minecraft.

Command:

```bash
./gradlew test
```

Required surfaces:

- username normalization;
- request state model;
- denial cooldown;
- pending dedupe;
- case-variant behavior;
- block/unblock semantics;
- decision CAS outcomes;
- concurrent approve/deny/block races;
- approval `RESOLVING` transitions;
- startup recovery decision logic with fake whitelist port;
- routing modes;
- fallback on provider error;
- outbox retry/backoff;
- config parsing/validation/env expansion/redaction;
- authorization policy value logic;
- architecture import rules if implemented.

### Tier 2 — Component/integration tests without Minecraft process

Use controlled adapters:

- temporary SQLite database;
- real migrations/repositories;
- fake `VanillaWhitelistPort`;
- fake `ServerSchedulerPort`;
- fake Discord transport or JDA-facing boundary;
- local fake Telegram HTTP server;
- fake clock.

Required tests:

- request creation transaction creates request + outbox atomically;
- duplicate attempts update one request;
- adversarial unique reconnects cannot grow the admission cache or coalescing
  index beyond their explicit bounds;
- unbounded external actor IDs cannot grow rate-limit buckets or pending
  confirmation state beyond their explicit bounds;
- oversized provider command input is rejected before tokenization or business
  execution;
- partial unique index prevents active duplicates under concurrency;
- deny transaction is atomic;
- block transaction creates `identity_blocks` atomically;
- approve claim prevents concurrent deny;
- approval side-effect failure returns request to pending;
- simulated crash after fake whitelist success recovers approved;
- outbox restart resumes retry;
- provider publication uniqueness prevents duplicate logical publication;
- resolved event updates all known publications in `FANOUT` mode;
- `PRIMARY_FALLBACK` tries Telegram when Discord send fails;
- unauthorized Discord/Telegram principals never reach successful decision.

### Tier 3 — Fabric/Minecraft integration tests

Use Fabric's test support/GameTest where useful for:

- mod initialization;
- config loading;
- command registration;
- server lifecycle;
- `FabricVanillaWhitelistAdapter` operations;
- server-thread scheduling;
- database startup/shutdown.

GameTest is **not sufficient** for the pre-join whitelist admission acceptance test.

### Tier 4 — Real dedicated-server E2E

This is the release gate for login/whitelist behavior.

Boot an actual clean dedicated server using the final built mod artifact. The
1.5.0 proof targets are the eight jars listed above; the
same rejection assertion is run against each loader with its required Java
runtime.

Required server properties:

```properties
online-mode=false
white-list=true
server-port=<isolated test port>
```

The test harness must use a headless offline Minecraft protocol client.

Selected reference implementation:

https://github.com/PrismarineJS/node-minecraft-protocol

It supports Minecraft 1.20.1, 1.21.1 and 26.1 with offline client auth. It does not know
26.1.2 and 26.3 yet, so `tools/e2e/src/smoke.mjs` maps them onto 26.1. Real clients of both
versions were checked by hand for 1.5.0.

The repeatable smoke wrapper provisions the loader, starts the server, waits
for `Done (...)!`, runs the strict offline-client assertion, and cleans up the
server process:

```bash
npm --prefix tools/e2e ci
bash tools/e2e/run-clean-server-smoke.sh fabric .e2e-fabric 25565 \
  build/libs/gatehousemc-1.6.1.jar 1.21.1
bash tools/e2e/run-clean-server-smoke.sh fabric .e2e-fabric-1201 25568 \
  platform-fabric-1201/build/libs/gatehousemc-fabric-mc1.20.1-1.6.1.jar 1.20.1
bash tools/e2e/run-clean-server-smoke.sh forge .e2e-forge 25566 \
  platform-forge/build/libs/gatehousemc-forge-mc1.20.1-1.6.1-all.jar 1.20.1
bash tools/e2e/run-clean-server-smoke.sh neoforge .e2e-neoforge 25567 \
  platform-neoforge/build/libs/gatehousemc-neoforge-mc1.21.1-1.6.1.jar 1.21.1
# Java 25
bash tools/e2e/run-clean-server-smoke.sh fabric .e2e-fabric-263 25569 \
  platform-fabric-263/build/libs/gatehousemc-fabric-mc26.3-1.6.1.jar 26.3
```

---

## 2. Suggested repository test structure

```text
src/test/java/...                  # Tier 1/2
src/gametest/java/...              # optional Tier 3

tools/e2e/
├── package.json
├── package-lock.json
├── src/
│   ├── server-process.js
│   ├── mc-client.js
│   ├── db-inspect.js
│   ├── scenarios.js
│   └── assertions.js
├── fixtures/
│   ├── base-server.properties
│   └── config.test.json
└── README.md
```

The E2E harness may be Node because it is test-only; production remains Java.

---

## 3. Dedicated server provisioning

The E2E harness should create a disposable directory such as:

```text
build/e2e/server-<run-id>/
```

Provision:

1. pinned Minecraft 1.21.1 Fabric server launcher/loader;
2. compatible Fabric API jar;
3. the **built production mod jar** from `build/libs`;
4. `eula=true` (test harness must document that enabling it accepts Mojang's EULA for the test environment);
5. generated `server.properties`;
6. test `config/gatehousemc/config.json`;
7. empty whitelist/database unless scenario requires fixture state.

Do not run the E2E against the developer's personal Minecraft server directory.

### Clean artifact proof

The test server must not have the IDE/Gradle runtime classpath. It must prove that the distributed mod jar has all required runtime dependencies packaged/nested correctly.

---

## 4. Server process control

The harness launches Java as a child process, captures stdout/stderr, and waits for the normal server-ready marker (`Done (...)!` or a robust equivalent).

It must:

- enforce startup timeout;
- fail on early process exit;
- retain logs on failure;
- write admin commands through server stdin where practical;
- send `stop` and wait for graceful exit;
- force-kill only after a bounded shutdown timeout.

Store logs under:

```text
build/e2e/artifacts/<scenario>/server.log
```

---

## 5. Headless client behavior

Pinned `minecraft-protocol` client example:

```js
const mc = require('minecraft-protocol')

const client = mc.createClient({
  host: '127.0.0.1',
  port,
  username: 'E2E_Alice',
  version: '1.21.1',
  auth: 'offline'
})
```

The harness should distinguish:

- rejection/kick before successful join;
- successful login/play state;
- timeout/protocol error.

Do not treat any disconnect as “expected whitelist rejection.” Assert the kick reason contains the mod's expected whitelist-request UX or the vanilla whitelist key/meaning.

---

## 6. Core E2E scenario matrix

### E2E-01 — Unknown player creates request

Setup:

- clean DB;
- empty whitelist;
- providers disabled or fake.

Action:

- connect as `E2E_Alice`.

Assert:

- rejected;
- server stays healthy;
- DB contains exactly one `PENDING` request;
- requested name is `E2E_Alice`;
- UUID is populated;
- attempt count = 1;
- no IP field exists.

### E2E-02 — Repeat attempts dedupe

Connect the same profile 3 additional times.

Assert:

- one active request;
- attempt count = 4;
- last-attempt timestamp advances.

### E2E-03 — Case variant does not create second active request

While `E2E_Alice` is pending, connect `e2e_alice` if accepted by the protocol/name rules.

Assert:

- no second active request for normalized identity;
- original requested exact name/UUID remain approval target;
- audit may record variant.

If Minecraft itself rejects that case variant before whitelist evaluation due naming rules, document the actual observed behavior and adapt this test to a valid casing variation.

### E2E-04 — Approve via console command

Write:

```text
/gatehouse approve <request-id> [reason...]
```

to server stdin.

Assert:

- DB reaches `APPROVED`;
- vanilla whitelist contains exact requested profile;
- reconnect `E2E_Alice` succeeds.

This is the critical end-to-end proof.

### E2E-05 — Deny

New player `E2E_Bob` → request → deny.

Assert:

- status `DENIED`;
- reconnect remains rejected;
- no new pending request before cooldown.

### E2E-06 — Block/unblock

Player `E2E_Charlie` → request → block.

Assert:

- identity block exists;
- repeat attempts create no new request.

Then:

```text
/gatehouse unblock E2E_Charlie [reason...]
```

and attempt again.

Assert a new pending request can be created.

### E2E-07 — Restart pending persistence

Create pending request, stop server cleanly, restart same E2E directory.

Assert:

- pending request remains;
- repeat join updates same request.

### E2E-08 — Restart approved vanilla behavior

Approve player, restart server, reconnect.

Assert vanilla whitelist still allows join.

### E2E-09 — Unrelated rejection does not create request

Create a ban or another deterministic non-whitelist denial for a profile already outside whitelist as appropriate.

Assert no whitelist request is created because of the non-whitelist rejection path.

The exact setup should be chosen after inspecting vanilla `checkCanJoin` ordering in 1.21.1.

### E2E-10 — Interrupted approval recovery

Provide a deterministic test hook/fixture available only in test builds or component layer to simulate crash boundaries:

Case A:

- DB has `RESOLVING APPROVE`;
- profile is already in vanilla whitelist;
- restart;
- assert `APPROVED`.

Case B:

- DB has `RESOLVING APPROVE`;
- profile not whitelisted;
- restart;
- assert `PENDING`.

Do not add a dangerous production command solely for this test.

### E2E-11 — Discord-armed shutdown gate

Real dedicated-server release gate. It exists because a production incident
showed `stop`/restart hanging with the Discord provider armed, and E2E-01
through E2E-10 all run with providers disabled or fake, so none of them ever
start the Discord provider at all.

**Known scope limit, confirmed by decompiling the bundled `JDA-6.5.0.jar`:**
`JDAImpl.verifyToken()` makes a synchronous REST call to Discord
(`GET /users/@me`) inside `JDABuilder.build()` and calls `shutdownNow()` on
itself immediately if that call fails, before `build()` even returns. This
means an invalid/fake token — the only kind usable in CI without a live
Discord bot credential — never reaches the "connected, gateway threads
running" state the production incident actually involved; JDA tears itself
down synchronously on its own before there is anything left that could hang.
This gate therefore proves a real but narrower thing: booting with the
provider armed and failing to authenticate does not hang server shutdown. It
does **not** reproduce, and cannot currently reproduce without a disposable
real bot token, a shutdown hang in a successfully-connected JDA instance.
That harder case is covered instead by a fast, deterministic Tier 1 test —
`GatehouseRuntimeShutdownBoundTest` (`src/test/java/com/gatehousemc/runtime/`)
— which drives `GatehouseRuntime.runBounded(...)` (the exact mechanism
`close()` uses) with a task that deliberately never finishes, and asserts it
is abandoned within the timeout rather than blocking the caller. That test
needs no network and no Minecraft server, and is the real regression guard
for the `close()` timeout fix; this E2E gate is a complementary, narrower
check run against a real dedicated server.

Setup:

- clean server directory;
- `config/gatehousemc/config.json` seeded from
  `tools/e2e/fixtures/discord-armed-config.json` **before first boot**, which
  enables the Discord provider with a placeholder token
  (`__E2E_FAKE_DISCORD_TOKEN__`) that the harness replaces at runtime with a
  freshly random, disposable value — never a fixed committed string, both
  because it must be unique to avoid coincidentally matching a real
  credential and because GitHub push protection correctly rejects a
  plausible-looking fixed token even when it is fake.

Action:

- boot the server and wait for `Done (...)!`;
- send `stop` over RCON;
- watch the **actual OS process** this script launched (not just RCON
  reachability — a hung non-daemon thread can keep the JVM alive well after
  RCON's own socket has closed) until it exits, bounded by
  `E2E_SHUTDOWN_TIMEOUT_SECONDS` (default 30s).

Assert:

- the process exits within the bound;
- fail with the elapsed time and pid if it does not.

Driver: `E2E_DRIVER=shutdown-gate` in
[`tools/e2e/run-clean-server-smoke.sh`](../tools/e2e/run-clean-server-smoke.sh).
Evidence is written to `build/e2e/artifacts/<loader>/shutdown-gate.json`
(`elapsedSeconds`, `timeoutSeconds`, `passed`).

Currently scoped to NeoForge (1.21.1, 26.1.2 and 26.3): it is the loader named in the
production incident this gate was added for
(`gatehousemc-neoforge-mc1.21.1-*.jar` bundles JDA and is the artifact
armed with a real key in that report). Extend to Fabric/Forge if either
loader's own shutdown-hook wiring is ever suspected.

### E2E-12: Update from an older release

`tools/e2e/run-upgrade-check.sh` files a request with an older jar, swaps in
the new one, joins again, and checks that `requests.sqlite` holds that one
request with two attempts. CI runs it for Fabric 1.20.1 from 1.0.2.

### E2E-13: The whole flow in both chats, against stand-ins

`tools/e2e/src/chat-gate.mjs` plays a real server with the real jar, and two
stand-ins on this machine take the place of discord.com and api.telegram.org.
Nothing in the jar is replaced: the server gets its own hosts file and trust
store, so JDA and the Telegram client connect as always.

The stand-ins (`tools/e2e/src/chat-standin.mjs`) follow the official sources:
Discord's published API specification checks every request, its documentation
gives the gateway, the limits and the three seconds for an answer; for Telegram
the Bot API documentation and the source of its official server give the
answers, sizes and waiting times. They refuse what the real services refuse,
and report every broken rule at the end.

| Scenario | What it proves |
| --- | --- |
| pairing | setup with a code in both chats, wrong and used codes, commands registered |
| approve, refuse | buttons, second press, strangers, three fast presses, opposite decisions in two chats, old and strange buttons |
| commands | `/gatehouse` in both chats, no answer for strangers |
| restart | buttons from before a restart |
| outage | reconnect, resume and new session on Discord, both services down, server errors |
| silence | a connection that dies without a word, a request that is never answered, slow answers |
| limits | a crowd of players against the rate limits of both services, eight fast presses |
| long | full request pages, long reasons, names with underscores |
| trouble | deleted messages, missing rights, a blocked bot, colored cards |
| token | refused tokens |

`CHAT_ONLY=outage,limits` plays single scenarios. CI plays all of them on all
eight builds. **This does not replace a test with the real services, which has
not been done.** Whatever the documentation does not say, or says wrongly, stays
unknown.

---

## 7. Provider/router component scenarios

Real Discord/Telegram internet access is not required for every CI run. External services are inherently flaky and require secrets. Provider logic must be testable behind boundaries.

### P-01 — Discord success

Fake Discord transport returns a message reference.

Assert:

- publication saved;
- outbox completed.

### P-02 — Discord failure → Telegram fallback

Routing `PRIMARY_FALLBACK`.

- Discord fake throws/reports send failure.
- Telegram fake succeeds.

Assert Telegram publication and fallback audit.

### P-03 — Both fail

Assert request remains durable and outbox retries.

### P-04 — FANOUT

Both succeed; request has two publication records.

Resolve from Discord and assert both publications receive update calls.

### P-05 — Unauthorized Discord actor

Adapter rejects before core decision succeeds.

### P-06 — Unauthorized Telegram actor/chat

Adapter rejects and answers callback safely.

### P-07 — Stale button

Request already resolved; button action returns already resolved and does not mutate state.

---

## 8. Optional live provider smoke tests

These are recommended before a public release but should be opt-in because they require secrets.

Example environment variables:

```text
WLREQ_TEST_DISCORD_TOKEN
WLREQ_TEST_DISCORD_GUILD_ID
WLREQ_TEST_DISCORD_CHANNEL_ID
WLREQ_TEST_DISCORD_DM_USER_ID
WLREQ_TEST_TELEGRAM_TOKEN
WLREQ_TEST_TELEGRAM_CHAT_ID
```

Live smoke tests must:

- send a request message;
- verify message ID returned;
- update/resolve message;
- never print token values;
- clean up test messages when practical.

DM-mode smoke is optional because Discord recipient privacy and mutual-guild
rules can reject a bot DM even when the configured user and bot are members of
the same test guild. The release gate uses a private test guild channel and
must not claim DM delivery based on a channel-mode result.

Do not make PR CI fail because a third-party service has a transient outage unless the repository explicitly decides to maintain dedicated integration infrastructure.

---

## 9. Performance / thread-safety tests

### Login enqueue test

Benchmark/inspect the admission hook path to prove it does not call JDBC/HTTP/JDA.

### Queue saturation

Configure tiny queue in a component test, saturate it, and assert:

- producer returns immediately/bounded;
- degraded state/message is emitted;
- server thread would not block.

### Concurrent decision stress

Run many threads attempting random terminal actions on one request against temporary SQLite.

Assert one terminal winner.

---

## 10. Migration tests

Every schema change must test:

- fresh DB → latest schema;
- previous schema fixture → migration → latest;
- preserved request/history data;
- migration is not silently destructive.

Keep migration SQL/version files immutable after release.

---

## 11. CI/release gate

A high-confidence pipeline should run:

```text
1. compile/static checks
2. unit tests
3. component/SQLite tests
4. build production jar
5. optional Fabric GameTests
6. provision clean dedicated servers for each source-build loader target
7. run the core E2E scenario matrix on every released target
8. archive server logs + E2E report
9. verify no unexpected ERROR/FATAL patterns
10. publish checksum/artifact for release staging
```

Exact Gradle/task names may differ after implementation, but the proof surfaces may not be silently removed.

The main CI workflow also runs a compatibility build/test matrix against the
maintained version branches (`1.14.4` through `1.21.4`). It uses a Java 21
Gradle runtime because the pinned Loom plugin requires it, while each branch's
compiler still enforces its documented Java 17 or Java 21 `--release` target.
Native Java 17 runtime execution remains a separate verification task. The
dedicated-server E2E job is scoped to the 1.21.1 `main` line; it runs the
credential-free core gate for rejection, repeat-attempt deduplication,
concurrent approval handling, console approval, vanilla whitelist mutation,
reconnect, restart reconnect, and durable outbox retention while providers are
unavailable. It
must not be presented as proof for the separate binary branches. Provider
credentials are intentionally not stored in CI, so the real Discord approval
phase remains an opt-in release-candidate check with a disposable private test
guild.

---

## 12. Test evidence

Each E2E run should write a machine-readable summary, e.g.:

```json
{
  "minecraft": "1.21.1",
  "java": "21",
  "fabricLoader": "...",
  "fabricApi": "...",
  "modJarSha256": "...",
  "scenarios": [
    {"id": "E2E-01", "status": "PASS", "durationMs": 1234}
  ]
}
```

Archive:

```text
build/e2e/artifacts/
├── summary.json
├── mod.sha256
├── E2E-01/server.log
├── E2E-04/server.log
└── ...
```

Never claim release readiness if a required scenario was skipped without explicit maintainer acceptance.
