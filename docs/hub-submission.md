# Plugin Hub submission guide: Discord Runner

Prep document for submitting **Discord Runner** to `runelite/plugin-hub`. Do **not** submit until the blocking items in the audit below are resolved, in-game testing passes, fresh screenshots are committed, and the final commit is merged to `origin/main`.

---

## 1. Plugin Hub manifest

File path in your `runelite/plugin-hub` fork: `plugins/discord-runner` (no file extension).

```properties
repository=https://github.com/VinnyVanGogh/discord-runner-plugin.git
commit=
warning=This plugin posts events from your plugins to Discord webhooks you enter. This is optional, off by default, and sends your IP address to Discord, a 3rd-party server not controlled or verified by RuneLite developers.
```

> **Before filling `commit=`:**
> 1. Confirm the GitHub repository URL matches `repository=` above and is **public** (note: the local repo directory is currently `discord-relay-plugin`; verify the remote GitHub repo name matches `discord-runner-plugin` or update `repository=` accordingly).
> 2. Confirm the slug `discord-runner` is unused in the live Plugin Hub index:
>    ```sh
>    VERSION=$(curl -s https://raw.githubusercontent.com/runelite/plugin-hub/master/runelite.version)
>    curl -s "https://api.runelite.net/runelite-$VERSION/pluginhub" \
>      | python3 -c "import json,sys; d=json.load(sys.stdin); print(len(d), 'plugins'); print('discord-runner' in d)"
>    ```
> 3. Run `scripts/preflight.sh --build` locally and confirm 0 failures.
> 4. After merging all code fixes and fresh screenshots to `origin/main`, set `commit=` to the full 40-character hash from `git rev-parse origin/main`.

---

## 2. Plugin Hub rules audit (checked against `9bc510c`)

### Blocking failures and pre-submission gates

| # | Severity | Location | Finding & required action |
| --- | --- | --- | --- |
| 1 | **Code fix required (R02 — Filepath API)** | `src/main/java/com/vinnyvangogh/discordrunner/RelayEngine.java:705-706` | `pluginDirectory.call().getParent().joinSegment(LegacyGroupCopy.OLD_DIR).joinSegment(file)` traverses up out of `getPluginDirectory()` via `getParent()` to read from sibling directory `discord-relay`. RuneLite's Filepath API expects plugins to stay within `getPluginDirectory()` (using `@PluginDescriptor(legacyDataDirectory = ...)` only for previously published Hub plugins). Because `discord-relay` was never published to the Hub, remove this `getParent()` fallback before submitting. |
| 2 | **Pre-submission gate (screenshots)** | `docs/images/` | No README/UI screenshots exist for the current version (only `icon-source.png` and `.gitkeep`). Capture the shots in [docs/screenshots-todo.md](screenshots-todo.md) with placeholder names `GIM1`/`GIM2` only and no webhook URLs. |
| 3 | **Pre-submission gate (manifest `warning=`)** | `plugins/discord-runner` (in `runelite/plugin-hub`) | Outbound HTTP calls to Discord webhooks require a `warning=` line in the Hub manifest (drafted in Section 1 above), in addition to the opt-in `@ConfigItem(warning = ...)` already in `DiscordRunnerConfig.java:49-55, 61-63` and confirmation dialog in `ConnectionsPanel.java:198-206`. |
| 4 | **Pre-submission gate (repo & slug)** | `runelite-plugin.properties:1-7`, `settings.gradle:1` | Confirm the GitHub repo is **public**, its URL matches `repository=`, and slug `discord-runner` is free on the live Hub index. |
| 5 | **Reviewer context (companion plugin)** | `src/main/java/com/vinnyvangogh/discordrunner/DiscordRunnerPlugin.java:16-19`, `RelayEngine.java:207-268` | Discord Runner emits no events on its own — it receives events from other plugins over RuneLite's `PluginMessage` bus (`discord-runner` namespace). Keep the open-contract explanation and companion-plugin context clear in the Hub PR body (Section 3 below), and coordinate submission order with any companion sender plugin. |

