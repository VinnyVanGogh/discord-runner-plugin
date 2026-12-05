package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Named connections (RUNELITE-604): the old fixed webhooks become default connections without loss, any number can
 * be added, renamed, copied and removed, and an event goes to every enabled connection subscribed to it.
 */
public class ConnectionsTest
{
	private static final String MAIN_URL = "https://discord.com/api/webhooks/1/main-token";
	private static final String DROPS_URL = "https://discord.com/api/webhooks/2/drops-token";
	private static final String EXTRA_URL = "https://discord.com/api/webhooks/3/extra-token";
	private final Gson gson = new Gson();

	private static Webhooks legacy(Map<Webhook, Webhooks.Setting> settings)
	{
		return new Webhooks(settings);
	}

	/** The seven blank connections an earlier version saved on first run; no longer made, kept as a routing fixture. */
	private static Connections defaults()
	{
		List<Connection> out = new ArrayList<>();
		for (Webhook hook : Webhook.values())
		{
			out.add(new Connection(Connections.idOf(hook), hook.defaultName, "", DiscordPosterName.WEBHOOK,
				hook.defaultName, true, Connections.defaultKeys(hook)));
		}
		return new Connections(out);
	}

	private static Connections fresh()
	{
		return Connections.fromLegacy(legacy(new EnumMap<>(Webhook.class)));
	}

	private static Set<String> keys(String... keys)
	{
		return new HashSet<>(Arrays.asList(keys));
	}

	private static List<String> urls(List<Connections.Target> targets)
	{
		List<String> out = new ArrayList<>();
		for (Connections.Target t : targets)
		{
			out.add(t.url);
		}
		return out;
	}

	// ---- Adversarial first ----

	@Test
	public void disabledConnectionGetsNothing()
	{
		Connections c = defaults();
		c = c.replace(c.find("drops").withUrl(DROPS_URL).withEnabled(false));
		assertTrue(c.targets("DROP").isEmpty());
		assertTrue(c.targetsForChannel(Webhook.DROPS).isEmpty());
	}

	@Test
	public void noUrlAnywhereMeansNoPost()
	{
		assertTrue(defaults().targets("DROP").isEmpty());
		assertTrue(defaults().targets(Connections.DIGEST).isEmpty());
	}

	@Test
	public void aBadLinkNeverPostsAndNeverFallsBackToItself()
	{
		Connections c = defaults();
		c = c.replace(c.find("drops").withUrl("https://example.com/hook"));
		assertTrue(c.targets("DROP").isEmpty());
	}

	@Test
	public void aDisabledMainDoesNotLendItsUrl()
	{
		Connections c = defaults();
		c = c.replace(c.find("main").withUrl(MAIN_URL).withEnabled(false));
		assertTrue("drops would borrow a webhook the player turned off", c.targets("DROP").isEmpty());
	}

	@Test
	public void anEventNobodySubscribedToGoesNowhere()
	{
		Connections c = defaults();
		c = c.replace(c.find("main").withUrl(MAIN_URL));
		c = c.replace(c.find("progress").withEvents(keys()));
		assertTrue(c.targets("LEVEL_UP").isEmpty());
	}

	@Test
	public void badSavedTextIsNotAConnectionList()
	{
		assertNull(Connections.parse(gson, null));
		assertNull(Connections.parse(gson, ""));
		assertNull(Connections.parse(gson, "{not json"));
		assertNull(Connections.parse(gson, "{\"a\":1}"));
	}

	// ---- Migration ----

	@Test
	public void freshInstallGetsNoConnections()
	{
		assertEquals(0, fresh().all().size());
		assertTrue(fresh().targets("DROP").isEmpty());
		// Only blank URLs (spaces, nothing) are still "not set".
		Map<Webhook, Webhooks.Setting> blank = new EnumMap<>(Webhook.class);
		blank.put(Webhook.MAIN, new Webhooks.Setting("   ", DiscordPosterName.CUSTOM, "Herald"));
		assertEquals(0, Connections.fromLegacy(legacy(blank)).all().size());
	}

