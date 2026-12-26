# Changelog

All notable changes to **GatehouseMC** will be documented in this file.

## 1.6.1: Telegram and Discord recover better

- The Telegram bot notices a connection that died without a word, as after a router restart. Before, it stayed deaf until the next restart of the server.
- When both chats are switched on (`routing.mode` set to `FANOUT`), a request that comes in while one chat is still connecting now reaches that chat too. Before, it was lost there.
- The Telegram bot is ready at once after a start or a reload, not after 20 seconds.
- When Telegram asks the bot to slow down, Gatehouse waits exactly as long as Telegram says.
- Servers on Fabric 1.14.4 to 1.19.4, 1.20.4, 1.20.6 or 1.21.4: get 1.0.3 for your version. The 1.0.2 files for Minecraft 1.20.4 and older did not start on Java 17, and switching Discord on turned the whole mod off.

### Downloads

- [Fabric 26.3](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-fabric-mc26.3-1.6.1.jar)
- [NeoForge 26.3](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-neoforge-mc26.3-1.6.1.jar)
- [Fabric 26.1.2](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-fabric-mc26.1.2-1.6.1.jar)
- [NeoForge 26.1.2](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-neoforge-mc26.1.2-1.6.1.jar)
- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-fabric-mc1.21.1-1.6.1.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-neoforge-mc1.21.1-1.6.1.jar)
- [Fabric 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-fabric-mc1.20.1-1.6.1.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/gatehousemc-forge-mc1.20.1-1.6.1.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.1/checksums.txt)

## 1.6.0: Make it your own

- Change every setting in the game, from the console or in a command block with `/gatehouse config`. It explains each setting, completes names with Tab, and saves to the file at once. Your changes are marked with `*`, and `reset` brings a default back. Bot tokens are never shown.
- Reword everything players and staff read, with colors: `/gatehouse config set text.reject.unknown &6Hello {0}!`. Or edit the files in `config/gatehousemc/lang`, or add a language of your own. Updates never touch your texts.
- Lay out the request message in Discord and Telegram yourself with the text `request.card`.
- New switches for requests: stop taking new ones (`requests.acceptNew`) and ignore server scanners by name (`requests.ignoredNames`, with `*`).
- New switches for staff: no reminder on join, how many requests a page shows, which buttons a request has, one press instead of two, and how long that second press can take.
- New for Discord: mention a role under each new request, show requests as colored cards, and skip the reply after a decision. New for Telegram: post into one topic of a group, and send without a sound.
- Also adjustable now: how long a setup code works, and how long sent messages and join attempts are kept.
- `config/gatehousemc/SETTINGS.txt` explains every setting. Modpacks can ship `config.json` and the `lang` folder.
- A wrong value in the config is now named, with what is allowed.
- Using LuckPerms on NeoForge 1.21.1? Take LuckPerms 5.4.150. The older 5.4.140 turns every player away by itself, with or without Gatehouse.
- Nothing changes for servers that update: every new setting starts with what Gatehouse did before.

### Downloads

- [Fabric 26.3](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-fabric-mc26.3-1.6.0.jar)
- [NeoForge 26.3](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-neoforge-mc26.3-1.6.0.jar)
- [Fabric 26.1.2](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-fabric-mc26.1.2-1.6.0.jar)
- [NeoForge 26.1.2](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-neoforge-mc26.1.2-1.6.0.jar)
- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-fabric-mc1.21.1-1.6.0.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-neoforge-mc1.21.1-1.6.0.jar)
- [Fabric 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-fabric-mc1.20.1-1.6.0.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/gatehousemc-forge-mc1.20.1-1.6.0.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.6.0/checksums.txt)

## 1.5.0: Minecraft 26.1.2 and 26.3