### Non-blocking code & repo hygiene findings (reported for cleanup)

| # | Location | Note |
| --- | --- | --- |
| 1 | `src/main/java/com/vinnyvangogh/discordrunner/DiscordRunnerConfig.java:297, 305` | `discordRepostBoard` ("Repost board daily") and `discordDigestHideRoundTrips` ("Hide storage round trips") both declare `position = 9` in `discordHowSection` (and `position = 2` is unused). Give `discordDigestHideRoundTrips` `position = 10` for deterministic ordering. |
| 2 | `src/main/java/com/vinnyvangogh/discordrunner/ConnectionsPanel.java:308` vs `Connections.java:40, 375-380` | The Webhook URL tooltip says *"Empty uses the Town Crier connection's, if you have one"*, while `Connections.mainUrl()` looks up `id == "main"` (only present for migrated/group-shared main connections, not a manually added connection named "Town Crier"). |
| 3 | `src/main/java/com/vinnyvangogh/discordrunner/PluginFiles.java:10` | Stale javadoc still says `.runelite/plugin-data/gim-utilities` instead of `.runelite/plugin-data/discord-runner`. |
| 4 | `HUB-READY.md:6, 16-18, 27, 30, 65` & `BRIEF.md:1-82` | `HUB-READY.md` is outdated (still claims `icon.png` is a 1x1 67-byte placeholder, lists 337 tests and 46,555 tokens, and pre-dates the sidebar connections panel) and `BRIEF.md` is an unfilled template referencing `Discord Relay` and `AGENTS.md`. Update or remove before publishing to the Hub. |

### Mechanical Plugin Hub checks passed (verified at `9bc510c`)

- **R01 (`javax.sound`)**: pass — none used.
- **R03 (`Filepath.Unchecked`)**: pass — none used.
- **R04 (`Class.getResource`)**: pass — resources loaded via `ImageUtil.loadImageResource` (`DiscordRunnerPlugin.java:121`) and `getResourceAsStream` (`GimText.java:70`).
- **R05 (200k token automatic-review limit)**: pass — `python3 tools/tokens.py` reports **~64,781 bot-estimated tokens** (56,576 raw chars/4), well under the 200,000 limit.
- **R06 (reflection)**: pass — zero reflection; inter-plugin communication uses `PluginMessage` on the injected `EventBus` (`RelayEngine.java:207, 292`).
- **R07 (process exec / `java.awt.Desktop`)**: pass — none used.
- **R08 (system I/O)**: pass — zero `System.out`/`System.err`; uses Lombok `@Slf4j`.
- **R09 (HTTP client)**: pass — uses `@Inject OkHttpClient` (`RelayEngine.java:90`) with async `enqueue` (`DiscordSender.java:280`).
- **R10 (`Gson`)**: pass — uses `@Inject Gson` (`DiscordRunnerPlugin.java:51`, `RelayEngine.java:93`) and `gson.newBuilder()` (`ConnectionShare.java:158`).
- **R11 (native / unsafe / dynamic classloading / Java serialization)**: pass — pure Java 11 (`build.gradle:44`).
- **R12 (`Thread.sleep` / blocking `shutDown`)**: pass — uses `@Inject ScheduledExecutorService`, `pump.cancel(false)` (`RelayEngine.java:172`), no `Thread.sleep` or `awaitTermination`.
- **R13 (input automation)**: pass — none; screenshots use `DrawManager.requestNextFrameListener` (`RelayEngine.java:397, 879, 1126`).
- **R14 (`disallowed-apis.txt`)**: pass — uses `net.runelite.api.gameval.InterfaceID` and `InventoryID`, `ChatMessageManager.queue`.
- **R16 (blocking OkHttp `execute()`)**: pass — all HTTP calls use `enqueue`.
- **R18 (`net.runelite.*` package)**: pass — all sources live in `com.vinnyvangogh.discordrunner`.
- **R19 (item price cast to `int`)**: pass — all item prices and value totals use `long`.
- **R20 (generic `@ConfigGroup`)**: pass — `@ConfigGroup("discord-runner")` matches `internalName` and `rootProject.name`.
- **R21 (`log.info` / `SystemTray` / top-level `JFrame`)**: pass — `log.debug` only; dialogs are `JOptionPane` parented to `ConnectionsPanel`.
- **R24 (menu actions / world hop / party auto-join)**: pass — none used.
- **Packaging, icon, deps, tests**:
  - `icon.png`: 48×48 8-bit RGBA PNG, 2,474 bytes (also bundled in `src/main/resources/com/vinnyvangogh/discordrunner/icon.png`).
  - `LICENSE`: BSD-2-Clause.
  - Dependencies: zero non-RuneLite dependencies (`compileOnly` `runelite-client:1.13.8` and Lombok; JUnit in tests).
  - `runelite-plugin.properties`: all required keys populated, `version=` empty, `build=standard`.
  - `./gradlew test`: **403 tests, 0 failures, 0 errors, 0 skipped** (including `HubRulesTest`, `PluginIconTest`, `NoGimWordingTest`, `RenameCompletenessTest`, `RelayContractTest`).

