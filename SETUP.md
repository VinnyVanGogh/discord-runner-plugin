# Discord Runner: setup and development

Renamed from Discord Relay: the package, classes, config group (`discord-runner`), `PluginMessage` namespace and
data directory all moved. `LegacyGroupCopy` copies the old `discord-relay` config group and RS-profile digest
keys once; `RelayEngine` falls back to reading data files from the old `discord-relay` directory while the new
one has none. Old values are never written or deleted.

The README is for players and stays short. Everything else lives here.

## Building

```sh
./gradlew build         # compiles and runs the tests, including HubRulesTest
./gradlew run           # launches a developer client with the plugin and Scenarios (dev) sidebar
python3 tools/tokens.py # Plugin Hub token count (automatic review skips > 200k)
scripts/preflight.sh    # mechanical Plugin Hub checks before a PR
```

Logging in to the developer client uses a Jagex account:
<https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts>

For the dev-only Scenarios sidebar (`src/test`, excluded from Plugin Hub builds), see [SCENARIOS.md](SCENARIOS.md).

## How other plugins talk to it

Only through RuneLite's `PluginMessage` on the event bus, namespace `discord-runner`. No reflection and no
shared classes. The messages, fields and fixtures are in
[docs/contracts/discord-runner-v1.md](docs/contracts/discord-runner-v1.md); the fixtures under
`src/test/resources/contracts/discord-runner-v1/` are byte-for-byte copies of GIM Utilities' and
`RelayContractTest` runs them from Discord Runner's side. A change to any message is a change to both plugins:
bump `v`, update the fixtures in both repos, and keep both contract tests green.

Code map:

| File | Role |
| --- | --- |
| `DiscordRunnerPlugin`, `DiscordRunnerConfig` | Plugin entry point, `ClientToolbar` registration, and `discord-runner` config (visible settings plus hidden legacy webhook keys) |
| `ConnectionsPanel`, `Connections`, `Connection`, `ConnectionShare` | Sidebar UI for unlimited named connections (up to 100), event routing, and URL-free SHA-256 Export/Import (64 KB / depth-6 limit) |
| `RelayEngine` | Receives `PluginMessage` events; coordinates posting, merging, editing, screenshots, live board and daily digest |
| `RelayContract` | Reads and writes `discord-runner` v1 messages; builds plain embed posts for any sending plugin |
| `GimMigration`, `LegacyGroupCopy` | One-time read-only copy of GIM Utilities' (`gimutilities`) and pre-rename (`discord-relay`) settings and held digest |
| `DiscordSender`, `DiscordQueue` | Per-webhook async send queue (`OkHttpClient.enqueue`): `PER_MINUTE` 20, `MAX_QUEUED` 50, 429 `Retry-After`, quiet hours |
| `DiscordWebhook`, `DiscordMerge`, `DiscordBatch` | Rich embed payloads, moment batching/merging, URL validation and IP warning constant |
| `LevelPosts`, `LevelThreads`, `EventPosts`, `EventThreads`, `EditedPosts`, `EditedThreads`, `DeathBoard` | Level streaks, grouped posts edited in place, rolling "Recent deaths" board and netted storage visits |
| `StatusBoard` | Live "Group status" board: post, edit (10 s min gap), daily repost and delete; lines come from the sender |
| `Digest`, `DigestPost` | Daily digest storage, schedule, netting/grouping and multi-embed/multi-post splitting |
| `ChatCrop`, `LevelShot`, `GraveShot`, `PickupWatch` | Chat-box screenshot crop, level-up chat wait, held gravestone frame and drop pickup second screenshot |
| `EasterEggs`, `EasterEggLines`, `PluginFiles` | Optional flavour lines (`easter-eggs.txt`) and atomic Filepath API file read/write |

## Files on disk

The plugin writes its files only in its own data directory (`.runelite/plugin-data/discord-runner`) through
RuneLite's `Filepath` API (`PluginFiles`): `status-board.txt` (live board message ids keyed by webhook id, never
by token), `level-streaks.txt` and `grouped-posts.txt` (open edited posts, so a restart keeps editing them).

The player's connections are stored as JSON in RuneLite config under group `discord-runner`, key `connections`
(`hidden = true`, `secret = true`). The daily digest's held events are stored in RuneLite RS-profile config
(`discord-runner` group, `digestLines` and `digestLastAt`). A row is tab-separated: category, line, type code,
time, member, text, number, previous, items, taken (`DigestTest`). A row of only `CATEGORY<tab>Member: words`
(the older shape) still reads and is saved back the same way.

## Upgrading from GIM Utilities' own Discord posts

On its first start Discord Runner copies every Discord connection and "how to post" setting from GIM Utilities'
config group (`gimutilities`) into its own under the same key names, unless Discord Runner already has a value.
GIM's values are only read, never changed. `Connections.fromLegacy` then turns each migrated webhook that had a
URL into a named connection (folding events from empty category webhooks into Town Crier when Main had a URL); a
fresh install with no URLs starts with zero connections. At each login, the profile's held digest lines are
carried over once the same way. GIM Utilities also sends its saved board ids, level streaks and grouped posts
once (`legacy`), so Discord Runner keeps editing the same Discord messages.

## Screenshots

README images live in `docs/images/`. Use placeholder account names (`GIM1`, `GIM2`) only, never a real player's
name or a webhook URL. See [docs/screenshots-todo.md](docs/screenshots-todo.md) for the shot list.