- Gatehouse now runs on Minecraft 26.1.2 and 26.3, on Fabric and on NeoForge, with everything the older versions have: approve in game, on Discord or on Telegram, and LuckPerms support. There is one file per Minecraft version, so pick the one that matches your server.
- Minecraft 26.1.2 and 26.3 need Java 25. Fabric needs Fabric API and Fabric Loader 0.18.4 or newer (26.1.2) or 0.19.3 or newer (26.3). NeoForge needs 26.1.2.71 or newer, or 26.3.0.76 or newer.
- On Fabric for these versions, Minecraft itself asks staff to confirm with "Run Command" after they click Approve, Deny or Block in chat. That screen is part of Minecraft and protects against bad links. Typing `/gatehouse approve <player>` skips it.
- These Minecraft versions pause a server that has been empty for a minute. Requests and approvals keep working while it is paused.
- Coming from an older Minecraft version? Keep `config/gatehousemc` when you update the server. Requests, blocks and settings stay.
- Nothing changes for servers on 1.20.1 and 1.21.1.

### Downloads

- [Fabric 26.3](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-fabric-mc26.3-1.5.0.jar)
- [NeoForge 26.3](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-neoforge-mc26.3-1.5.0.jar)
- [Fabric 26.1.2](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-fabric-mc26.1.2-1.5.0.jar)
- [NeoForge 26.1.2](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-neoforge-mc26.1.2-1.5.0.jar)
- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-fabric-mc1.21.1-1.5.0.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-neoforge-mc1.21.1-1.5.0.jar)
- [Fabric 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-fabric-mc1.20.1-1.5.0.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/gatehousemc-forge-mc1.20.1-1.5.0.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.5.0/checksums.txt)

## 1.4.0: Fabric 1.20.1

- Gatehouse now runs on Fabric for Minecraft 1.20.1, with everything the other versions have: approve in game, on Discord or on Telegram, and LuckPerms support. The last Fabric file for 1.20.1 was the much older 1.0.2, which did not start on Java 17, the version most 1.20.1 servers use.
- Needs Fabric Loader 0.14.21 or newer, Fabric API and Java 17. If you come from 1.0.2, replace the jar; your requests are kept.
- Fixed, Fabric only: updating from 1.2 or older to 1.3 started an empty request list, so blocks and open requests seemed gone. They are found again now. If you already updated to 1.3, Gatehouse keeps the newer list and the server log says where the older one is.
- Nothing else changes for Fabric 1.21.1, Forge 1.20.1 and NeoForge 1.21.1.

### Downloads

- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.4.0/gatehousemc-fabric-mc1.21.1-1.4.0.jar)
- [Fabric 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.4.0/gatehousemc-fabric-mc1.20.1-1.4.0.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.4.0/gatehousemc-forge-mc1.20.1-1.4.0.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.4.0/gatehousemc-neoforge-mc1.21.1-1.4.0.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.4.0/checksums.txt)

## 1.3.1: Buttons that always work

- A request in Discord or Telegram no longer gets stuck when nobody confirms within a minute, or when the server restarts in between. The original buttons come back.
- If one person pressed a button and walked away, anyone else who may decide can cancel it and choose again.
- Deleting a request message in Discord or Telegram, or moving to another channel, no longer marks the chat as broken.
- Someone with several Discord roles gets the rights of the strongest one.
- Names such as `_Steve_` show correctly in Discord.
- `/gatehouse admin add` and `remove` say what is wrong, and nobody can remove or demote the last manager from inside the chat.
- The server log records who gives, gets or loses access to a chat.

### Downloads

- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.1/gatehousemc-fabric-mc1.21.1-1.3.1.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.1/gatehousemc-forge-mc1.20.1-1.3.1.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.1/gatehousemc-neoforge-mc1.21.1-1.3.1.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.1/checksums.txt)

## 1.3.0: Works in any modpack, and setup takes a minute

**In game**

- Staff who are online see each new request with buttons to approve or deny. Staff who join later are told how many players are waiting. Turn it off with `minecraft.notifyStaff`.
- `/gatehouse status` now says in plain words what works and what does not.
- Commands complete player names, and the server console and RCON get the answer straight away.
- LuckPerms and other permission mods can grant `gatehousemc.view`, `gatehousemc.decide` and `gatehousemc.manage`.
- Player messages in German, Spanish, French, Brazilian Portuguese, Russian and Simplified Chinese.

**Discord and Telegram**

- New setup: add the bot token, run `/gatehouse setup discord` or `telegram`, and enter the code in the chat that should get the requests. No more looking up channel and user IDs.
- Discord reconnects by itself when it was unreachable at server start, and no longer stays "connecting" after a dropped connection.
- Undo and reopen buttons appear on Telegram after a decision.
- Error messages say what to fix, for example a refused token or a channel the bot cannot write in.

