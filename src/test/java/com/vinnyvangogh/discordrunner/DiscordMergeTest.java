package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import org.junit.Test;
import static com.vinnyvangogh.discordrunner.EventFixtures.NOW;
import static com.vinnyvangogh.discordrunner.EventFixtures.items;
import static com.vinnyvangogh.discordrunner.EventFixtures.none;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * One moment, one Discord post: the events the sender posts are held by {@link DiscordBatch} and posted as one by
 * {@link DiscordMerge}, the way {@link RelayEngine} wires them.
 */
public class DiscordMergeTest
{
	private final FakeItems items = new FakeItems();
	/** The engine builds Discord posts with every digit kept: "40K (40,000)". */
	private final ItemLookup words = Amounts.BOTH.words(items);
	private final Gson gson = new Gson();
	private final DiscordBatch batch = new DiscordBatch();
	private final List<DiscordBatch.Pending> done = new ArrayList<>();
	private EventSettings settings;
	private long now = NOW;

	private static EventSettings discord(EnumSet<GroupEvent.Type> on)
	{
		return new EventSettings(on, none(), 1_000_000, 10_000, 50, 7, false);
	}

	/** What the engine does with an event Discord takes: a kind that shares a moment waits in the batch. */
	private void route(GroupEvent e)
	{
		DiscordMerge.Family family = DiscordMerge.family(e.type);
		if (settings.discord.contains(e.type) && family != null)
		{
			batch.add(e, now, DiscordMerge.window(family, settings), done);
		}
	}

	private List<DiscordMerge.Post> posts()
	{
		List<DiscordBatch.Pending> all = new ArrayList<>(done);
		all.addAll(batch.drain());
		List<DiscordMerge.Post> out = new ArrayList<>();
		for (DiscordBatch.Pending p : all)
		{
			DiscordMerge.Post post = DiscordMerge.merge(p.events, settings, words);
			if (post != null)
			{
				out.add(post);
			}
		}
		return out;
	}

	private JsonObject embed(DiscordMerge.Post post)
	{
		String json = DiscordWebhook.payload(gson, post, words, DiscordStyle.EMBED, "", true);
		return new JsonParser().parse(json).getAsJsonObject().getAsJsonArray("embeds").get(0).getAsJsonObject();
	}

	private static List<String> fieldNames(JsonObject embed)
	{
		List<String> out = new ArrayList<>();
		JsonArray fields = embed.getAsJsonArray("fields");
		for (int i = 0; fields != null && i < fields.size(); i++)
		{
			out.add(fields.get(i).getAsJsonObject().get("name").getAsString());
		}
		return out;
	}

	// ---- Levels ----

	@Test
	public void aCombatLevelOnTheSameTickJoinsTheLevelUp()
	{
		settings = discord(EnumSet.of(GroupEvent.Type.LEVEL_UP, GroupEvent.Type.COMBAT_LEVEL));
		route(GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text("Attack").number(60).build());
		route(GroupEvent.of(GroupEvent.Type.COMBAT_LEVEL, NOW + 600, "Alex").number(70).build());
		List<DiscordMerge.Post> posts = posts();
		assertEquals(1, posts.size());
		assertEquals("Combat level", posts.get(0).title);
	}

	@Test
	public void aCombatLevelAFewTicksLateStillJoinsTheLevelUpsPost()
	{
		settings = discord(EnumSet.of(GroupEvent.Type.LEVEL_UP, GroupEvent.Type.COMBAT_LEVEL));
		route(GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text("Strength").number(56).build());
		assertTrue("the level-up still waits for its combat level", batch.due(NOW + 3_000).isEmpty());
		now = NOW + 3_000;
		route(GroupEvent.of(GroupEvent.Type.COMBAT_LEVEL, now, "Alex").number(59).build());
		List<DiscordMerge.Post> posts = posts();
		assertEquals("one post, never two", 1, posts.size());
		assertTrue(fieldNames(embed(posts.get(0))).contains("Level up"));
	}

	// ---- Deaths ----

