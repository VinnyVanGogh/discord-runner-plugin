# Screenshot capture checklist (pre-Hub submission)

Capture fresh screenshots for the current version before submitting Discord Runner to the RuneLite Plugin Hub. Save every PNG under `docs/images/` using the exact file names below, then link the selected shots from `README.md` (keeping `README.md` under 120 lines).

## Rules (check every capture before committing)

- **Placeholder names only: `GIM1` and `GIM2`.** Never capture a real account name, real Discord username/handle, friend list, clan list, or private server/channel name.
- **Redact or crop** any player names in game chat, over heads, on the minimap, or in the opponent overlay.
- **No webhook URLs anywhere.** In the Discord Runner sidebar, webhook URLs are masked as dots — never capture Discord's *Integrations -> Webhooks* screen, clipboard contents, or unmasked URLs (even throwaway ones).
- Use a throwaway Discord server/channel (e.g. `#test-drops`, `#test-progress`, `#test-status`) and launch the developer client with `./gradlew run` (which includes the `Scenarios (dev)` sidebar; see `SCENARIOS.md`).

## Numbered shot list

1. **Sidebar panel — Connections overview**
   - **File:** `docs/images/connections-panel.png`
   - **What to open:** Click the **Discord Runner** icon in the RuneLite right sidebar.
   - **What to show:** The **Discord connections** heading, **Post to Discord** toggle, **Add connection**, **Export** / **Import** buttons, and 2–3 sample connection cards (e.g. `Drops & Loot`, `Progress`) with masked webhook dots, **Posts as** dropdown, and one card expanded via **Events (...)** to show the grouped checkboxes.
   - **Crop:** Full height of the RuneLite sidebar panel only (no game chat or other accounts visible).

2. **Sidebar panel — Imported connection waiting for webhook**
   - **File:** `docs/images/connections-import.png`
   - **What to open:** In the **Discord Runner** sidebar, click **Export**, paste the exported JSON into **Import** on a clean profile (or change one connection's name in the pasted JSON so its hash has no local match).
   - **What to show:** An imported connection card displaying the red **Needs webhook: paste a Discord webhook link below and Save. Until then this connection posts nothing.** notice, with **On** unchecked and URL blank.
   - **Crop:** The sidebar card and header.

3. **Plugin configuration panel**
   - **File:** `docs/images/settings-panel.png`
   - **What to open:** RuneLite Configuration -> **Discord Runner**.
   - **What to show:** Both sections expanded — **Discord: connection** (*Post to Discord*) and **Discord: how to post** (*Combine level-ups*, *Group posts (minutes)*, *Attach a screenshot*, *Grave picture*, *Chat-only events: just the chat*, *Add picked-up screenshot*, *Pickup wait (minutes)*, *Mention for big events*, *Repost board daily*, *Hide storage round trips*).
   - **Crop:** The configuration panel only.

4. **Discord post — Valuable drop with screenshot and item icon**
   - **File:** `docs/images/post-drop.png`
   - **Where to stand / trigger:** Stand in a quiet spot (no other players nearby) with `GIM1` (or trigger a showcase drop via the `Scenarios (dev)` sidebar / paired sender plugin) with **Attach a screenshot** turned on.
   - **What to show:** The Discord embed for `GIM1: Valuable drop` showing the description, **Value** / **World** / **Where** fields, RuneLite item thumbnail, game screenshot attachment, and footer.
   - **Crop:** Tight crop around the Discord message/embed only; verify no real Discord user/server names or in-game player names appear.

5. **Discord post — Combined level-ups with chat-box crop**
   - **File:** `docs/images/post-levels.png`
   - **What to trigger:** With **Combine level-ups** at `60 min`, **Attach a screenshot** on, and **Chat-only events: just the chat** on, send 2+ level-ups for `GIM1` across two skills (or 2+ levels in one skill so the span line reads e.g. `Thieving 44 → 46 (+2) in ...`).
   - **What to show:** One edited Discord message containing stacked skill cards with the chat-box cropped screenshot on the top card.
   - **Crop:** Tight crop around the Discord message; confirm the cropped chat box shows only `GIM1` / game messages and no real player names.

6. **Discord post — Live "Group status" board**
   - **File:** `docs/images/post-status-board.png`
   - **What to trigger:** Enable the live board in the sending plugin with placeholder members `GIM1` and `GIM2` and let the 20 s settle window elapse.
   - **What to show:** The **Group status** embed listing `GIM1` and `GIM2` with their online/offline status and the `Updated <relative time>` line.
   - **Crop:** Tight crop around the embed only.

7. **Discord post — Daily digest**
   - **File:** `docs/images/post-daily-digest.png`
   - **What to trigger:** Trigger a daily digest containing 2–3 sections (e.g. Drops, Storage with netted moves, Progress with grouped skill levels) for `GIM1` and `GIM2`.
   - **What to show:** Multi-section colour-coded embeds, member fields for `GIM1` / `GIM2`, section totals summary, item thumbnail, and the `Daily digest · ... · next ...` footer.
   - **Crop:** Tight crop around the digest embeds only.