---

## 3. Plugin Hub PR body draft

> **Reminder:** Write/verify the PR body **last**, against the exact commit placed in `plugins/discord-runner`. In particular, resolve the `RelayEngine.java:705-706` Filepath finding above before opening the Hub PR so the Compliance section below holds verbatim.

```markdown
**Discord Runner** is a standalone Discord webhook delivery plugin that posts events sent by other RuneLite plugins over RuneLite's `PluginMessage` event bus. It manages named webhook connections in a sidebar panel and turns incoming plugin events into rich Discord embeds with item thumbnails, optional screenshots, in-place edited streaks/grouped posts, a live online status board, and a daily digest.

- Repository: https://github.com/VinnyVanGogh/discord-runner-plugin
- README: https://github.com/VinnyVanGogh/discord-runner-plugin/blob/main/README.md
- `PluginMessage` contract (v1): https://github.com/VinnyVanGogh/discord-runner-plugin/blob/main/docs/contracts/discord-runner-v1.md

### Why this isn't a PR to an existing plugin

The closest existing plugins are **Dink** (`pajlads/DinkPlugin`) and single-purpose notifiers such as **Discord Notifications** and **Universal Discord Notifier**. Dink is an excellent, full-featured notifier for a player's own game events, and if a player only wants drop/level/death/quest notifications from one plugin, Dink already covers that well.

Discord Runner has a different architecture and purpose: it contains **no game-event detection of its own**. Instead, it acts as a reusable webhook sink for other plugins (starting with GIM Utilities, and open to any plugin via the documented `discord-runner` `PluginMessage` contract) that need:

- Multiple named connections with per-event-kind routing and URL-free Export/Import (SHA-256 webhook hashes only, so teammates can share routing setups without leaking webhook tokens).
- In-place message editing for level-up streaks, grouped same-kind posts, rolling "Recent deaths" boards, and netted group-storage visits across client restarts.
- A live, self-editing "Group status" board with daily repost-and-delete.
- A netted, multi-section daily digest that automatically splits across embeds/messages to stay within Discord's limits.

Bolting an inter-plugin `PluginMessage` protocol, group-storage netting, and a live status board onto Dink would add significant config and maintenance surface for events Dink itself does not produce, whereas keeping delivery in a dedicated plugin avoids duplicating webhook validation, per-webhook rate limiting, 429 retry logic, and screenshot handling across multiple plugins.

### What it does

- **Sidebar connections manager (`ConnectionsPanel`):** Add, copy, rename, toggle, and remove up to 100 named Discord connections. Webhook URLs are masked as password fields. Each connection chooses its poster name (*Webhook's own name*, *This connection's name*, or *Custom name*) and subscribes to individual event kinds; each event fans out to every enabled subscribed connection.
- **Safe Export / Import:** Export copies connection routing JSON to the clipboard using a one-way SHA-256 hash of each webhook URL (never the URL itself). Import matches hashes against existing local webhooks and marks unmatched connections off / *Needs webhook* until the user pastes a URL.
- **Rich embeds & editing:** Posts rich embeds with RuneLite CDN (`static.runelite.net`) item thumbnails, combined level-up streaks, grouped same-kind posts (up to 10 cards), rolling *Recent deaths* boards, and netted group-storage summaries. Open edited-message IDs survive restarts.
- **Optional screenshots:** Opt-in client screenshots with chat-box cropping for chat-only events, level-up chat-line waiting, held gravestone death frames, and optional second screenshots when a drop is picked up.
- **Live board & daily digest:** Maintains one edited "Group status" message (with optional daily repost and old-message cleanup) and posts a multi-section daily digest.
- **Rate limiting & quiet hours:** Per-webhook queue capped at 20 requests/minute and 50 queued posts, honouring Discord `429 Retry-After` headers and sender-configured quiet hours.

### Verification

- **Token count:** ~64,781 bot-estimated tokens (`tools/tokens.py`), well under the 200,000 automatic-review limit.
- **Unit tests:** 403 passing tests (`./gradlew test`, 0 failures, 0 skipped), including `HubRulesTest`, `RelayContractTest`, `ConnectionsTest`, `ConnectionShareTest`, `DiscordSenderTest`, `StatusBoardTest`, `DigestPostTest`, and `ChatCropTest`.
- **Icon:** 48×48 RGBA PNG (`icon.png`, 2,474 bytes).

### Compliance

- **Outbound network gate:** `"Post to Discord"` (`DiscordRunnerConfig.discordEnabled`) defaults to `false`, carries the required third-party IP warning on both the `@ConfigItem` and the sidebar confirmation dialog, and every outbound request goes asynchronously via the injected `OkHttpClient.enqueue(...)` only to user-supplied Discord webhook URLs validated against `^https://(?:(?:ptb|canary)\.)?discord(?:app)?\.com/api/webhooks/\d+/[A-Za-z0-9_-]+/?$` (`DiscordWebhook.URL`). Webhook URLs are never logged and never exported.
- **Screenshots:** Opt-in (`discordScreenshot` defaults to `false`), local player's own events only (never broadcasts or logins), captured via `DrawManager.requestNextFrameListener` and PNG-encoded off the client thread.
- **Inter-plugin communication:** Standard `net.runelite.client.events.PluginMessage` on the injected `EventBus` (namespace `discord-runner`). Zero reflection, zero shared classes.
- **Storage & resources:** Uses RuneLite's `Filepath` API (`@PluginDescriptor(internalName = "discord-runner")` and `getPluginDirectory()`) for message-ID state files, `ConfigManager` (including `secret = true` for stored connections JSON and RS-profile config for held digest lines), and `getResourceAsStream` / `ImageUtil.loadImageResource` for bundled resources.
- **Deliberately not built:** No game-event automation or input synthesis, no menu or widget modifications, no arbitrary third-party hosts, no OSRS Wiki assets/data (item icons use `static.runelite.net` only), no raw webhook URLs in exports or logs.

### Technical

- **Dependencies:** None beyond `runelite-client` and Lombok (`compileOnly`); JUnit 4 for tests only.
- **Java version:** Java 11 (`options.release.set(11)`).
- **Build:** `build=standard`.
- **Licence:** BSD-2-Clause.
- **Threading:** `onPluginMessage` stores volatile settings and dispatches event handling to `ClientThread`; screenshot PNG encoding runs on the injected `ScheduledExecutorService`; a 1-second `ScheduledExecutorService` task pumps per-webhook queues, edited threads, the live board, and the digest schedule; HTTP uses injected `OkHttpClient.enqueue`; `shutDown()` unregisters from `EventBus`, cancels the timer with `cancel(false)`, clears queues, and never blocks.
- **Tests:** 403 passing JUnit tests.
```