	@Test
	public void onlyWebhooksWithAUrlBecomeConnections()
	{
		Map<Webhook, Webhooks.Setting> old = new EnumMap<>(Webhook.class);
		old.put(Webhook.DROPS, new Webhooks.Setting(DROPS_URL, DiscordPosterName.WEBHOOK, ""));
		Connections c = Connections.fromLegacy(legacy(old));
		assertEquals(1, c.all().size());
		assertEquals("Party Pete", c.find("drops").name());
		assertNull(c.find("main"));
	}

	@Test
	public void mainTakesTheEventsOfWebhooksThatHadNoUrlSoNothingIsLost()
	{
		Map<Webhook, Webhooks.Setting> old = new EnumMap<>(Webhook.class);
		old.put(Webhook.MAIN, new Webhooks.Setting(MAIN_URL, DiscordPosterName.WEBHOOK, ""));
		old.put(Webhook.DROPS, new Webhooks.Setting(DROPS_URL, DiscordPosterName.WEBHOOK, ""));
		Connections c = Connections.fromLegacy(legacy(old));
		assertEquals(2, c.all().size());
		assertEquals("progress used to land on Main", Arrays.asList(MAIN_URL), urls(c.targets("LEVEL_UP")));
		assertEquals(Arrays.asList(MAIN_URL), urls(c.targets(Connections.DIGEST)));
		assertEquals("drops keeps its own webhook only", Arrays.asList(DROPS_URL), urls(c.targets("DROP")));
	}

	@Test
	public void blankDefaultsAreDroppedButFilledInOrRenamedOnesStay()
	{
		Connections c = defaults();
		assertEquals(0, c.withoutUntouchedDefaults().all().size());
		c = c.replace(c.find("drops").withUrl(DROPS_URL));
		c = c.replace(c.find("main").withName("Herald"));
		c = c.add("Mine");
		Connections kept = c.withoutUntouchedDefaults();
		assertEquals(Arrays.asList("main", "drops"), idsOf(kept.all().subList(0, 2)));
		assertEquals("only the blank, unrenamed defaults went; Mine is not a default", 3, kept.all().size());
		assertNull(kept.find("online"));
		assertNull(kept.find("progress"));
		assertTrue("unchanged returns the same snapshot", kept == kept.withoutUntouchedDefaults());
	}

	/**
	 * RUNELITE-621: #8 copied the player's old per-webhook poster settings into the seven blank defaults, so a player
	 * who had picked "Default name" or "Custom" there kept all seven after the first prune, which wanted every field
	 * pristine. The poster, custom name, switch and events do not make a blank default the player's.
	 */
	@Test
	public void blankDefaultsWithCarriedOverPosterSettingsAreDropped()
	{
		Connections c = defaults();
		c = c.replace(c.find("main").withPoster(DiscordPosterName.GIM_UTILITIES, "Town Crier"));
		c = c.replace(c.find("online").withPoster(DiscordPosterName.CUSTOM, "Hopper Bot"));
		c = c.replace(c.find("deaths").withEnabled(false));
		c = c.replace(c.find("storage").withEvents(keys()));
		assertEquals(0, c.withoutUntouchedDefaults().all().size());
	}

	/** The exact JSON #8 saved on first run (Gson over the list), read back as the engine does at startup. */
	@Test
	public void aConfigSavedByTheFirstVersionLoadsWithNoConnections()
	{
		Connections written = Connections.parse(gson, defaults().toJson(gson));
		assertEquals(7, written.all().size());
		Connections loaded = written.withoutUntouchedDefaults();
		assertEquals(0, loaded.all().size());
		Connections again = Connections.parse(gson, loaded.toJson(gson));
		assertEquals("saved empty list stays empty after a restart", 0, again.withoutUntouchedDefaults().all().size());
	}

	private static List<String> idsOf(List<Connection> list)
	{
		List<String> out = new ArrayList<>();
		for (Connection c : list)
		{
			out.add(c.id());
		}
		return out;
	}