**Compatibility**

- Fixed crashes and conflicts with mods that ship their own SQLite, Kotlin, OkHttp, protobuf or Discord library, for example GriefLogger. Gatehouse keeps its libraries private, and loads the Discord ones only when Discord is on.
- Works with `online-mode=true`, proxies and Geyser/Floodgate. Gatehouse whitelists the UUID the server gave the player.
- Runs from Fabric Loader 0.15.11, Forge 47.1.3 and NeoForge 21.1.1 up.
- Tested on a dedicated server beside 192 other mods.

**Reliability**

- A mistake in the config no longer needs a restart: the normal whitelist keeps working, and `/gatehouse reload` picks up the fix.
- The config folder can be copied to another server; the database path no longer points at the old machine.
- Requests made while no chat was connected are sent once one is.
- Old finished messages and attempt logs are cleaned up, so the database stays small.

Updating from 1.2: replace the jar. Requests, decisions and settings are kept. The separate GriefLogger build is no longer needed.

### Downloads

- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.0/gatehousemc-fabric-mc1.21.1-1.3.0.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.0/gatehousemc-forge-mc1.20.1-1.3.0.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.0/gatehousemc-neoforge-mc1.21.1-1.3.0.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.3.0/checksums.txt)

## 1.2.2: Live request visibility and uniform command output

- Fixed `/gatehouse requests` on Forge and NeoForge collapsing the list to a
  count-only message ("(N results)") instead of showing request rows; all
  loaders now delegate to one canonical `AdminResultRenderer` in the shared
  core, so list, show, and action output is identical on Fabric, Forge,
  NeoForge, Discord, and Telegram.
- Fixed Discord and Telegram operator commands replying with only the result
  headline and silently dropping the request rows attached to list results.
- Fixed request intake staying degraded after a transient persistence failure:
  the admission worker now keeps a bounded probe alive (one attempt per probe
  interval) and a successful write clears the degraded latch, so new whitelist
  requests are recorded again without a reload or restart.
- Fixed outbox events stuck in `PROCESSING` being reclaimed only on restart:
  a claim older than the five-minute processing timeout is re-queued by the
  next drain pass, and failed completion/retry/defer writes now surface as
  storage errors instead of leaving a stuck event.
- Added explicit localized empty-list feedback
  (`command.no_entries` in English and Romanian).
- Added regression coverage for live list contents after admission, rendered
  row formatting with usable request IDs, cross-surface renderer parity,
  degraded-intake recovery, and outbox claim reclaim.

### Downloads

- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.2/gatehousemc-fabric-mc1.21.1-1.2.2.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.2/gatehousemc-forge-mc1.20.1-1.2.2.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.2/gatehousemc-neoforge-mc1.21.1-1.2.2.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.2/checksums.txt)

## 1.2.1: Graceful provider shutdown and server-stop reliability

- Fixed Discord shutdown to request a graceful JDA stop, wait within a bounded
  timeout, and use forced shutdown only when graceful termination does not
  complete.
- Fixed Telegram shutdown to cancel in-flight Bot API requests and await the
  long-polling worker instead of leaving an HTTP request alive after the
  Minecraft server stops.
- Prevented late Discord and Telegram callbacks from changing a stopped
  provider back to `DEGRADED` or `HEALTHY`.
- Added regression coverage for graceful/forced JDA shutdown, Telegram
  long-poll cancellation, and cancellation of raw `HttpClient.sendAsync`
  requests.

### Downloads

