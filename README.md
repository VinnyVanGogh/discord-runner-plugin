# Discord Runner

Posts events from your plugins to Discord webhooks you add

## What it does

Discord Runner posts to your Discord channels for other plugins. A sending plugin hands it events (drops, pets,
deaths, levels, storage visits, logins and more) over RuneLite's `PluginMessage` bus; Discord Runner turns them
into rich Discord embeds with item icons and optional game screenshots. It combines bursts of level-ups or
same-kind events into one edited message, maintains a live "Group status" board, and posts a daily digest.

Which events post, value thresholds, digest categories and quiet hours are still configured in the plugin that
sends the events (for a group, that plugin's shared group settings).

## Connections (sidebar panel)

Manage your webhooks in the **Discord Runner** sidebar panel:

- A fresh install starts with no connections. If you previously used GIM Utilities' built-in Discord webhooks or
  an earlier Discord Runner build, any webhook that had a URL is copied into a connection on first start.
- Click **Add connection** to create a named connection (up to 100), paste its Discord webhook URL (masked as
  dots), pick **Posts as** (*Webhook's own name*, *This connection's name*, or *Custom name*), tick which event
  kinds it should receive, and click **Save**.
- Each event goes to every enabled connection subscribed to it. You can also **Copy** (duplicate) or **Remove**
  a connection, or toggle **Post to Discord** from the top of the panel.
- **Export** copies your connections to the clipboard as JSON with a one-way SHA-256 hash of each webhook URL,
  never the URL itself. **Import** adds or updates connections by name, keeping any matching local webhook and
  leaving unmatched ones off and marked *Needs webhook* until you paste a URL and save.

![Discord connections sidebar panel](docs/images/connections.png)

## Settings

![Discord Runner settings panel](docs/images/settings.png)

| Setting | Default | What it does |
| --- | --- | --- |
| Post to Discord | Off | Post events other plugins send to your connections. Sends your IP address to Discord, a 3rd-party server. |
| Sidebar position (`discord-runner.sidebarPosition`) | 7 | Where the Discord Runner icon sits in the sidebar (-99 to 99). Lower is nearer the top. Changes apply at once. |
| Combine level-ups | 60 min | Levels within this window (0–240 min) edit one message, one card per skill (up to 10 cards). 0 is off. |
| Group posts (minutes) | 30 min | Same-kind events within this window (0–240 min) edit one message, up to 10 cards. Storage nets totals; deaths fold older rows into a *Recent deaths* card. 0 is off. |
| Attach a screenshot | Off | Attach a game screenshot to each of your own posts. |
| Grave picture | Where I died | For gravestone posts: *Where I died*, *Current view*, or *None*. Needs *Attach a screenshot*. |
| Chat-only events: just the chat | On | Posts that are only a chat line (levels, quests, pets, collection log, deaths...) crop to the chat box. Drops keep the full screen. Falls back to full screen if chat is hidden. Needs *Attach a screenshot*. |
| Add picked-up screenshot | Off | Your own drop posts get a second screenshot once you pick the drop up (sent on its own, not grouped). Needs *Attach a screenshot*. |
| Pickup wait (minutes) | 5 min | How long (1–30 min) after a drop posts a pickup still adds the second screenshot. |
| Mention for big events | empty | Pinged on pets, 99s, max, raid uniques and Hardcore group lives, e.g. `<@&role id>`. |
| Repost board daily | On | Live board: after midnight, repost at the bottom of the channel and delete the old one. |
| Hide storage round trips | Off | Daily digest: leave out items taken from group storage and put back the same day. |

The daily digest posts one embed per section (Drops, Deaths, Storage, Progress, Group, Activities) in the live
posts' colours, one field per member, the section's most valuable item as its thumbnail (where applicable) and
its totals as the summary. Storage moves are netted over the day, level-ups group per skill ("Magic 61 → 63"),
and requests list their items. A long day splits into continuation fields, embeds and posts rather than cutting.

## Limitations

- Discord Runner posts nothing on its own: it needs a plugin that sends it events using the `discord-runner`
  `PluginMessage` contract in [docs/contracts/discord-runner-v1.md](docs/contracts/discord-runner-v1.md).
- Each webhook URL has its own queue: at most 20 requests per minute and up to 50 waiting posts (beyond that,
  the oldest waiting post is dropped). When Discord returns HTTP 429, Discord Runner honours `Retry-After`. Posts
  during quiet hours wait until quiet hours end.
- Screenshots are of your own screen only, never another member's event or a login.
- Webhook links are restricted to Discord webhook URLs (`discord.com` / `discordapp.com`, including `ptb` and
  `canary`), are never logged, and are never included in **Export**. They leave this client only if your group
  leader turns on "Share webhooks with the group" in the sending plugin.

Building and setup: [SETUP.md](SETUP.md).

## License

BSD-2-Clause. See [LICENSE](LICENSE).
