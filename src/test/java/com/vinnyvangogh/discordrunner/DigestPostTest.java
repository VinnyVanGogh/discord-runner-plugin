package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The daily digest's posts: netted storage, grouped levels, whole requests, Discord's limits kept by splitting. */
public class DigestPostTest
{
	private static final int COINS = 995;
	private static final int SHARK = 385;
	private static final int WHIP = 4151;
	private final Gson gson = new Gson();

	private static final ItemLookup LOOKUP = new ItemLookup()
	{
		@Override
		public String name(int id)
		{
			switch (id)
			{
				case COINS:
					return "Coins";
				case SHARK:
					return "Shark";
				case WHIP:
					return "Abyssal whip";
				default:
					return "Thammaron's sceptre number " + id;
			}
		}

		@Override
		public long price(int id)
		{
			return id == COINS ? 1 : id == SHARK ? 1_000 : id == WHIP ? 1_500_000 : 10;
		}
	};

	private static Digest.Entry storage(GroupEvent.Type type, long at, String member, Map<Integer, Integer> items,
		Map<Integer, Integer> taken)
	{
		return Digest.Entry.of(GroupEvent.of(type, at, member).items(items).taken(taken).build(), "said");
	}

	private static Digest.Entry visit(long at, String member, Map<Integer, Integer> in, Map<Integer, Integer> out)
	{
		return storage(GroupEvent.Type.STORAGE_SUMMARY, at, member, in, out);
	}

	private static Map<Integer, Integer> one(int id, int qty)
	{
		return Collections.singletonMap(id, qty);
	}

	private static Map<Integer, Integer> none()
	{
		return Collections.emptyMap();
	}

	private static Map<GroupEvent.Category, List<Digest.Entry>> held(GroupEvent.Category c, Digest.Entry... entries)
	{
		Map<GroupEvent.Category, List<Digest.Entry>> out = new EnumMap<>(GroupEvent.Category.class);
		out.put(c, new ArrayList<>(Arrays.asList(entries)));
		return out;
	}

