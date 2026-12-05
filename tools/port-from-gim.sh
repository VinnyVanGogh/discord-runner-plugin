#!/usr/bin/env bash
# One-shot port of GIM Utilities' Discord code into Discord Relay (RUNELITE-362 split).
#
# Source: group-ironman-plugin at the split base (origin/main da4a0b2 == 15ddca7 for these
# files), per docs/contracts/discord-relay-v1.md "Relay port list". Copies each file and renames
# the package. Everything after this copy is hand-edited; do not re-run over edited files.
#
#   tools/port-from-gim.sh /path/to/group-ironman-plugin
set -euo pipefail

GIM="${1:?path to group-ironman-plugin checkout}"
S="$GIM/src"
D=src/main/java/com/vinnyvangogh/discordrelay
T=src/test/java/com/vinnyvangogh/discordrelay
R=src/main/resources/com/vinnyvangogh/discordrelay

MAIN=(
	DiscordBatch DiscordMerge DiscordQueue DiscordSender DiscordStyle DiscordWebhook
	EventPosts EventThreads EditedThreads EditedPosts LevelThreads LevelPosts LevelShot
	GraveShot GraveScreenshot StatusBoard WebhookWarnings PosterNames EasterEggLines PickupWatch
	EasterEggs Digest Webhooks
	GroupEvent EventText Amounts ItemLookup EventSettings Webhook DiscordPosterName OnlineStatus
	PluginFiles
)
TESTS=(
	DiscordMergeTest DiscordSenderTest DiscordWebhookTest EasterEggsTest EventPostsTest
	FakeDiscordTest FakeTransport GraveShotTest LevelPostsTest LevelShotTest PickupWatchTest
	PosterNamesTest StatusBoardRestartTest StatusBoardTest WebhookWarningsTest StorageValueTest
	DigestTest WebhooksTest
)

rename() { sed 's/com\.vinnyvangogh\.groupironman/com.vinnyvangogh.discordrelay/g' "$1" > "$2"; }

for f in "${MAIN[@]}"; do rename "$S/main/java/com/vinnyvangogh/groupironman/$f.java" "$D/$f.java"; done
for f in "${TESTS[@]}"; do rename "$S/test/java/com/vinnyvangogh/groupironman/$f.java" "$T/$f.java"; done
mkdir -p "$R"
cp "$S/main/resources/com/vinnyvangogh/groupironman/easter-eggs.txt" "$R/easter-eggs.txt"

# Contract doc and fixtures live on GIM's split branch (RUNELITE-362, task-1cab111b), copied
# byte for byte as the contract requires.
SPLIT="${2:-663fc4a}"
F=src/test/resources/contracts/discord-relay-v1
mkdir -p "$F" docs/contracts
git -C "$GIM" show "$SPLIT:docs/contracts/discord-relay-v1.md" > docs/contracts/discord-relay-v1.md
for j in board bye capture event-drop event-gravestone event-level-digest event-storage-attach hello legacy ready release settings; do
	git -C "$GIM" show "$SPLIT:$F/$j.json" > "$F/$j.json"
done
# GIM's side of the contract test, kept for reference while the Relay side is written.
git -C "$GIM" show "$SPLIT:src/test/java/com/vinnyvangogh/groupironman/DiscordRelayContractTest.java" \
	> "$T/GimSideContractTest.java.txt"
echo "ported ${#MAIN[@]} main, ${#TESTS[@]} test files, contract doc and 12 fixtures from $SPLIT"
