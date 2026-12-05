package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * RUNELITE-621: connections are shared without their webhook links. An export holds a one-way hash of each URL; an
 * import keeps a URL only where a hash matches one the player already has, else the connection comes in blank, off
 * and marked "needs webhook".
 */
public class ConnectionShareTest
{
	private static final String URL_A = "https://discord.com/api/webhooks/111111111111/AAAA-secret-token_a";
	private static final String URL_B = "https://discord.com/api/webhooks/222222222222/BBBB-secret-token_b";
	private final Gson gson = new Gson();

	private static Set<String> keys(String... keys)
	{
		return new LinkedHashSet<>(Arrays.asList(keys));
	}

	private static Connections mine()
	{
		return new Connections(Arrays.asList(
			new Connection("c1", "Drops", URL_A, DiscordPosterName.CUSTOM, "Pete", true, keys("DROP", "PET")),
			new Connection("c2", "Deaths", URL_B, DiscordPosterName.WEBHOOK, "", false, keys("DEATH")),
			new Connection("c3", "No link", "", DiscordPosterName.WEBHOOK, "", true, keys("OTHER"))));
	}

	// ---- Export ----

	@Test
	public void exportHasNoUrlNorAnyPartOfIt()
	{
		String text = ConnectionShare.export(gson, mine());
		for (String url : Arrays.asList(URL_A, URL_B))
		{
			assertFalse("no URL", text.contains(url));
			assertFalse("no scheme", text.contains("https://"));
			assertFalse("no host", text.contains("discord.com"));
			assertFalse("no id", text.contains(url.split("/")[5]));
			assertFalse("no token", text.contains(url.split("/")[6]));
		}
		assertTrue("the hash is there", text.contains(ConnectionShare.hash(URL_A)));
		assertTrue(text.contains(ConnectionShare.hash(URL_B)));
	}

	@Test
	public void exportCarriesNameEventsPosterAndSwitchPerConnection()
	{
		String text = ConnectionShare.export(gson, mine());
		assertTrue(text.contains("\"Drops\""));
		assertTrue(text.contains("\"PET\""));
		assertTrue(text.contains("\"CUSTOM\""));
		assertTrue(text.contains("\"enabled\": false"));
		assertEquals("a connection with no URL has no hash", 2, text.split("webhookSha256", -1).length - 1);
	}

	@Test
	public void hashIsStableSha256OfTheCleanedUrl()
	{
		assertEquals(64, ConnectionShare.hash(URL_A).length());
		assertEquals(ConnectionShare.hash(URL_A), ConnectionShare.hash("  " + URL_A + "\n"));
		assertFalse(ConnectionShare.hash(URL_A).equals(ConnectionShare.hash(URL_B)));
		assertEquals("", ConnectionShare.hash(""));
		assertEquals("", ConnectionShare.hash(null));
		assertEquals("the SHA-256 test vector for abc", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
			ConnectionShare.hash("abc"));
	}

	// ---- Import ----

