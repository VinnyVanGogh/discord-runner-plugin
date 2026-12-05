package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Relay's side of the discord-runner v1 contract, run over the fixtures shared byte for byte with GIM Utilities
 * (src/test/resources/contracts/discord-runner-v1/). GIM's side runs the same files in its DiscordRunnerContractTest.
 */
public class RelayContractTest
{
	private static final Gson GSON = new Gson();
	private static final JsonParser PARSER = new JsonParser();
	private static final List<String> FROM_GIM = Arrays.asList("hello", "event-drop", "event-level-digest",
		"event-storage-attach", "event-gravestone", "board", "settings", "capture", "release", "legacy", "bye");

	@SuppressWarnings("unchecked")
	private static Map<String, Object> fixture(String name)
	{
		String path = "/contracts/discord-runner-v1/" + name + ".json";
		try (InputStream in = RelayContractTest.class.getResourceAsStream(path))
		{
			assertNotNull(path, in);
			return GSON.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), Map.class);
		}
		catch (IOException e)
		{
			throw new AssertionError(e);
		}
	}

	private static Map<String, Object> data(String name)
	{
		return RelayContract.map(fixture(name).get("data"));
	}

	// ---- Adversarial first: what must never be taken, or never throw ----

	@Test
	public void relaysOwnMessagesAreNeverTakenBack()
	{
		assertFalse(RelayContract.accepts(RelayContract.NAMESPACE, data("ready")));
		Map<String, Object> bye = new HashMap<>(data("bye"));
		bye.put("source", RelayContract.SOURCE);
		assertFalse(RelayContract.accepts(RelayContract.NAMESPACE, bye));
		assertFalse("ready() is sent as Relay", RelayContract.accepts(RelayContract.NAMESPACE,
			RelayContract.ready(RelayEngine.VERSION, true, Webhooks.of(new DiscordRunnerConfig()
			{
			}).settings())));
	}

	@Test
	public void anUnknownVersionOrNamespaceIsIgnored()
	{
		Map<String, Object> event = new HashMap<>(data("event-drop"));
		event.put("v", 2);
		assertFalse(RelayContract.accepts(RelayContract.NAMESPACE, event));
		event.remove("v");
		assertFalse("no version at all", RelayContract.accepts(RelayContract.NAMESPACE, event));
		assertFalse(RelayContract.accepts("shortest-path", data("event-drop")));
		assertFalse(RelayContract.accepts(RelayContract.NAMESPACE, null));
	}

	@Test
	public void anUnknownEventTypeIsNoStructuredEvent()
	{
		Map<String, Object> data = new HashMap<>(data("event-drop"));
		Map<String, Object> event = new HashMap<>(RelayContract.map(data.get("event")));
		event.put("type", "SOMETHING_NEW");
		event.put("code", "zz");
		data.put("event", event);
		assertNull(RelayContract.event(data));
	}

	@Test
	public void wrongTypesReadAsDefaultsAndNeverThrow()
	{
		Map<String, Object> data = new HashMap<>();
		Map<String, Object> event = new HashMap<>();
		event.put("type", "DROP");
		event.put("at", "yesterday");
		event.put("member", 42);
		event.put("items", "lots");
		event.put("world", -5);
		data.put("event", event);
		GroupEvent e = RelayContract.event(data);
		assertNotNull(e);
		assertEquals(0, e.at);
		assertEquals("", e.member);
		assertTrue(e.items.isEmpty());
		assertEquals(0, e.world);
		assertFalse("a drop with no items is not worth posting", e.isValid());

		Map<String, Object> settings = new HashMap<>();
		settings.put("discordTypes", Arrays.asList("DROP", 7, "NOT_A_KIND"));
		settings.put("digestHour", "eight");
		EventSettings s = EventSettings.fromMessage(settings);
		assertEquals(1, s.discord.size());
		assertEquals(20, s.digestHour);
		assertTrue(RelayContract.shared("nope").isEmpty());
		assertEquals(EasterEggs.Settings.OFF.on, EasterEggs.Settings.of("on").on);
	}

	@Test
	public void negativeAndHugeItemAmountsAreDroppedOrClamped()
	{
		Map<String, Object> a = new HashMap<>();
		a.put("id", 1);
		a.put("quantity", -3);
		Map<String, Object> b = new HashMap<>();
		b.put("id", 2);
		b.put("quantity", 9e18);
		Map<String, Object> c = new HashMap<>();
		c.put("id", -1);
		c.put("quantity", 1);
		Map<Integer, Integer> items = RelayContract.items(Arrays.asList(a, b, c));
		assertEquals(1, items.size());
		assertEquals(Integer.MAX_VALUE, (int) items.get(2));
	}

	// ---- Every fixture ----

	@Test
	public void everyGimMessageIsAcceptedUnderItsName()
	{
		for (String name : FROM_GIM)
		{
			Map<String, Object> f = fixture(name);
			assertEquals(name, RelayContract.NAMESPACE, f.get("namespace"));
			assertTrue(name, RelayContract.accepts((String) f.get("namespace"), data(name)));
		}
		assertEquals(RelayContract.EVENT, fixture("event-drop").get("name"));
		assertEquals(RelayContract.CAPTURE, fixture("capture").get("name"));
		assertEquals(RelayContract.SHOT_GRAVE, data("capture").get("key"));
		assertEquals(RelayContract.SHOT_GRAVE, data("release").get("key"));
	}

	@Test
	public void aDropRebuildsGimsEventWithItsItemsAndPrices()
	{
		Map<String, Object> data = data("event-drop");
		GroupEvent e = RelayContract.event(data);
		assertEquals(GroupEvent.Type.DROP, e.type);
		assertEquals("Alice", e.member);
		assertEquals("Abyssal demon", e.text);
		assertEquals(120, e.number);
		assertEquals(1767225600000L, e.at);
		Map<Integer, Integer> items = new HashMap<>();
		items.put(526, 2);
		items.put(4151, 1);
		assertEquals(items, e.items);
		assertTrue(e.isValid());
		assertEquals(Webhook.DROPS, RelayContract.channel(data));
		assertEquals(Webhook.of(e.type), RelayContract.channel(data));

		RelayItems lookup = new RelayItems();
		RelayContract.learnItems(data, lookup);
		assertEquals("Abyssal whip", lookup.name(4151));
		assertEquals(1_500_000, lookup.price(4151));
		assertEquals("item 1", lookup.name(1));
		assertTrue(RelayContract.bool(data.get("post")));
		assertEquals(RelayContract.SHOT_FRAME, data.get("screenshot"));
	}

	@Test
	public void aDeathReadsAndLearnsWhatWasCarried()
	{
		Map<String, Object> spade = new HashMap<>();
		spade.put("id", 952);
		spade.put("quantity", 1);
		spade.put("name", "Spade");
		spade.put("price", 3);
		Map<String, Object> event = new HashMap<>();
		event.put("type", "DEATH_VALUE");
		event.put("member", "Alice");
		event.put("carried", Arrays.asList(spade, "not an item"));
		Map<String, Object> data = new HashMap<>();
		data.put("event", event);

		GroupEvent e = RelayContract.event(data);
		assertNotNull(e);
		assertEquals(Collections.singletonMap(952, 1), e.carried);
		assertTrue("lost stays separate", e.items.isEmpty());
		assertEquals("a copy keeps it", e.carried, e.withMember("Bob").carried);
		RelayItems lookup = new RelayItems();
		RelayContract.learnItems(data, lookup);
		assertEquals("Spade", lookup.name(952));

		event.remove("carried");
		assertTrue("an older GIM sends none", RelayContract.event(data).carried.isEmpty());
		event.put("carried", "lots");
		assertTrue("a wrong type reads as none", RelayContract.event(data).carried.isEmpty());
	}

	@Test
	public void aStorageSummaryAttachesWithWhatWasTaken()
	{
		Map<String, Object> data = data("event-storage-attach");
		GroupEvent e = RelayContract.event(data);
		assertEquals(GroupEvent.Type.STORAGE_SUMMARY, e.type);
		assertEquals(1, (int) e.taken.get(4151));
		assertEquals(2, (int) e.items.get(526));
		assertTrue(RelayContract.bool(data.get("attach")));
		assertFalse(RelayContract.bool(data.get("post")));
	}

	@Test
	public void aLevelUpForTheDigestKeepsItsPreviousLevel()
	{
		Map<String, Object> data = data("event-level-digest");
		GroupEvent e = RelayContract.event(data);
		assertNotNull(e);
		assertEquals(GroupEvent.Type.LEVEL_UP, e.type);
		assertTrue(RelayContract.bool(data.get("digest")));
		assertEquals(67, e.number);
		assertEquals(66, e.previous);
		assertEquals("Attack", e.text);
		assertTrue(e.isValid());
	}

	@Test
	public void theGravestoneUsesTheHeldFrame()
	{
		Map<String, Object> data = data("event-gravestone");
		GroupEvent e = RelayContract.event(data);
		assertEquals(GroupEvent.Type.GRAVESTONE_EXPIRING, e.type);
		assertEquals(302, e.world);
		assertEquals("Lumbridge", e.location);
		assertEquals(RelayContract.SHOT_GRAVE, data.get("screenshot"));
		assertEquals(Webhook.DEATHS, RelayContract.channel(data));
	}

	@Test
	public void settingsCarryKindsDigestThresholdsEggsAndTheSharedWebhooks()
	{
		Map<String, Object> data = data("settings");
		EventSettings s = EventSettings.fromMessage(data);
		assertTrue(s.discord.contains(GroupEvent.Type.DROP));
		assertTrue(s.discord.contains(GroupEvent.Type.LEVEL_UP));
		assertTrue(s.discord.contains(GroupEvent.Type.GRAVESTONE_EXPIRING));
		assertEquals(3, s.discord.size());
		assertEquals(2, s.digest.size());
		assertTrue(s.digests(GroupEvent.Type.DROP));
		assertFalse(s.digests(GroupEvent.Type.DEATH));
		assertEquals(20, s.digestHour);
		assertEquals(100_000, s.dropMin);
		assertEquals(50_000, s.storageMin);

		EasterEggs.Settings eggs = EasterEggs.Settings.of(data.get("easterEggs"));
		assertTrue(eggs.on);
		assertEquals(1_000_000, eggs.legendAt);

		Map<Webhook, Webhooks.Setting> shared = RelayContract.shared(data.get("shared"));
		assertEquals(7, shared.size());
		assertEquals(DiscordPosterName.CUSTOM, shared.get(Webhook.DEATHS).mode);
		assertEquals("Grim", shared.get(Webhook.DEATHS).name);

		// A member with no webhooks of their own posts on the leader's, under the leader's poster choices.
		Webhooks w = new Webhooks(new EnumMap<>(Webhook.class)).withGroup(shared);
		assertEquals("https://discord.com/api/webhooks/111/maintoken", w.url(Webhook.DEATHS));
		assertEquals("Grim", w.name(Webhook.DEATHS));
		assertTrue(w.fromGroup(Webhook.DEATHS));
	}

	@Test
	public void aMembersOwnWebhookWinsOverTheSharedOne()
	{
		Map<Webhook, Webhooks.Setting> own = new EnumMap<>(Webhook.class);
		own.put(Webhook.MAIN, new Webhooks.Setting("https://discord.com/api/webhooks/999/mine",
			DiscordPosterName.WEBHOOK, ""));
		Webhooks w = new Webhooks(own).withGroup(RelayContract.shared(data("settings").get("shared")));
		assertEquals("https://discord.com/api/webhooks/999/mine", w.url(Webhook.MAIN));
		assertEquals("Main falls back to the member's own", "https://discord.com/api/webhooks/999/mine",
			w.url(Webhook.DROPS));
		assertFalse(w.fromGroup(Webhook.DROPS));
	}

	@Test
	public void theBoardMessageSaysWhoKeepsItAndItsLines()
	{
		Map<String, Object> data = data("board");
		assertTrue(RelayContract.bool(data.get("keep")));
		assertTrue(RelayContract.bool(data.get("settled")));
		assertEquals(2, RelayContract.string(data.get("lines")).split("\n").length);
		assertEquals(Webhook.ONLINE, RelayContract.channel(data));
	}

	@Test
	public void legacyHoldsGimsSavedBoardAsText()
	{
		Map<String, Object> data = data("legacy");
		assertTrue(RelayContract.string(data.get("statusBoard")).startsWith("w111\t"));
		assertEquals("a null file reads as nothing", "", RelayContract.string(data.get("levelStreaks")));
	}

	@Test
	public void readyHasTheFixturesShape()
	{
		Map<String, Object> expected = data("ready");
		Map<Webhook, Webhooks.Setting> own = new EnumMap<>(Webhook.class);
		own.put(Webhook.MAIN, new Webhooks.Setting("https://discord.com/api/webhooks/111/maintoken",
			DiscordPosterName.GIM_UTILITIES, ""));
		own.put(Webhook.ONLINE, new Webhooks.Setting("https://discord.com/api/webhooks/333/onlinetoken",
			DiscordPosterName.CUSTOM, "Lumbridge Guide"));
		own.put(Webhook.DROPS, new Webhooks.Setting("", DiscordPosterName.WEBHOOK, ""));
		Map<String, Object> ready = RelayContract.ready("1.0.0", true, own);
		// Through JSON, as the fixture was, so numbers compare as the same type.
		JsonObject actual = PARSER.parse(GSON.toJson(ready)).getAsJsonObject();
		JsonObject wanted = PARSER.parse(GSON.toJson(expected)).getAsJsonObject();
		assertEquals(wanted.keySet(), actual.keySet());
		assertEquals(wanted.get("channels"), actual.get("channels"));
		assertEquals(wanted.get("source"), actual.get("source"));
		assertEquals(wanted.get("enabled"), actual.get("enabled"));
		assertEquals(1, actual.get("v").getAsInt());
	}

	// ---- Any plugin's plain post ----

	@Test
	public void aPlainEventFromAnyPluginIsAnEmbed()
	{
		Map<String, Object> data = new HashMap<>(data("event-drop"));
		data.remove("event");
		assertNull(RelayContract.event(data));
		String json = RelayContract.plainPayload(GSON, data, DiscordStyle.EMBED, "<@&1>", "Party Pete");
		JsonObject o = PARSER.parse(json).getAsJsonObject();
		assertEquals("Party Pete", o.get("username").getAsString());
		JsonObject embed = o.getAsJsonArray("embeds").get(0).getAsJsonObject();
		assertEquals("Valuable drop", embed.get("title").getAsString());
		assertTrue(embed.get("description").getAsString().startsWith("Abyssal demon dropped"));
		assertEquals("Items", embed.getAsJsonArray("fields").get(0).getAsJsonObject().get("name").getAsString());
		assertFalse("mention false: no ping", o.has("content"));
		assertEquals(0, o.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size());
	}

	@Test
	public void aPlainPostPingsOnlyWhenTheSenderSaysItIsBig()
	{
		Map<String, Object> data = new HashMap<>();
		data.put("title", "Pet!");
		data.put("mention", true);
		String json = RelayContract.plainPayload(GSON, data, DiscordStyle.EMBED, "<@&1>", null);
		JsonObject o = PARSER.parse(json).getAsJsonObject();
		assertEquals("<@&1>", o.get("content").getAsString());
		assertFalse(o.has("username"));
		assertNull("nothing to say", RelayContract.plainPayload(GSON, new HashMap<>(), DiscordStyle.EMBED, "", null));
	}

	@Test
	public void aPlainPostIsClippedToDiscordsLimits()
	{
		StringBuilder big = new StringBuilder();
		for (int i = 0; i < 5000; i++)
		{
			big.append('x');
		}
		Map<String, Object> data = new HashMap<>();
		data.put("title", big.toString());
		data.put("text", big.toString());
		JsonObject embed = PARSER.parse(RelayContract.plainPayload(GSON, data, DiscordStyle.EMBED, "", null))
			.getAsJsonObject().getAsJsonArray("embeds").get(0).getAsJsonObject();
		assertEquals(256, embed.get("title").getAsString().length());
		assertEquals(4096, embed.get("description").getAsString().length());
	}
}
