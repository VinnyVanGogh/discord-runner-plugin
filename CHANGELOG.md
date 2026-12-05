# Changelog

## Unreleased

- No default connections, for real (RUNELITE-621). The seven blank defaults an earlier version saved were only
  dropped when every field was untouched, so anyone who had used the old poster-name settings kept all seven. A
  connection with a default id and name and no webhook URL is now dropped once at start; one with a URL, or renamed,
  or of your own, is never touched.
- Export and Import in the sidebar (RUNELITE-621). Export copies JSON to the clipboard: each connection's name,
  events, poster choice and On switch, plus a one-way SHA-256 hash of its webhook link, never the link. Import adds or
  updates connections by name; a hash that matches a link you already have keeps that link, otherwise the connection
  comes in with no link, off and marked "needs webhook" until you paste one. Import is limited to 64 KB and 100
  connections, and nothing in it is logged.
- The sidebar panel never asks for more than the sidebar's width, so it does not scroll sideways.

- Sidebar panel with unlimited named connections (RUNELITE-604). Each connection has a name, a webhook URL
  (hidden as dots), a poster-name choice, an On switch and the event kinds routed to it; add, rename, duplicate and
  remove. An event goes to every enabled connection subscribed to it. The first run turns the seven fixed webhooks
  into default connections with today's names (Town Crier, World Hopper, Party Pete, Skillcape Seller, Death's
  Office, Gielinor Banker, Varrock Herald), URLs and poster choices kept; an empty URL still uses Town Crier's. The
  old config keys stay, hidden and read-only. The `PluginMessage` contract is unchanged.

- Renamed Discord Relay to Discord Runner (package, classes, config group `discord-runner`, `PluginMessage`
  namespace `discord-runner`, contract `docs/contracts/discord-runner-v1.md`). Settings under the old
  `discord-relay` group are copied once on first start, never deleted.
