# Discord Runner: setup and development

Renamed from Discord Relay: the package, classes, config group (`discord-runner`), `PluginMessage` namespace and
data directory all moved. `LegacyGroupCopy` copies the old `discord-relay` group once and reads the old data
directory while the new one is empty; the old values are never written or deleted.

The README is for players and stays short. Everything else lives here.

## Building

```sh
./gradlew build         # compiles and runs the tests, including HubRulesTest
./gradlew run           # launches a developer client with the plugin side-loaded
python3 tools/tokens.py # Plugin Hub token count (automatic review skips > 200k)
scripts/preflight.sh    # mechanical Plugin Hub checks before a PR
```

Logging in to the developer client uses a Jagex account:
<https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts>

## How other plugins talk to it

Only through RuneLite's `PluginMessage` on the event bus, namespace `discord-runner`. No reflection and no
shared classes. The messages, fields and fixtures are in
[docs/contracts/discord-runner-v1.md](docs/contracts/discord-runner-v1.md); the fixtures under
`src/test/resources/contracts/discord-runner-v1/` are byte-for-byte copies of GIM Utilities' and
`RelayContractTest` runs them from Relay's side. A change to any message is a change to both plugins: bump
`v`, update the fixtures in both repos, keep both contract tests green.

Code map:

| File | Role |
| --- | --- |
| `RelayEngine` | Receives the messages; posts, merges, edits, screenshots, the board and the digest |
| `RelayContract` | Reads and writes the messages; the plain post for any plugin |
| `GimMigration` | One-time copy of GIM Utilities' Discord settings (`gimutilities` group, read only) and its held digest |
| `DiscordSender`, `DiscordQueue` | The send queue: `PER_MINUTE` 20, `MAX_QUEUED` 50, 429 and Retry-After, quiet hours |
| `DiscordWebhook`, `DiscordMerge`, `DiscordBatch` | Payloads and merged moments, ported from GIM Utilities |
| `LevelPosts`, `EventPosts`, `EditedThreads` | Level streaks and grouped posts edited in place |
| `StatusBoard` | The live board's post, edit, daily repost and delete; its lines come from the sender |

## Files on disk

The plugin keeps its files in its own data directory through RuneLite's
Filepath API (see `AGENTS.md`, File I/O). Nothing is written anywhere else:
`status-board.txt` (the live board's message ids), `level-streaks.txt` and
`grouped-posts.txt` (open edited posts, so a restart keeps editing them). The
daily digest's held events are RuneLite RS-profile config (`discord-runner`
group, `digestLines`, `digestLastAt`). A row is tab separated: category, line,
type code, time, member, text, number, previous, items, taken (`DigestTest`).
A row of only `CATEGORY<tab>Member: words`, GIM Utilities' older shape, still
reads and is saved back the same way.

## Upgrading from GIM Utilities' own Discord posts

On its first start Relay copies every Discord connection and "how to post"
setting from GIM Utilities' config group (`gimutilities`) into its own under
the same key names, unless Relay already has a value. GIM's values are only
read, never changed. At each login, the profile's held digest lines are
carried over once the same way. GIM Utilities also sends its saved board ids,
level streaks and grouped posts once (`legacy`), so Relay keeps editing the
same Discord messages.

## Screenshots

README images live in `docs/images/`. Use placeholder account names
(`GIM1`, `Member 1`), never a real player's name.