	@Test
	public void everyEventKindIsRoutedByExactlyOneDefault()
	{
		for (String key : Connections.allKeys())
		{
			int n = 0;
			for (Connection c : defaults().all())
			{
				n += c.events().contains(key) ? 1 : 0;
			}
			assertEquals(key, 1, n);
		}
	}

	@Test
	public void oldSettingsBecomeConnectionsWithoutLoss()
	{
		Map<Webhook, Webhooks.Setting> old = new EnumMap<>(Webhook.class);
		old.put(Webhook.MAIN, new Webhooks.Setting(MAIN_URL, DiscordPosterName.CUSTOM, "Herald"));
		old.put(Webhook.DROPS, new Webhooks.Setting(DROPS_URL, DiscordPosterName.GIM_UTILITIES, ""));
		Connections c = Connections.fromLegacy(legacy(old));

		assertEquals(MAIN_URL, c.find("main").url());
		assertEquals("Herald", c.find("main").username());
		assertEquals(DROPS_URL, c.find("drops").url());
		assertEquals("Party Pete", c.find("drops").username());
		assertNull("no URL, no connection", c.find("progress"));
		// A category left empty still lands on Main's webhook, as before.
		assertEquals(Arrays.asList(MAIN_URL), urls(c.targets("LEVEL_UP")));
		assertEquals(Arrays.asList(DROPS_URL), urls(c.targets("DROP")));
		// The old three-value shape is still readable for the contract's ready message.
		Map<Webhook, Webhooks.Setting> back = c.legacySettings();
		assertEquals(MAIN_URL, back.get(Webhook.MAIN).url);
		assertEquals(DiscordPosterName.CUSTOM, back.get(Webhook.MAIN).mode);
		assertEquals("Herald", back.get(Webhook.MAIN).name);
	}

	@Test
	public void savedConnectionsRoundTripAndAreNeverRebuilt()
	{
		Connections c = defaults().add("Mine");
		c = c.replace(c.find("main").withUrl(MAIN_URL));
		Connections again = Connections.parse(gson, c.toJson(gson));
		assertNotNull(again);
		assertEquals(c.toJson(gson), again.toJson(gson));
		// A list the player emptied is a saved list: parse returns it, so the defaults are not made again.
		Connections none = Connections.parse(gson, "[]");
		assertNotNull(none);
		assertTrue(none.all().isEmpty());
	}

	@Test
	public void parseDropsDuplicateAndBlankIdsAndFillsMissingFields()
	{
		Connections c = Connections.parse(gson, "[{\"id\":\"a\",\"name\":\"A\"},{\"id\":\"a\",\"name\":\"B\"},"
			+ "{\"name\":\"no id\"},{\"id\":\"\",\"name\":\"blank\"}]");
		assertNotNull(c);
		assertEquals(1, c.all().size());
		assertEquals("", c.find("a").url());
		assertEquals(DiscordPosterName.WEBHOOK, c.find("a").poster());
		assertTrue(c.find("a").events().isEmpty());
	}

	// ---- Add / rename / duplicate / remove ----

	@Test
	public void addGivesAFreshNamedConnectionAndKeepsCount()
	{
		Connections c = defaults();
		for (int i = 0; i < 20; i++)
		{
			c = c.add("");
		}
		assertEquals(27, c.all().size());
		Set<String> ids = new HashSet<>();
		Set<String> names = new HashSet<>();
		for (Connection x : c.all())
		{
			assertTrue("unique id " + x.id(), ids.add(x.id()));
			assertTrue("unique name " + x.name(), names.add(x.name().toLowerCase()));
		}
	}

	@Test
	public void renameKeepsTheConnectionAndRefusesABlankName()
	{
		Connections c = defaults().add("Raids");
		String id = c.all().get(c.all().size() - 1).id();
		Connections renamed = c.rename(id, "  Raid   channel ");
		assertEquals("Raid channel", renamed.find(id).name());
		assertEquals(c.all().size(), renamed.all().size());
		assertEquals("blank name is refused", "Raids", c.rename(id, "   ").find(id).name());
		assertEquals(Connection.NAME_MAX, c.rename(id, new String(new char[200]).replace('\0', 'x')).find(id)
			.name().length());
	}