- [Fabric 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.1/gatehousemc-fabric-mc1.21.1-1.2.1.jar)
- [Forge 1.20.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.1/gatehousemc-forge-mc1.20.1-1.2.1.jar)
- [NeoForge 1.21.1](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.1/gatehousemc-neoforge-mc1.21.1-1.2.1.jar)
- [SHA-256 checksums](https://github.com/DurdeuVlad/GatehouseMC/releases/download/v1.2.1/checksums.txt)

## 1.2.0: Canonical administration, setup durability, and abuse resistance

- Standardized Minecraft, Discord, and Telegram administration on the canonical
  `/gatehouse` command model; legacy textual aliases are no longer registered.
- Added shared request resolution, authorization capabilities, provider status,
  setup-session handling, principal management, and provider test boundaries.
- Added bounded admission coalescing/rate limiting, durable setup-session
  migration, opaque confirmation tokens, and state-aware provider actions.
- Added atomic non-secret configuration writes that preserve `${ENV_VAR}` token
  placeholders.
- Passed the required isolated Fabric, Forge, and NeoForge dedicated-server
  matrix: 29 checks per loader, including restart recovery and provider-outbox
  retention under disabled providers.
- Publication still requires maintainer authorization and storefront credentials.

## 1.1.0: Native NeoForge and Forge support, multi-loader foundation, and cross-platform hardening

- Added native NeoForge (1.21.1) and Forge (1.20.1) support without requiring Sinytra Connector.
- Added a loader-neutral runtime core shared across Fabric, NeoForge, and Forge.
- Ported the online-mode join crash fix (`GameProfileIdentity.toDomain()` non-validating factory and user profile caching) to NeoForge and Forge.
- Integrated hardened Discord outbox delivery diagnostics and retry log noise reduction across all loaders.
- Added source-build and clean-server proof targets for Fabric 1.21.1, Forge 1.20.1, and NeoForge 1.21.1.
- Older Fabric downloads remain historical 1.0.1 artifacts until their per-version source builds and live-server gates are restored.

## 1.0.3: Discord outbox diagnostics, retry log noise reduction, and online-mode join fix

### Fixed
- Hardened Discord channel resolution in `JdaDiscordTransport` with REST fallback (`Route.Channels.GET_CHANNEL`) when local JDA cache misses.
- Supported both standard text channels (`TextChannel`) and announcement channels (`NewsChannel`) via `StandardGuildMessageChannel`.
- Replaced bare `IllegalStateException("Discord channel is unavailable")` with distinct, actionable diagnostic errors distinguishing: bot not in guild, channel not found in guild, unsupported channel type, and missing bot permissions (`VIEW_CHANNEL` / `SEND_MESSAGES`).
- Added proactive startup reachability and permissions validation on JDA `ReadyEvent` in `DiscordApprovalInterface` to alert operators at boot time.
- Reduced outbox worker log noise on repeated retry failures: logged full `WARN` with failure details on the first attempt (and on cause change or 10-attempt threshold), and downgraded intermediate retries with identical cause to `DEBUG`.
- Verified outbox events never mark complete on failure and recover cleanly when destination is restored.
- Fixed unhandled `IllegalArgumentException` in `GameProfileIdentity.toDomain()` on servers with `online-mode=true`, where the connecting player's real Mojang UUID doesn't match the offline-derived UUID that `PlayerIdentity`'s strict factory required (#57). Whitelist denials now always create a pending request instead of crashing the join path.
- `FabricVanillaWhitelistAdapter` now also resolves the server's cached authentic Mojang profile (`UserCache`) when checking/removing whitelist entries on an online-mode server, and `GatehouseMod` registers the connecting profile with that cache on denial, so an approved player's real online-mode UUID is recognized correctly on reconnect, not just the offline-derived one.

## 1.0.2: Discord and release-gate fixes

### Fixed
- Nested the complete pinned JDA runtime dependency set in the distributable jar; a clean dedicated server no longer fails during Discord startup with missing OkHttp classes.
- Kept Discord `STARTING` until JDA emits `ReadyEvent`, so the persistent outbox does not publish during gateway startup and trigger avoidable backoff.
- Reused the persisted Discord publication destination when editing a resolved request.
- Declared the E2E harness's pinned `rcon-client` dependency.
- Hardened CI to boot a clean Minecraft 1.21.1 Fabric server before running the offline rejection smoke test and to archive its log.

### Scope and verification
- This release targets Minecraft 1.21.1, Fabric, and Java 21. Other Minecraft version branches are separate artifacts and are not covered by this jar.
- The live test uses a private test guild containing only the test user and Gatehouse MC Test. Discord direct-message delivery remains subject to Discord's mutual-guild/privacy policy and is not used as the release-gate transport.

## 1.0.1: Compatibility and release integrity

- Fixed legacy Fabric startup by bundling the SLF4J API required by older
  servers and aligned all artifact metadata with the actual Java bytecode.
- Verified clean standalone Fabric server boot for every supported target from
  Minecraft 1.14.4 through 1.21.4.
- Release publishing now uses target-specific tags and validates the internal
  `fabric.mod.json` Minecraft and Java metadata before uploading.

## 1.0.0: Initial Release

### GatehouseMC Brand & Identity
- Rebranded official mod name to **GatehouseMC** (mod ID `gatehousemc`).
- Introduced custom pixel art brand identity: gatehouse tower banner and iron door approval logo.
- Bundled 256×256 mod icon inside the distribution jar (`assets/gatehousemc/icon.png`).
- Added automatic configuration migration: existing servers running `config/whitelistrequest/` automatically migrate files to `config/gatehousemc/` on first startup.

### Core Workflow
- Durable SQLite-backed whitelist request workflow with automatic request creation on vanilla whitelist rejection.
- One deduplicated pending request per normalized username; repeat attempts increment attempt counters and refresh last-attempt timestamps.
- Case-variant usernames share a normalized workflow key without replacing the original exact profile.
- Blocked identities create no new requests; denial cooldown is durable.
- Lifecycle states: `PENDING`, `RESOLVING`, `APPROVED`, `DENIED`, `BLOCKED` with enforced legal transitions and timestamp ordering.
- Crash-aware approval: `PENDING` -> `RESOLVING` -> vanilla whitelist mutation -> `APPROVED`, with automatic startup recovery for interrupted approvals.
- Compare-and-set decision semantics ensure exactly one winner for concurrent approve/deny/block decisions across interfaces.

### Fabric Integration
- Exact Mixin hook on `PlayerManager#checkCanJoin` return value, verified against Minecraft 1.21.1 mappings.
- Exact denial matching: only `multiplayer.disconnect.not_whitelisted` rejections create requests; bans, IP bans, full server, and other rejections pass through untouched.
- Vanilla `Whitelist.add(new WhitelistEntry(profile))` remains the authoritative mutation path.
- Non-blocking architecture: all SQLite and bot operations run off the Minecraft server thread; only whitelist mutations run on the server thread.
- Player-facing rejection messages clearly distinguish first request, pending, denied, blocked, and degraded states.
- Internationalization (i18n): full localization support with English (`en_us`) and Romanian (`ro_ro`) language bundles.

### In-Game Commands
- Primary command tree: `/gatehouse` with backward-compatible aliases `/gh` and `/wlreq`.
- Actions supported: `list`, `show`, `approve`, `deny`, `block`, `unblock`, `undo`, `status`, `reload`.
- `/gatehouse undo <player>` allows admins to instantly reopen requests and revert approvals (removing from whitelist) or denys/blocks.
- All database queries dispatched asynchronously off the server thread; feedback rendered safely on the server thread.
- Permission-gated (default permission level 3); degraded-mode safety checks prevent NPEs.

### Provider Integrations
- **Discord**: Discord bot integration via JDA with interactive Approve, Deny, and Block button components.
- **Telegram**: Telegram bot integration via standard Java 21 `HttpClient` with inline keyboard callbacks.
- Access control based on verified administrator user/role IDs (Discord) and user/chat IDs (Telegram).
- Routing modes: `PRIMARY_FALLBACK` (default), `FANOUT`, and `FIRST_SUCCESS`.
- `STARTING` providers skipped until healthy; provider failure never corrupts request business state.
- Fake transport test suites for both providers allowing full CI test coverage without live tokens.

### Reliability & Outbox
- Persistent transactional outbox with exclusive claim semantics, exponential retry, and uncommitted processing recovery on restart.
- Request creation and outbox event insertion are atomic in SQLite.
- External bot outages never drop or lose player whitelist requests.
- Live `/gatehouse reload` supports updating bot credentials and settings without server restarts.

### Build & Packaging
- Fabric Loader 0.19.5, Fabric API 0.116.17+1.21.1, Loom 1.17.20, Java 21 target.
- Production jar (`gatehousemc-1.0.0.jar`) nests SQLite JDBC and JDA dependencies for plug-and-play server installation.
- Automated CI and release pipeline supporting GitHub Releases, Modrinth, and CurseForge publishing.
