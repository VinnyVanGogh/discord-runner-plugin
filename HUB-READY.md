# Plugin Hub readiness: Discord Runner

Renamed from Discord Relay (RUNELITE-586): package, classes, slug, config group, `PluginMessage` namespace and contract. The GitHub repo is renamed to `discord-runner-plugin` after this merges.

Prep only. Nothing has been submitted to `runelite/plugin-hub`. The Board submits after testing in game.
Checked against `main` at `b617239` (task RUNELITE-573). Hub freeze applies: no feature changes.

## Checklist

Legend: **done** = already fine, **fixed** = fixed in this PR, **BOARD** = only the Board can do it.

| # | Item | Status | Evidence / note |
| --- | --- | --- | --- |
| 1 | `runelite-plugin.properties`: displayName, author, description, tags, plugins, `version=` empty, `build=standard` | done | all keys present |
| 2 | Plugin repo is public | BOARD | not verifiable from the run (no network); confirm `github.com/VinnyVanGogh/discord-runner-plugin` is public (after the repo rename) |
| 3 | `icon.png` real PNG, max 48x72 | **BOARD** | current file is the scaffold's 1x1 placeholder (67 bytes). Replace with a real 48x48 PNG. Not fixable here: a run cannot author a binary image |
| 4 | README matches what ships | fixed | removed a `![Discord Runner](docs/images/hero.png)` link to an image that does not exist. Settings table and limits match `DiscordRunnerConfig` (32 `keyName`s) as of this commit |
| 5 | README/SETUP screenshots retaken for this version | **done** | `docs/images/connections.png` (sidebar panel with IP warning and masked webhook URLs) and `docs/images/settings.png` (plugin configuration panel) committed, metadata-stripped, and linked in `README.md`. Sample Discord post-embed shot was skipped; optional remaining shots are in `docs/screenshots-todo.md` |
| 6 | SETUP.md matches the code | done | build commands, `PluginMessage` contract, files on disk, GIM migration all match the sources |
| 7 | LICENSE (BSD-2-Clause) at repo root | done | `LICENSE`, "BSD 2-Clause License", 2026 VinnyVanGogh |
| 8 | Third-party attribution | done | no OSRS Wiki data (CC BY-NC-SA) is used or bundled. Item icons come from `static.runelite.net` (RuneLite's own CDN). The only bundled resource is `easter-eggs.txt` (own text) |
| 9 | No reflection, process exec, Desktop, `java.io.File`, `getResource(`, `new Gson`, other HTTP client, `Thread.sleep`, input automation, menu changes, `log.info` | done | grep over `src/main/java` found none; `HubRulesTest` also enforces the file and resource rules in the build |
| 10 | Network calls | done | only Discord webhook URLs the player adds (regex-limited to `discord.com`/`discordapp.com`/`ptb`/`canary`) and RuneLite's `static.runelite.net` icons, through the injected OkHttpClient. "Post to Discord" defaults to Off and carries the required IP warning (`DiscordWebhook.WARNING`) |
| 11 | Manifest `warning=` for the third-party call | **BOARD** | `@PluginDescriptor` has no `warning` attribute in RuneLite 1.13.8, so it goes in the Hub manifest. See the manifest below |
| 12 | Config names fit the panel | done | group `discord-runner` (specific, matches the slug). Frozen once published: never rename a group or `keyName` without a migration. The pre-rename `discord-relay` group is copied once by `LegacyGroupCopy` |
| 13 | Filepath API | done | `@PluginDescriptor(internalName = "discord-runner")`, `getPluginDirectory()` used via `PluginFiles` |
| 14 | Size vs the 200k-token limit | done | `python3 tools/tokens.py`: bot estimate 46,555 tokens (limit 200,000) |
| 15 | No agent files tracked | done | `CLAUDE.md`, `AGENTS.md`, `.claude/`, `.staypoint/` are in `.gitignore` and not tracked |
| 16 | Zero non-RuneLite dependencies | done | `build.gradle` only has `compileOnly` runelite-client and lombok, plus test deps (JUnit); runelite-client pinned to 1.13.8 |
| 17 | `./gradlew build` and full test suite | done | `./gradlew test` `BUILD SUCCESSFUL` after the rename: **337 tests, 0 failures, 0 errors, 0 skipped** |
| 18 | `scripts/preflight.sh`, `tools/hub_ready.py` | partial | `preflight.sh` could not be run by the run's sandbox (the gate refuses a script that names `.staypoint`); its checks were run by hand (rows 9, 14, 15, 16). `tools/hub_ready.py` does not exist in this repo. Board: run `scripts/preflight.sh --build` once in a terminal |
| 19 | Companion plugin dependency | **BLOCKER?** | Relay posts nothing by itself. See Blockers |
| 20 | Slug free on the Hub | BOARD | check `discord-runner` against the Hub index (command in the `runelite-hub-submit` skill, section 5) before writing the manifest |

## In-game tests the Board must run before submitting

Run with `./gradlew run` (developer client), or from the built jar. Use a throwaway Discord server and a webhook made for the test.

1. Open the plugin config. Confirm the "Discord Runner" panel shows the settings in README order, and that "Post to Discord" is **Off** by default and shows the IP warning when turned on.
2. Paste the Main webhook, turn Post to Discord on. Confirm a rich embed arrives for an event sent by GIM Utilities (a drop, then a level-up). Confirm item icons render.
3. Confirm every post is a rich embed: there is no plain-text option.
4. Level up twice within the "Combine level-ups" window: confirm one message is edited, with a card per skill.
5. Send three same-kind events within "Group posts": confirm one edited message.
6. Turn on "Attach a screenshot": confirm a screenshot on your own post only. Die once: confirm the grave picture follows "Grave picture". Pick up a drop with "Add picked-up screenshot" on: confirm the second shot appears.
7. Confirm the "Group status" board posts, edits, and (next day, or by changing the setting) reposts and deletes the old one.
8. Restart the client mid-streak: confirm edits continue on the same Discord message (files in `.runelite/plugin-data/discord-runner`).
9. Upgrade path: with GIM Utilities Discord settings present, first start copies them (webhooks kept); GIM's own values are unchanged. On a profile that has settings under the old `discord-relay` group, they appear under Discord Runner and the old values stay.
10. Rate limit: fire many events quickly; confirm at most 20 requests a minute and no crash. Disable the plugin; confirm shutdown does not hang the client.
11. Turn Post to Discord off: confirm nothing is sent.

## Plugin Hub manifest (what the Board submits)

File `plugins/discord-runner` in the `runelite/plugin-hub` fork, no extension:

```
repository=https://github.com/VinnyVanGogh/discord-runner-plugin.git
commit=<full 40-char sha of main after this PR merges>
warning=This plugin sends the Discord webhook posts you configure to Discord, a 3rd-party server not controlled or verified by RuneLite developers. Your IP address is visible to Discord.
```

`commit` is the merge target: after the Board merges this PR, take `git rev-parse origin/main` from the plugin repo. It cannot be filled in before the merge. Write the PR body last, from the code at that commit (`runelite-hub-submit`, section 3), including the "why this isn't a PR to an existing plugin" section. Keep one PR; push fixes to it.

## Blockers

1. **Icon**: `icon.png` is a 1x1 placeholder. Replace before submitting (row 3).
2. **Companion plugin**: Relay emits nothing alone. Its first sender is **GIM Utilities**, and the migration reads GIM's `gimutilities` config group. The run could not check whether GIM Utilities is on the Hub (no network). If it is not, submit both together or GIM first, or Hub reviewers will see a plugin that does nothing. Relay's contract (`docs/contracts/discord-runner-v1.md`) lets any plugin send plain posts, so say so in the PR body.
3. Public repo, slug check and `preflight.sh --build` (rows 2, 18, 20) need a networked terminal.
