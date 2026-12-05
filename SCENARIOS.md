# Scenarios and Paste JSON (dev tooling)

A "Scenarios (dev)" sidebar for the developer client (`./gradlew run`). It posts
made-up game events into the client's real event bus, on the client thread, as
the game would, so a plugin can be exercised with realistic data without
playing. **It lives in `src/test`, so it is never in the Plugin Hub build.**
It sends no game input and nothing reaches Jagex: an event is a Java object
handed to subscribers.

## Who receives the events: Send to

- **This plugin only** (default): the events go to a private
  `net.runelite.client.eventbus.EventBus` with only the plugin under test
  registered on it (`eventBus.register(plugin)`, no reflection). No other plugin
  in the client ever sees them. The launcher names the plugin:
  `ScenariosPlugin.use(kinds, MyPlugin.class)` (the scaffold already does). The
  plugin must be enabled; objects it registers on the client's bus itself (an
  overlay, a helper) are not on the private bus.
- **All plugins**: the client's real bus, for cross-plugin tests.

A plugin's own outputs (a webhook, a sound) stay **real**: a webhook you set gets
real posts, so point it at a test channel first. The *Dry run outputs* checkbox
(**off** by default) writes "would have sent" lines to the log instead, for
outputs the launcher wires through `DryRun.shared().wrap(name, realSender)`.

## The sidebar

- **Scenarios** tab: pick a built-in (`src/test/resources/scenarios/*.json`)
  or a saved scenario. *Run* plays it with its waits, *Step* fires one event at
  a time, *Reload* re-reads the files. The `Showcase:` built-ins (Twisted bow
  from Chambers of Xeric, pet, collection log slot, level 99, boss personal
  best) exist to preview Discord posts.
- **Paste JSON** tab: paste JSON, then *Send* (fires it now, waits ignored),
  *Save as...* (keeps it as a named scenario), or *Kinds* (prints every kind's
  fields and a working example in the log).

Errors name the step and the fix, for example
`step 2 (stat): missing field 'level'` or
`unknown kind 'teleport'; known kinds: [chat, container, ...]`. Nothing is
posted unless the whole payload is valid.

## What you can paste

Any of these three shapes:

```json
{"kind": "stat", "skill": "WOODCUTTING", "level": 61, "xp": 272000}
```

```json
[
  {"kind": "chat", "type": "GAMEMESSAGE", "message": "Your ring of dueling has 7 charges left."},
  {"kind": "stat", "skill": "PRAYER", "level": 43}
]
```

```json
{
  "name": "My scenario",
  "description": "shown in the panel",
  "steps": [
    {"kind": "container", "id": "INVENTORY", "items": {"SHARK": 10}, "wait": 0, "note": "shown in the log"}
  ]
}
```

In a step, `kind` picks the event, `wait` is milliseconds before it fires
(ignored by *Send*), `note` is shown in the log, and every other key is a field
of that kind. Anywhere a number is expected a registered constant name works
(`"id": "INVENTORY"`, `"SHARK": 10`).

## Core kinds

| kind | fields | example |
| --- | --- | --- |
| `chat` | `type` (ChatMessageType), `message`, `name?`, `sender?`, `timestamp?` | `{"kind":"chat","type":"GAMEMESSAGE","message":"hi"}` |
| `stat` | `skill`, `level`, `xp?`, `boosted?` | `{"kind":"stat","skill":"PRAYER","level":43}` |
| `container` | `id`, `items` (`{item: qty}`) | `{"kind":"container","id":"BANK","items":{"COINS":1000}}` |
| `varbit` / `varp` | `varbit` or `varp`, `value` | `{"kind":"varbit","varbit":4070,"value":1}` |
| `widgetLoaded` / `widgetClosed` | `group` | `{"kind":"widgetLoaded","group":"BANK_GROUP"}` |
| `userPart` | `memberId?` | `{"kind":"userPart","memberId":2}` |
| `tick`, `gameState` | headless only | skipped in the live client: the game ticks for you |

Constants out of the box: containers `INVENTORY` 93, `EQUIPMENT` 94, `BANK` 95,
`LOOTING_BAG` 516; widget `BANK_GROUP` 12; items `COINS`, `SHARK`, `LOBSTER`,
`LOGS`, `OAK_LOGS`, `WILLOW_LOGS`, `YEW_LOGS`, `DRAGON_BONES`, `ABYSSAL_WHIP`,
`RUNE_SCIMITAR`, `LOOTING_BAG_ITEM`, `RING_OF_DUELING_8`, `AMULET_OF_GLORY_6`,
`PRAYER_POTION_4`. Add more with `EventKinds.constant`. The authoritative list
of kinds and fields is `CoreKinds` and the *Kinds* button; a test parses every
documented example so this cannot drift.

Not fakeable at all: `ActorDeath`, `NpcLootReceived` (they need a live
`Actor`/`NPC`, and plugins compare them to the local player). Fake those at the
plugin's own seam with a plugin kind.

## Placeholder names

Scenarios use `GIM1`, `GIM2`... never a real account name, so screenshots and
committed data are safe (`LESSONS.md` #7).

## Saved scenarios

*Save as...* validates, then writes `<name>.json` (lower-case, `a-z 0-9 - _`
only, so a name cannot leave the folder) to
`.runelite/plugin-data/discord-runner-scenarios/scenarios/`, through the Filepath API.
They appear in the *Scenarios* picker after *Reload*. Copy one into
`src/test/resources/scenarios/` to make it a built-in.

## Adding your plugin's own kinds

Plugin-specific payloads (a group-sync message, a member state) are kinds the
plugin registers, each with its fields and a working example:

```java
EventKinds kinds = EventKinds.core().add("memberState",
    "member: name; level",
    "{\"kind\":\"memberState\",\"member\":\"GIM1\",\"level\":126}",
    f -> new MemberState(f.string("member"), f.integer("level")));
ScenariosPlugin.use(kinds);   // in the launcher, before loadBuiltin
```

If the event is only meaningful to a headless test rig, build it with
`EventFactory.headless("why", factory)` and the panel skips it live.
