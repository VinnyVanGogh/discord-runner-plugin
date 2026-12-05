# Discord Runner

Posts events from your plugins to Discord webhooks you add

> Renamed from Discord Relay before its Plugin Hub launch. Settings stored under the old `discord-relay` group are copied over once, and never deleted.

## What it does

Discord Runner posts to your Discord channels for other plugins. A plugin sends it your drops, pets,
deaths, levels, storage visits and logins; Runner turns them into Discord posts with embeds, item icons and
an optional game screenshot. It groups a burst of level-ups or same-kind events into one edited message,
keeps a live "Group status" board, and sends a daily digest. If a plugin you used before kept its own Discord
settings, Runner copies them over the first time it starts, so you keep your webhooks.

Which events post, the thresholds, the digest's categories and quiet hours are still chosen in the plugin
that sends them (for a group, that plugin's shared group settings).

## Settings

| Setting | Default | What it does |
| --- | --- | --- |
| Post to Discord | Off | Posts the events other plugins send to the webhooks below. Sends your IP address to Discord. |
| Main webhook | empty | Gets every post with no webhook of its own. |
| Online status, Drops & loot, Progress, Deaths & danger, Group storage, Daily digest webhooks | empty | Each kind's own channel. Empty uses Main. |
| *name* / *custom name* (one pair per webhook) | Webhook's own | Post under the webhook's name, the default name (Town Crier, Party Pete...), or your own. |
| Combine level-ups | 60 min | Level-ups within this window edit one message, a card per skill. 0 is off. |
| Group posts | 30 min | Same-kind events within this window edit one message, up to 10 cards. 0 is off. |
| Attach a screenshot | Off | A game screenshot on each of your own posts. |
| Chat-only events: just the chat | On | Posts that are only a chat line (levels, quests, pets, collection log, deaths...) show a picture of the chat box, not the whole screen. Drops keep the full screen. Falls back to the full screen when the chat is hidden. Needs 'Attach a screenshot'. |
| Grave picture | Where I died | For gravestone posts: where you died, where you stand, or none. |
| Add picked-up screenshot | Off | Your drop posts get a second screenshot once you pick the drop up. |
| Pickup wait | 5 min | How long after a drop posts a pickup still adds that screenshot. |
| Mention for big events | empty | Pinged on pets, 99s, max and Hardcore lives, e.g. `<@&role id>`. |
| Repost board daily | On | After midnight the live board is posted again at the bottom and the old one deleted. |
| Hide storage round trips | Off | Daily digest: leave out items taken from group storage and put back the same day. |

The daily digest is one embed per section (Drops, Deaths, Storage, Progress, Group, Activities) in the live posts'
colours, a field per member, the section's most valuable item as its picture and its totals as its summary. Storage
moves are netted over the day (a round trip reads as one line, not two big moves), level-ups group per skill
("Magic 61 → 63"), and a request lists its items in full. A long day splits into more fields, embeds and posts
rather than being cut.

## Limitations

- Runner posts nothing on its own: it needs a plugin that sends it events (any plugin using the
  `discord-runner` message described in `docs/contracts/discord-runner-v1.md`).
- Relay sends at most 20 requests a minute and holds at most 50 waiting; beyond that the oldest waiting
  post is dropped. When Discord says to wait (429), Relay waits. Posts in quiet hours wait until they end.
- Screenshots are of your own screen only, never another member's event.
- Your webhook links stay in this client. They are shared with your group only if your group leader turns
  on "Share webhooks with the group" in the plugin that sends the events.

Building and setup: [SETUP.md](SETUP.md).

## License

BSD-2-Clause. See [LICENSE](LICENSE).