	@Test
	public void duplicateCopiesEverythingUnderAFreshIdAndName()
	{
		Connections c = defaults();
		c = c.replace(c.find("drops").withUrl(DROPS_URL));
		Connections two = c.duplicate("drops");
		assertEquals(8, two.all().size());
		Connection copy = two.all().get(3);
		assertEquals("Party Pete (copy)", copy.name());
		assertFalse("drops".equals(copy.id()));
		assertEquals(DROPS_URL, copy.url());
		assertEquals(c.find("drops").events(), copy.events());
		assertEquals("a second duplicate gets its own name", "Party Pete (copy) (copy)",
			two.duplicate(copy.id()).all().get(4).name());
	}

	@Test
	public void removeDropsOnlyThatConnection()
	{
		Connections c = defaults();
		Connections less = c.remove("drops");
		assertEquals(6, less.all().size());
		assertNull(less.find("drops"));
		assertNotNull(less.find("main"));
		assertEquals("removing an unknown id changes nothing", 7, c.remove("nope").all().size());
	}

	@Test
	public void unlimitedMeansPastAHundredStillWorksUpToTheGuard()
	{
		Connections c = Connections.empty();
		for (int i = 0; i < Connections.MAX + 10; i++)
		{
			c = c.add("n" + i);
		}
		assertEquals(Connections.MAX, c.all().size());
	}

	// ---- Routing ----

	@Test
	public void oneEventGoesToEveryEnabledSubscriber()
	{
		Connections c = defaults();
		c = c.replace(c.find("drops").withUrl(DROPS_URL));
		c = c.add("Mirror");
		Connection mirror = c.all().get(c.all().size() - 1);
		c = c.replace(mirror.withUrl(EXTRA_URL).withEvents(keys("DROP", "PET")));

		assertEquals(Arrays.asList(DROPS_URL, EXTRA_URL), urls(c.targets("DROP")));
		assertEquals("only the mirror carries nothing else", Arrays.asList(EXTRA_URL), urls(c.targets("PET")).subList(1,
			2));
		c = c.replace(c.find(mirror.id()).withEnabled(false));
		assertEquals(Arrays.asList(DROPS_URL), urls(c.targets("DROP")));
	}

	@Test
	public void eachTargetKeepsItsOwnPosterName()
	{
		Connections c = defaults();
		c = c.replace(c.find("drops").withUrl(DROPS_URL).withPoster(DiscordPosterName.GIM_UTILITIES, ""));
		c = c.add("Mirror");
		Connection mirror = c.all().get(c.all().size() - 1);
		c = c.replace(mirror.withUrl(EXTRA_URL).withEvents(keys("DROP")).withPoster(DiscordPosterName.CUSTOM,
			"The Mirror"));
		List<Connections.Target> to = c.targets("DROP");
		assertEquals("Party Pete", to.get(0).username);
		assertEquals("The Mirror", to.get(1).username);
	}

	@Test
	public void aRenamedDefaultKeepsItsDefaultNamePoster()
	{
		Connections c = defaults().rename("drops", "Loot shouts");
		c = c.replace(c.find("drops").withUrl(DROPS_URL).withPoster(DiscordPosterName.GIM_UTILITIES, ""));
		assertEquals("Loot shouts", c.targets("DROP").get(0).username);
	}

	@Test
	public void aRefusedPosterNameSendsNoneRatherThanFailing()
	{
		Connections c = defaults().rename("drops", "Discord Drops");
		c = c.replace(c.find("drops").withUrl(DROPS_URL).withPoster(DiscordPosterName.GIM_UTILITIES, ""));
		assertNull(c.targets("DROP").get(0).username);
	}