	@Test
	public void importWithAMatchingHashKeepsThatUrl()
	{
		String shared = ConnectionShare.export(gson, mine());
		// A second player who has the same webhook under another name, and nothing else.
		Connections theirs = new Connections(Arrays.asList(
			new Connection("x1", "Loot channel", URL_A, DiscordPosterName.WEBHOOK, "", true, keys())));
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, theirs, shared);
		assertTrue(r.error, r.ok());
		Connection drops = byName(r.connections, "Drops");
		assertNotNull(drops);
		assertEquals("the matching hash gets the URL they already have", URL_A, drops.url());
		assertTrue(drops.enabled());
		assertFalse(drops.needsWebhook());
		assertEquals(keys("DROP", "PET"), drops.events());
		assertEquals(DiscordPosterName.CUSTOM, drops.poster());
		assertEquals("Pete", drops.customName());
	}

	@Test
	public void importWithAnUnknownHashComesInBlankAndDisabled()
	{
		String shared = ConnectionShare.export(gson, mine());
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, Connections.empty(), shared);
		assertTrue(r.error, r.ok());
		assertEquals(3, r.connections.all().size());
		for (String name : Arrays.asList("Drops", "Deaths", "No link"))
		{
			Connection c = byName(r.connections, name);
			assertNotNull(name, c);
			assertEquals(name, "", c.url());
			assertFalse(name + " stays off until a URL is pasted", c.enabled());
			assertTrue(name + " is marked needs webhook", c.needsWebhook());
			assertTrue(c.waiting());
		}
		assertEquals(3, r.needWebhook);
		assertEquals(3, r.added);
		assertTrue(r.summary(), r.summary().contains("need a webhook"));
	}

	@Test
	public void aConnectionThatNeedsAWebhookNeverPostsEvenIfSwitchedOnOrMainIsBlank()
	{
		Connections imported = ConnectionShare.importFrom(gson, Connections.empty(),
			ConnectionShare.export(gson, mine())).connections;
		Connection drops = byName(imported, "Drops");
		Connections forced = imported.replace(drops.withEnabled(true));
		assertTrue("nothing to post to", forced.targets("DROP").isEmpty());
		// With a Main webhook present the blank import must still not borrow it.
		Connections withMain = new Connections(Arrays.asList(
			new Connection("main", "Town Crier", URL_B, DiscordPosterName.WEBHOOK, "", true, keys("OTHER"))));
		Connections both = ConnectionShare.importFrom(gson, withMain, ConnectionShare.export(gson, mine())).connections;
		Connection waiting = byName(both, "Drops");
		both = both.replace(waiting.withEnabled(true));
		assertTrue("a waiting connection does not fall back to Main", both.targets("DROP").isEmpty());
	}

	@Test
	public void pastingAUrlClearsTheNeedsWebhookMark()
	{
		Connections imported = ConnectionShare.importFrom(gson, Connections.empty(),
			ConnectionShare.export(gson, mine())).connections;
		Connection drops = byName(imported, "Drops");
		Connection filled = drops.withUrl(URL_A).withEnabled(true);
		assertFalse(filled.needsWebhook());
		Connections next = imported.replace(filled);
		assertEquals(1, next.targets("DROP").size());
	}

	@Test
	public void importUpdatesByNameKeepingIdAndOwnUrl()
	{
		Connections existing = new Connections(Arrays.asList(
			new Connection("keep-me", "drops", URL_B, DiscordPosterName.WEBHOOK, "", true, keys("LEVEL_UP"))));
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, existing, ConnectionShare.export(gson, mine()));
		assertTrue(r.error, r.ok());
		Connection drops = r.connections.find("keep-me");
		assertNotNull("matched by name, case-insensitively, id kept", drops);
		assertEquals("never loses a webhook the player has", URL_B, drops.url());
		assertEquals(keys("DROP", "PET"), drops.events());
		assertEquals(DiscordPosterName.CUSTOM, drops.poster());
		assertEquals(1, r.updated);
		assertEquals("Deaths and No link are new", 2, r.added);
		assertEquals(3, r.connections.all().size());
	}

	@Test
	public void importingTheSameTextTwiceDoesNotDuplicate()
	{
		String shared = ConnectionShare.export(gson, mine());
		Connections once = ConnectionShare.importFrom(gson, Connections.empty(), shared).connections;
		ConnectionShare.Result twice = ConnectionShare.importFrom(gson, once, shared);
		assertEquals(3, twice.connections.all().size());
		assertEquals(3, twice.updated);
		assertEquals(0, twice.added);
	}

	@Test
	public void aRoundTripOnTheSamePlayerKeepsEveryUrl()
	{
		Connections back = ConnectionShare.importFrom(gson, mine(), ConnectionShare.export(gson, mine())).connections;
		assertEquals(URL_A, back.find("c1").url());
		assertEquals(URL_B, back.find("c2").url());
		assertEquals(3, back.all().size());
		assertFalse("c2 was off and stays off", back.find("c2").enabled());
		assertTrue("a blank connection of their own is not switched off by its blank twin", back.find("c3").enabled());
		assertFalse(back.find("c3").needsWebhook());
	}

	// ---- Malformed and hostile ----

	@Test
	public void malformedJsonIsRejectedWithAMessageAndChangesNothing()
	{
		Connections current = mine();
		for (String bad : Arrays.asList("{", "not json at all", "{\"format\":", "[1,2", "}{", "{'a':}"))
		{
			ConnectionShare.Result r = ConnectionShare.importFrom(gson, current, bad);
			assertFalse(bad, r.ok());
			assertNotNull(r.error);
			assertTrue(r.error.length() > 10);
			assertTrue("nothing changed", r.connections == current);
			assertFalse("the text is never echoed", r.error.contains(bad.trim()) && bad.length() > 3);
		}
	}

	@Test
	public void wrongShapesAreRejected()
	{
		Connections current = mine();
		for (String bad : Arrays.asList("", "   ", "null", "42", "\"text\"", "[]", "{}",
			"{\"format\":\"something-else\",\"version\":1,\"connections\":[]}",
			"{\"format\":\"discord-runner-connections\",\"connections\":[]}",
			"{\"format\":\"discord-runner-connections\",\"version\":9,\"connections\":[]}",
			"{\"format\":\"discord-runner-connections\",\"version\":\"1\",\"connections\":[]}",
			"{\"format\":\"discord-runner-connections\",\"version\":1}",
			"{\"format\":\"discord-runner-connections\",\"version\":1,\"connections\":{}}"))
		{
			ConnectionShare.Result r = ConnectionShare.importFrom(gson, current, bad);
			assertFalse("<" + bad + ">", r.ok());
			assertTrue(r.connections == current);
		}
	}

	@Test
	public void tooMuchTextIsRejectedBeforeItIsParsed()
	{
		StringBuilder big = new StringBuilder("{\"format\":\"discord-runner-connections\",\"version\":1,\"pad\":\"");
		for (int i = 0; i < ConnectionShare.MAX_CHARS; i++)
		{
			big.append('x');
		}
		big.append("\",\"connections\":[]}");
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, mine(), big.toString());
		assertFalse(r.ok());
		assertTrue(r.error, r.error.contains("too long"));
	}

	@Test
	public void deepNestingIsRejected()
	{
		StringBuilder deep = new StringBuilder();
		for (int i = 0; i < 5000; i++)
		{
			deep.append('[');
		}
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, mine(), deep.toString());
		assertFalse(r.ok());
		assertTrue(r.error, r.error.contains("deeply"));
	}

	@Test
	public void bracketsInsideStringsDoNotCountAsDepth()
	{
		String text = "{\"format\":\"discord-runner-connections\",\"version\":1,\"connections\":[{\"name\":\"[[[[[[[[[[[[x\","
			+ "\"events\":[\"DROP\"]}]}";
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, Connections.empty(), text);
		assertTrue(r.error, r.ok());
		assertEquals(1, r.connections.all().size());
	}

	@Test
	public void moreThanTheMaximumNumberOfConnectionsIsRejected()
	{
		StringBuilder many = new StringBuilder(
			"{\"format\":\"discord-runner-connections\",\"version\":1,\"connections\":[");
		for (int i = 0; i <= Connections.MAX; i++)
		{
			many.append(i == 0 ? "" : ",").append("{\"name\":\"n").append(i).append("\"}");
		}
		many.append("]}");
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, Connections.empty(), many.toString());
		assertFalse(r.ok());
		assertTrue(r.connections.all().isEmpty());
	}

	@Test
	public void importStopsAtTheConnectionLimitAndCountsWhatItSkipped()
	{
		Connections full = Connections.empty();
		for (int i = 0; i < Connections.MAX; i++)
		{
			full = full.add("c" + i);
		}
		String text = "{\"format\":\"discord-runner-connections\",\"version\":1,\"connections\":[{\"name\":\"one more\"}]}";
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, full, text);
		assertTrue(r.error, r.ok());
		assertEquals(Connections.MAX, r.connections.all().size());
		assertEquals(1, r.skipped);
	}

	@Test
	public void badEntriesAreSkippedAndGoodOnesStillImport()
	{
		String text = "{\"format\":\"discord-runner-connections\",\"version\":1,\"connections\":["
			+ "42, null, \"x\", {\"name\":\"\"}, {\"name\":7}, {\"enabled\":true},"
			+ "{\"name\":\"Good\",\"enabled\":\"yes\",\"poster\":\"NOPE\",\"customName\":\"Discord\","
			+ "\"events\":[\"DROP\",\"NOT_AN_EVENT\",7,null],\"webhookSha256\":\"zz\"}]}";
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, Connections.empty(), text);
		assertTrue(r.error, r.ok());
		assertEquals(6, r.skipped);
		assertEquals(1, r.connections.all().size());
		Connection good = r.connections.all().get(0);
		assertEquals("Good", good.name());
		assertEquals("unknown poster falls back to the webhook's own", DiscordPosterName.WEBHOOK, good.poster());
		assertEquals("a name Discord refuses is dropped", "", good.customName());
		assertEquals("unknown event keys are ignored", keys("DROP"), good.events());
		assertTrue("a bad hash is no hash: blank and waiting", good.waiting());
		assertFalse(good.enabled());
	}

	@Test
	public void importedNamesAreCleanedLikeTypedOnes()
	{
		StringBuilder longName = new StringBuilder();
		for (int i = 0; i < 200; i++)
		{
			longName.append('n');
		}
		String text = "{\"format\":\"discord-runner-connections\",\"version\":1,\"connections\":[{\"name\":\"  Two\\n  words  \"},"
			+ "{\"name\":\"" + longName + "\"}]}";
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, Connections.empty(), text);
		assertTrue(r.error, r.ok());
		assertEquals("Two words", r.connections.all().get(0).name());
		assertEquals(Connection.NAME_MAX, r.connections.all().get(1).name().length());
	}

	@Test
	public void anUpperCaseHashStillMatches()
	{
		String upper = ConnectionShare.export(gson, mine()).replace(ConnectionShare.hash(URL_A),
			ConnectionShare.hash(URL_A).toUpperCase(java.util.Locale.ROOT));
		ConnectionShare.Result r = ConnectionShare.importFrom(gson, mine(), upper);
		assertEquals(URL_A, r.connections.find("c1").url());
	}

	@Test
	public void theSavedConnectionKeepsTheNeedsWebhookMarkThroughARestart()
	{
		Connections imported = ConnectionShare.importFrom(gson, Connections.empty(),
			ConnectionShare.export(gson, mine())).connections;
		Connections reloaded = Connections.parse(gson, imported.toJson(gson));
		assertNotNull(reloaded);
		for (Connection c : reloaded.all())
		{
			assertTrue(c.name(), c.needsWebhook());
			assertFalse(c.enabled());
		}
		assertNull(reloaded.find("zzz"));
	}

	private static Connection byName(Connections connections, String name)
	{
		for (Connection c : connections.all())
		{
			if (c.name().equals(name))
			{
				return c;
			}
		}
		return null;
	}
}