	@Test
	public void takingCoinsAndPuttingThemBackIsOneRoundTripNotTwoBigMoves()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.STORAGE,
			// The live big withdrawal beside its visit's summary: counted once.
			storage(GroupEvent.Type.STORAGE_WITHDRAWAL, 1, "GIM2", one(COINS, 799_999), none()),
			visit(1, "GIM2", none(), one(COINS, 799_999)),
			visit(2, "GIM2", one(COINS, 799_999), none())), LOOKUP, false);
		assertEquals(1, s.size());
		assertEquals(Collections.singletonList("Moved 799K x Coins and put them back"),
			s.get(0).members.get("GIM2"));
		assertEquals("a round trip moves no gp", "", s.get(0).summary);
	}

	@Test
	public void putInThenTakenBackOutReadsTheOtherWay()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.STORAGE,
			visit(1, "Alex", one(SHARK, 5), none()),
			visit(2, "Alex", none(), one(SHARK, 5))), LOOKUP, false);
		assertEquals(Collections.singletonList("Put in 5 x Shark and took them back out"),
			s.get(0).members.get("Alex"));
	}

	@Test
	public void hiddenRoundTripsLeaveAnEmptySectionOut()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.STORAGE,
			visit(1, "GIM2", none(), one(COINS, 799_999)),
			visit(2, "GIM2", one(COINS, 799_999), none())), LOOKUP, true);
		assertTrue(s.isEmpty());
		assertTrue(DigestPost.payloads(gson, s, DiscordStyle.EMBED, null, "f", 1L).isEmpty());
	}

	@Test
	public void hiddenRoundTripsAreCountedBesideTheRealMoves()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.STORAGE,
			visit(1, "Alex", none(), one(COINS, 500)),
			visit(2, "Alex", one(COINS, 500), one(WHIP, 1))), LOOKUP, true);
		assertEquals(Collections.singletonList("Took out 1 x Abyssal whip (1.5M gp)"), s.get(0).members.get("Alex"));
		assertEquals("Net out 1.5M gp · 1 round trip not shown", s.get(0).summary);
	}

	@Test
	public void bigMovesUseNetFigures()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.STORAGE,
			visit(1, "Alex", one(SHARK, 10), none()),
			visit(2, "Alex", none(), one(SHARK, 4)),
			visit(3, "Alex", none(), one(WHIP, 1)),
			// Took the last whip and kept it: still true. The last shark came back: no longer true.
			storage(GroupEvent.Type.STORAGE_LAST, 3, "Alex", one(WHIP, 1), none()),
			storage(GroupEvent.Type.STORAGE_LAST, 4, "Alex", one(SHARK, 1), none()),
			visit(4, "Bob", one(SHARK, 1), none())), LOOKUP, false);
		DigestPost.Section storage = s.get(0);
		assertEquals(Arrays.asList("Put in 6 x Shark (6,000 gp)", "Took out 1 x Abyssal whip (last one) (1.5M gp)"),
			storage.members.get("Alex"));
		assertEquals(Collections.singletonList("Put in 1 x Shark (1,000 gp)"), storage.members.get("Bob"));
		assertEquals("Net in 7,000 gp · Net out 1.5M gp", storage.summary);
		assertEquals("https://static.runelite.net/cache/item/icon/4151.png", storage.thumbnail);
	}

	@Test
	public void aDepositAndWithdrawalWithNoVisitSummaryCountOnTheirOwn()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.STORAGE,
			storage(GroupEvent.Type.STORAGE_DEPOSIT, 1, "Alex", one(SHARK, 3), none()),
			storage(GroupEvent.Type.STORAGE_WITHDRAWAL, 2, "Alex", one(WHIP, 1), none())), LOOKUP, false);
		assertEquals(Arrays.asList("Put in 3 x Shark (3,000 gp)", "Took out 1 x Abyssal whip (1.5M gp)"),
			s.get(0).members.get("Alex"));
	}

	@Test
	public void levelUpsGroupPerMemberAndSkill()
	{
		List<DigestPost.Section> s = DigestPost.sections(held(GroupEvent.Category.PROGRESS,
			level("GIM2", "Magic", 62, 61),
			level("Bob", "Attack", 41, 0),
			level("GIM2", "Magic", 63, 62),
			level("GIM2", "Prayer", 7, 3),
			Digest.Entry.of(GroupEvent.of(GroupEvent.Type.QUEST, 9, "Bob").text("Cook's Assistant").build(),
				"completed Cook's Assistant")), LOOKUP, false);
		DigestPost.Section p = s.get(0);
		assertEquals(Arrays.asList("GIM2", "Bob"), new ArrayList<>(p.members.keySet()));
		assertEquals(Arrays.asList("Magic 61 → 63 (+2)", "Prayer 3 → 7 (+4)"), p.members.get("GIM2"));
		assertEquals(Arrays.asList("Attack 40 → 41", "Completed Cook's Assistant"), p.members.get("Bob"));
		assertEquals("7 levels gained", p.summary);
		assertNull("no third-party host", p.thumbnail);
	}

	private static Digest.Entry level(String member, String skill, long level, long previous)
	{
		return Digest.Entry.of(GroupEvent.of(GroupEvent.Type.LEVEL_UP, level, member).text(skill).number(level)
			.previous(previous).build(), skill + " level " + level);
	}

	@Test
	public void aRequestListsItsItemsInFullThenPlusMoreAndATotal()
	{
		Map<Integer, Integer> items = new LinkedHashMap<>();
		for (int i = 0; i < GroupEvent.MAX_DROP_ITEMS; i++)
		{
			items.put(20_000 + i, 2);
		}
		Digest.Entry made = Digest.Entry.of(GroupEvent.of(GroupEvent.Type.REQUEST, 1, "Alice").text("Gear")
			.items(items).number(GimText.REQUEST_MADE).build(), "made a request, 'Gear': 2 Thammaron's scept");
		String line = DigestPost.sections(held(GroupEvent.Category.GROUP, made), LOOKUP, false).get(0).members
			.get("Alice").get(0);
		assertTrue(line, line.startsWith("Made a request, 'Gear': 2 x Thammaron's sceptre number 20000, "));
		assertTrue(line, line.contains("2 x Thammaron's sceptre number 20024 +15 more (80 items, 800 gp)"));
		assertFalse(line.contains("20025"));
	}

	@Test
	public void aRequestWithNoItemsKeepsItsLineAndAddsNoWorth()
	{
		Digest.Entry made = Digest.Entry.of(GroupEvent.of(GroupEvent.Type.REQUEST, 1, "Alice").text("Gear")
			.number(GimText.REQUEST_MADE).build(), "made a request, 'Gear'");
		Digest.Entry claimed = Digest.Entry.of(GroupEvent.of(GroupEvent.Type.REQUEST, 2, "Bob").text("Gear")
			.number(GimText.REQUEST_CLAIMED).items(one(WHIP, 1)).build(), "will get Abyssal whip for Alice's 'Gear'");
		DigestPost.Section s = DigestPost.sections(held(GroupEvent.Category.GROUP, made, claimed), LOOKUP, false)
			.get(0);
		assertEquals(Collections.singletonList("Made a request, 'Gear'"), s.members.get("Alice"));
		assertEquals(Collections.singletonList("Will get Abyssal whip for Alice's 'Gear'"), s.members.get("Bob"));
		assertEquals("2 events", s.summary);
		assertNull(s.thumbnail);
	}

	@Test
	public void emptySectionsAreLeftOutAndEachSectionIsAnEmbed()
	{
		Map<GroupEvent.Category, List<Digest.Entry>> held = new EnumMap<>(GroupEvent.Category.class);
		held.put(GroupEvent.Category.DROPS, Collections.singletonList(Digest.Entry.of(
			GroupEvent.drop(1, "Alex", "Kraken", one(WHIP, 1)), "Kraken dropped 1 x Abyssal whip")));
		held.put(GroupEvent.Category.DEATHS, new ArrayList<>());
		held.put(GroupEvent.Category.GROUP, Collections.singletonList(Digest.Entry.of(
			GroupEvent.of(GroupEvent.Type.BACK, 2, "Bob").build(), "is back")));
		List<DigestPost.Section> sections = DigestPost.sections(held, LOOKUP, false);
		List<String> posts = DigestPost.payloads(gson, sections, DiscordStyle.EMBED, "Varrock Herald", "the footer",
			LocalDateTime.of(2026, 11, 24, 20, 0).toInstant(ZoneOffset.UTC).toEpochMilli());
		assertEquals(1, posts.size());
		JsonObject o = gson.fromJson(posts.get(0), JsonObject.class);
		assertEquals("Varrock Herald", o.get("username").getAsString());
		assertEquals(0, o.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size());
		JsonArray embeds = o.getAsJsonArray("embeds");
		assertEquals(2, embeds.size());
		JsonObject drops = embeds.get(0).getAsJsonObject();
		assertEquals("💰 Drops", drops.get("title").getAsString());
		assertEquals(GroupEvent.Category.DROPS.colour, drops.get("color").getAsInt());
		assertEquals("1 event · 1.5M gp", drops.get("description").getAsString());
		assertNotNull(drops.getAsJsonObject("thumbnail"));
		JsonObject field = drops.getAsJsonArray("fields").get(0).getAsJsonObject();
		assertEquals("Alex", field.get("name").getAsString());
		assertEquals("Kraken dropped 1 x Abyssal whip", field.get("value").getAsString());
		assertFalse("the footer goes on the last embed only", drops.has("footer"));
		assertEquals("the footer", embeds.get(1).getAsJsonObject().getAsJsonObject("footer").get("text")
			.getAsString());
		assertEquals("2026-11-24T20:00:00Z", drops.get("timestamp").getAsString());
	}

	@Test
	public void theFooterSaysTheRangeAndTheNextDigest()
	{
		long from = LocalDateTime.of(2026, 11, 23, 20, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
		long to = LocalDateTime.of(2026, 11, 24, 20, 5).toInstant(ZoneOffset.UTC).toEpochMilli();
		long next = Digest.nextDaily(to, 20, ZoneOffset.UTC);
		assertEquals("Daily digest · Nov 23, 20:00 to Nov 24, 20:05 · next Nov 25, 20:00",
			DigestPost.footer(from, to, next, ZoneOffset.UTC));
	}

	@Test
	public void aDigestPostMentionsNobodyEvenWhenAnEventNamesARole()
	{
		Digest.Entry pinged = Digest.Entry.of(GroupEvent.of(GroupEvent.Type.ANNOUNCEMENT, 1, "Alex")
			.text("<@&123> everyone").build(), "<@&123> everyone");
		for (DiscordStyle style : DiscordStyle.values())
		{
			List<String> posts = DigestPost.payloads(gson, DigestPost.sections(held(GroupEvent.Category.GROUP,
				pinged), LOOKUP, false), style, null, "f", 1L);
			assertEquals(1, posts.size());
			assertEquals(0, gson.fromJson(posts.get(0), JsonObject.class).getAsJsonObject("allowed_mentions")
				.getAsJsonArray("parse").size());
		}
	}

	/** A day long enough to need every kind of split: long lines, many members, many sections. */
	private Map<GroupEvent.Category, List<Digest.Entry>> aHugeDay()
	{
		Map<GroupEvent.Category, List<Digest.Entry>> held = new EnumMap<>(GroupEvent.Category.class);
		for (GroupEvent.Category c : GroupEvent.Category.values())
		{
			if (c == GroupEvent.Category.STORAGE || c == GroupEvent.Category.PROGRESS)
			{
				continue;
			}
			List<Digest.Entry> entries = new ArrayList<>();
			for (int i = 0; i < Digest.MAX_LINES; i++)
			{
				StringBuilder line = new StringBuilder("event " + i + ":");
				// Longer lines for later events, still under the 300 characters a held line keeps.
				for (int w = 0; w < 4 + i / 4; w++)
				{
					line.append(" word").append(i).append('_').append(w);
				}
				entries.add(Digest.Entry.of(GroupEvent.of(GroupEvent.Type.ANNOUNCEMENT, i, "Member" + (i / 10))
					.text("x").build(), line.toString()));
			}
			held.put(c, entries);
		}
		return held;
	}

	@Test
	public void aHugeDayKeepsEveryDiscordLimitAndNeverCutsAWord()
	{
		Map<GroupEvent.Category, List<Digest.Entry>> held = aHugeDay();
		List<String> expected = new ArrayList<>();
		for (List<Digest.Entry> entries : held.values())
		{
			for (Digest.Entry e : entries)
			{
				expected.addAll(Arrays.asList(("E" + e.line.substring(1)).split(" ")));
			}
		}
		List<DigestPost.Section> sections = DigestPost.sections(held, LOOKUP, false);
		List<String> posts = DigestPost.payloads(gson, sections, DiscordStyle.EMBED, null, "footer text", 1L);
		assertTrue("a day this long takes several posts", posts.size() > 1);
		List<String> words = new ArrayList<>();
		for (String post : posts)
		{
			JsonArray embeds = gson.fromJson(post, JsonObject.class).getAsJsonArray("embeds");
			assertTrue(embeds.size() <= DigestPost.EMBEDS);
			int total = 0;
			for (JsonElement el : embeds)
			{
				JsonObject embed = el.getAsJsonObject();
				int size = embed.get("title").getAsString().length();
				size += embed.has("description") ? embed.get("description").getAsString().length() : 0;
				size += embed.has("footer") ? embed.getAsJsonObject("footer").get("text").getAsString().length() : 0;
				JsonArray fields = embed.getAsJsonArray("fields");
				assertTrue(fields.size() <= DigestPost.FIELDS);
				for (JsonElement f : fields)
				{
					String name = f.getAsJsonObject().get("name").getAsString();
					String value = f.getAsJsonObject().get("value").getAsString();
					assertTrue(value.length() <= DigestPost.FIELD_VALUE);
					assertTrue(name.length() <= DigestPost.FIELD_NAME);
					size += name.length() + value.length();
					words.addAll(Arrays.asList(value.split("[ \n]")));
				}
				total += size;
			}
			assertTrue("message of " + total, total <= DigestPost.MESSAGE_CHARS);
		}
		assertEquals("every word, whole and in order", expected, words);
	}

	@Test
	public void aFieldLongerThanDiscordAllowsContinuesUnderTheMembersName()
	{
		DigestPost.Section s = new DigestPost.Section(GroupEvent.Category.GROUP);
		List<String> lines = new ArrayList<>();
		for (int i = 0; i < 40; i++)
		{
			lines.add("line " + i + " " + String.join("", Collections.nCopies(30, "abcdefghi ")));
		}
		s.members.put("Alex", lines);
		List<String[]> fields = DigestPost.fields(s);
		assertTrue(fields.size() > 1);
		assertEquals("Alex", fields.get(0)[0]);
		assertEquals("Alex (cont.)", fields.get(1)[0]);
		for (String[] f : fields)
		{
			assertTrue(f[1].length() <= DigestPost.FIELD_VALUE);
		}
	}

	private static final String ALEX = "Alex";

	private static final ItemLookup DAY = new ItemLookup()
	{
		private final String[] names = {"", "Chinchompa", "Red chinchompa", "Trapper's tipple", "Iron ore", "Coal",
			"Amulet of glory", "Oak plank", "Fish offcuts", "", "", "Larran's key", "Steel bar", "Ring of wealth scroll"};

		@Override
		public String name(int id)
		{
			return names[id];
		}

		@Override
		public long price(int id)
		{
			return 0;
		}
	};

	private static Map<Integer, Integer> counts(int... idAndQty)
	{
		Map<Integer, Integer> out = new LinkedHashMap<>();
		for (int i = 0; i < idAndQty.length; i += 2)
		{
			out.put(idAndQty[i], idAndQty[i + 1]);
		}
		return out;
	}

	private static Digest.Entry event(GroupEvent e, String line)
	{
		return Digest.Entry.of(e, line);
	}

	private static Digest.Entry level(String skill, int from, int to)
	{
		return event(GroupEvent.of(GroupEvent.Type.LEVEL_UP, 1, ALEX).text(skill).number(to).previous(from).build(),
			skill + " level " + to);
	}

	/** One member's real day, as the digest holds it. */
	private Map<GroupEvent.Category, List<Digest.Entry>> aRealDay()
	{
		Map<GroupEvent.Category, List<Digest.Entry>> held = new EnumMap<>(GroupEvent.Category.class);
		List<Digest.Entry> storage = new ArrayList<>();
		storage.add(visit(1, ALEX, counts(11, 3, 12, 900, 13, 1),
			counts(1, 55, 2, 42, 3, 6, 4, 945, 5, 945, 6, 1, 7, 60, 8, 886)));
		for (int id : new int[]{2, 3, 4, 8})
		{
			storage.add(event(GroupEvent.of(GroupEvent.Type.STORAGE_LAST, 1, ALEX).items(counts(id, 1)).build(),
				"took the last of " + DAY.name(id) + " from group storage"));
		}
		held.put(GroupEvent.Category.STORAGE, storage);
		held.put(GroupEvent.Category.PROGRESS, new ArrayList<>(Arrays.asList(level("Construction", 21, 50),
			level("Magic", 64, 65), level("Hunter", 21, 40), level("Cooking", 31, 32),
			event(GroupEvent.of(GroupEvent.Type.TOTAL_LEVEL, 1, ALEX).number(1000).build(), "total level 1000"))));
		Digest.Entry wild = event(GroupEvent.of(GroupEvent.Type.WILDERNESS, 1, ALEX).text("entered the Wilderness")
			.build(), "entered the Wilderness");
		held.put(GroupEvent.Category.GROUP, new ArrayList<>(Arrays.asList(
			event(GroupEvent.of(GroupEvent.Type.ONLINE, 1, ALEX).text("online").world(331).build(),
				"is online on world 331"),
			wild,
			event(GroupEvent.of(GroupEvent.Type.ONLINE, 2, ALEX).text("online").world(331).build(),
				"is online on world 331"),
			wild,
			event(GroupEvent.of(GroupEvent.Type.ONLINE, 3, ALEX).text("online").world(331).build(),
				"is online on world 331"),
			event(GroupEvent.of(GroupEvent.Type.ONLINE, 4, ALEX).text("offline").number(159).world(331).build(),
				"offline, played 2h 39m on world 331"))));
		held.put(GroupEvent.Category.ACTIVITIES, new ArrayList<>(Arrays.asList(
			event(GroupEvent.of(GroupEvent.Type.SLAYER, 1, ALEX).text("Ankou").detail("streak 3").build(),
				"Slayer task done: Ankou (streak 3)"),
			event(GroupEvent.of(GroupEvent.Type.SLAYER, 2, ALEX).text("Lesser Demons").number(86)
				.detail("Krystilia").build(), "New Slayer task: 86 x Lesser Demons (Krystilia)"))));
		return held;
	}

	private static DigestPost.Section section(List<DigestPost.Section> all, GroupEvent.Category c)
	{
		for (DigestPost.Section s : all)
		{
			if (s.category == c)
			{
				return s;
			}
		}
		throw new AssertionError("no " + c + " section");
	}

	@Test
	public void aRealDayReadsShort()
	{
		List<DigestPost.Section> all = DigestPost.sections(aRealDay(), DAY, false);

		assertEquals(Arrays.asList(
			"Put in 3 x Larran's key, 900 x Steel bar, 1 x Ring of wealth scroll",
			"Took out 55 x Chinchompa, 42 x Red chinchompa (last one), 6 x Trapper's tipple (last one), "
				+ "945 x Iron ore (last one), 945 x Coal, 1 x Amulet of glory, 60 x Oak plank, "
				+ "886 x Fish offcuts (last one)"), section(all, GroupEvent.Category.STORAGE).members.get(ALEX));

		DigestPost.Section progress = section(all, GroupEvent.Category.PROGRESS);
		assertEquals(Arrays.asList("Construction 21 → 50 (+29)", "Magic 64 → 65", "Hunter 21 → 40 (+19)",
			"Cooking 31 → 32"), progress.members.get(ALEX));
		assertEquals("50 levels gained · total level 1000", progress.summary);

		assertEquals(Arrays.asList("Online 3× on world 331, played 2h 39m", "Entered the Wilderness ×2"),
			section(all, GroupEvent.Category.GROUP).members.get(ALEX));

		assertEquals(Arrays.asList("Slayer task done: Ankou (streak 3)",
			"New Slayer task: 86 x Lesser Demons (Krystilia)"),
			section(all, GroupEvent.Category.ACTIVITIES).members.get(ALEX));

		String json = String.join("\n", DigestPost.payloads(gson, all, DiscordStyle.EMBED, null, "f", 1L));
		assertFalse(json, json.contains("Took the last of") || json.contains("took the last of"));
		assertFalse("the total level has no line of its own", json.contains("Total level"));
	}

	@Test
	public void severalWorldsAreListedAndALoneLoginSaysOnline()
	{
		Digest.Entry a = event(GroupEvent.of(GroupEvent.Type.ONLINE, 1, ALEX).text("online").world(331).build(),
			"is online on world 331");
		Digest.Entry b = event(GroupEvent.of(GroupEvent.Type.ONLINE, 2, ALEX).text("online").world(302).build(),
			"is online on world 302");
		assertEquals(Collections.singletonList("Online 2× on worlds 331, 302"),
			DigestPost.group(Arrays.asList(a, b), DAY).members.get(ALEX));
		assertEquals(Collections.singletonList("Online on world 331"),
			DigestPost.group(Collections.singletonList(a), DAY).members.get(ALEX));
	}

	@Test
	public void aLastOneTakenThenPutBackSaysNothing()
	{
		List<Digest.Entry> in = new ArrayList<>(Arrays.asList(visit(1, ALEX, none(), counts(4, 5)),
			visit(2, ALEX, counts(4, 5), none()),
			event(GroupEvent.of(GroupEvent.Type.STORAGE_LAST, 1, ALEX).items(counts(4, 1)).build(), "took the last")));
		assertEquals(Collections.singletonList("Moved 5 x Iron ore and put them back"),
			DigestPost.storage(in, DAY, false).members.get(ALEX));
	}

	@Test
	public void noPlainTextPathRemains()
	{
		assertEquals("one style: the embed", 1, DiscordStyle.values().length);
		assertEquals(DiscordStyle.EMBED, DiscordStyle.of("PLAIN"));
		assertEquals(DiscordStyle.EMBED, DiscordStyle.of(null));
		for (java.lang.reflect.Method m : DiscordRunnerConfig.class.getMethods())
		{
			assertFalse("no message style setting", m.getName().equals("discordStyle"));
		}
		for (String post : DigestPost.payloads(gson, DigestPost.sections(aRealDay(), DAY, false), DiscordStyle.EMBED,
			null, "f", 1L))
		{
			JsonObject o = gson.fromJson(post, JsonObject.class);
			assertFalse("an embed post has no plain content", o.has("content"));
			assertTrue(o.has("embeds"));
		}
	}

	@Test
	public void wrapBreaksOnlyBetweenWords()
	{
		assertEquals(Arrays.asList("aaa bbb", "ccc"), DigestPost.wrap("aaa bbb ccc", 8));
		assertEquals(Collections.singletonList("short"), DigestPost.wrap("short", 8));
		assertEquals("a single word longer than the limit is the only cut", Arrays.asList("abcdefgh", "ij"),
			DigestPost.wrap("abcdefghij", 8));
	}
}