	@Test
	public void theGroupLeadersSharedWebhookFillsAnEmptyDefaultOnly()
	{
		Connections c = defaults();
		c = c.replace(c.find("drops").withUrl(DROPS_URL));
		Map<Webhook, Webhooks.Setting> shared = new EnumMap<>(Webhook.class);
		shared.put(Webhook.DROPS, new Webhooks.Setting(EXTRA_URL, DiscordPosterName.WEBHOOK, ""));
		shared.put(Webhook.PROGRESS, new Webhooks.Setting(EXTRA_URL, DiscordPosterName.WEBHOOK, ""));
		Connections merged = c.withGroup(shared);
		assertEquals("a member's own webhook wins", Arrays.asList(DROPS_URL), urls(merged.targets("DROP")));
		assertEquals(Arrays.asList(EXTRA_URL), urls(merged.targets("LEVEL_UP")));
		assertEquals("unchanged without a share", c, c.withGroup(new HashMap<>()));
	}

	@Test
	public void aSharedWebhookPostsEvenWithNoSavedConnectionAndIsNeverSaved()
	{
		Connections none = fresh();
		Map<Webhook, Webhooks.Setting> shared = new EnumMap<>(Webhook.class);
		shared.put(Webhook.DROPS, new Webhooks.Setting(EXTRA_URL, DiscordPosterName.GIM_UTILITIES, ""));
		Connections merged = none.withGroup(shared);
		assertEquals(Arrays.asList(EXTRA_URL), urls(merged.targets("DROP")));
		assertEquals("Party Pete", merged.targets("DROP").get(0).username);
		assertEquals("the saved list is untouched", 0, none.all().size());
	}

	@Test
	public void plainPostsRouteByChannel()
	{
		Connections c = defaults();
		c = c.replace(c.find("main").withUrl(MAIN_URL));
		assertEquals(Arrays.asList(MAIN_URL), urls(c.targetsForChannel(Webhook.MAIN)));
		assertEquals("empty Drops falls to Main", Arrays.asList(MAIN_URL), urls(c.targetsForChannel(Webhook.DROPS)));
		c = c.replace(c.find("drops").withUrl(DROPS_URL));
		assertEquals(Arrays.asList(DROPS_URL), urls(c.targetsForChannel(Webhook.DROPS)));
	}

	// ---- A GIM-style PluginMessage still posts ----

	@Test
	public void aGimEventMessageRoutesToTheDropsConnection() throws IOException
	{
		Map<String, Object> data;
		try (InputStream in = getClass().getResourceAsStream("/contracts/discord-runner-v1/event-drop.json"))
		{
			JsonObject fixture = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
			data = RelayContract.map(gson.fromJson(fixture.get("data"), Map.class));
		}
		assertTrue(RelayContract.accepts(RelayContract.NAMESPACE, data));
		GroupEvent event = RelayContract.event(data);
		assertNotNull(event);
		assertTrue(RelayContract.bool(data.get("post")));

		Connections c = defaults();
		c = c.replace(c.find("main").withUrl(MAIN_URL));
		c = c.replace(c.find("drops").withUrl(DROPS_URL).withPoster(DiscordPosterName.GIM_UTILITIES, ""));
		List<Connections.Target> to = c.targets(event.type.name());
		assertEquals(Arrays.asList(DROPS_URL), urls(to));
		assertEquals("Party Pete", to.get(0).username);
		// Its plain-post channel field names a channel too.
		assertEquals(Webhook.DROPS, RelayContract.channel(data));
		assertEquals(Arrays.asList(DROPS_URL), urls(c.targetsForChannel(RelayContract.channel(data))));
	}

	// ---- The panel's field check ----

	@Test
	public void panelRefusesWhatWouldNeverPost()
	{
		assertNotNull(ConnectionsPanel.check("  ", MAIN_URL, ""));
		assertNotNull(ConnectionsPanel.check("A", "https://example.com/x", ""));
		assertNotNull(ConnectionsPanel.check("A", MAIN_URL, "Discord"));
		assertNull(ConnectionsPanel.check("A", MAIN_URL, "Fine"));
		assertNull("an empty URL is the 'use Town Crier's' choice", ConnectionsPanel.check("A", "", ""));
	}

	@Test
	public void everyEventKeyHasAReadableLabel()
	{
		for (String key : Connections.allKeys())
		{
			String label = ConnectionsPanel.label(key);
			assertFalse(key, label.isEmpty() || label.contains("_") || label.equals(label.toUpperCase()));
		}
	}
}
