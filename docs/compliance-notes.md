# Compliance notes

Preflight passes with no failures. Its one warning is non-ASCII glyphs in shipped strings; `HubRulesTest` checks that the RuneLite font draws them, and it passes.

The plugin makes one third-party network call, a POST to Discord webhooks the player enters. It is off by default and the Hub manifest carries `warning=` for the IP exposure.