	@Test
	public void aDeathAndItsValueLostPostOnce()
	{
		settings = discord(EnumSet.of(GroupEvent.Type.DEATH, GroupEvent.Type.DEATH_VALUE));
		route(GroupEvent.of(GroupEvent.Type.DEATH, now, "Alex").text("Vorkath").location("Ungael").world(302)
			.build());
		assertTrue("the death waits for its value", batch.due(now + 600).isEmpty());
		now += 6_000;
		route(GroupEvent.of(GroupEvent.Type.DEATH_VALUE, now, "Alex").items(items(FakeItems.WHIP, 1))
			.number(1_500_000).build());
		assertEquals("the value closes the moment", 1, done.size());
		List<DiscordMerge.Post> posts = posts();
		assertEquals(1, posts.size());
		DiscordMerge.Post post = posts.get(0);
		assertEquals("Died", post.title);
		List<String> names = fieldNames(embed(post));
		assertTrue(names.toString(), names.contains("Lost on death"));
		assertTrue(names.toString(), names.contains("Value"));
		assertTrue(names.toString(), names.contains("World"));
	}

	@Test
	public void aDeathWithValueLostOffDoesNotWaitForIt()
	{
		settings = discord(EnumSet.of(GroupEvent.Type.DEATH));
		route(GroupEvent.of(GroupEvent.Type.DEATH, now, "Alex").build());
		assertEquals(1, batch.due(now + 1_200).size());
	}

	// ---- Drops ----

	@Test
	public void aDropUniqueCollectionLogAndPetOnOneKillPostOnce()
	{
		settings = discord(EnumSet.of(GroupEvent.Type.DROP, GroupEvent.Type.UNIQUE, GroupEvent.Type.CLOG,
			GroupEvent.Type.PET));
		route(GroupEvent.drop(now, "Alex", "Vorkath", items(FakeItems.WHIP, 1)));
		route(GroupEvent.of(GroupEvent.Type.UNIQUE, now, "Alex").text("Vorkath")
			.items(items(FakeItems.WHIP, 1)).build());
		route(GroupEvent.clog(now, "Alex", "Abyssal whip"));
		route(GroupEvent.of(GroupEvent.Type.PET, now, "Alex").build());
		List<DiscordMerge.Post> posts = posts();
		assertEquals(1, posts.size());
		DiscordMerge.Post post = posts.get(0);
		assertEquals("Pet", post.title);
		assertTrue(post.big);
		List<String> names = fieldNames(embed(post));
		assertTrue(names.toString(), names.containsAll(java.util.Arrays.asList("Valuable drop",
			"New collection log slot", "Untradeable unique", "Value")));
	}

	@Test
	public void twoKillsAreTwoPosts()
	{
		settings = discord(EnumSet.of(GroupEvent.Type.DROP));
		route(GroupEvent.drop(now, "Alex", "Vorkath", items(FakeItems.WHIP, 1)));
		route(GroupEvent.drop(now + 600, "Alex", "Vorkath", items(FakeItems.WHIP, 1)));
		assertEquals(2, posts().size());
	}

	// ---- Everything else ----

	@Test
	public void aKindWithNoPartnerIsNotHeld()
	{
		assertNull(DiscordMerge.family(GroupEvent.Type.ONLINE));
		assertNull(DiscordMerge.family(GroupEvent.Type.QUEST));
	}

	@Test
	public void aSingleEventPostReadsAsBefore()
	{
		GroupEvent pet = GroupEvent.of(GroupEvent.Type.PET, NOW, "Alex").build();
		settings = discord(EnumSet.of(GroupEvent.Type.PET));
		DiscordMerge.Post post = DiscordMerge.merge(Collections.singletonList(pet), settings, words);
		assertEquals(DiscordWebhook.payload(gson, pet, items, DiscordStyle.EMBED, "<@1>", false),
			DiscordWebhook.payload(gson, post, words, DiscordStyle.EMBED, "<@1>", false));
	}

	@Test
	public void aLogoutPostsAsOfflineNotOnline()
	{
		// #11's fix: the type alone would title a logout "Online".
		GroupEvent logout = GroupEvent.of(GroupEvent.Type.ONLINE, NOW, "Alex").text("offline").world(303).build();
		assertEquals("Offline", DiscordMerge.single(logout, words).title);
		JsonObject embed = new JsonParser().parse(DiscordWebhook.payload(gson, logout, items, DiscordStyle.EMBED, "",
			false)).getAsJsonObject().getAsJsonArray("embeds").get(0).getAsJsonObject();
		assertEquals("Alex: Offline", embed.get("title").getAsString());
	}
}
