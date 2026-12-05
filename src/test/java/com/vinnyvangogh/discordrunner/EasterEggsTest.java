package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static com.vinnyvangogh.discordrunner.EventFixtures.NOW;
import static com.vinnyvangogh.discordrunner.EventFixtures.items;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class EasterEggsTest
{
	private static final int CLUE_HARD = 2722;
	private static final int WHIP = FakeItems.WHIP;
	private static final EasterEggs.Settings ON = new EasterEggs.Settings(true, 1_000_000, 1_000_000);
	private static final EasterEggs.Settings OFF = new EasterEggs.Settings(false, 1_000_000, 1_000_000);

	private final Lookup lookup = new Lookup();
	private final Gson gson = new Gson();

	// ---- the toggle ----

	@Test
	public void toggleOffMeansNoLine()
	{
		assertNull(EasterEggs.line(pet(), lookup, OFF));
		assertNull(EasterEggs.line(deathValue(items(), 0), lookup, OFF));
		assertNull(EasterEggs.line(deposit(5_000_000), lookup, OFF));
	}

	@Test
	public void anEventNoRuleKnowsHasNoLine()
	{
		assertNull(EasterEggs.line(GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text("Attack").number(50)
			.build(), lookup, ON));
		assertNull("a whip lost on death is not a drop", EasterEggs.line(deathValue(items(WHIP, 1), 1_500_000),
			lookup, ON));
	}

	// ---- deaths ----

	@Test
	public void aZeroGpDeathWithTheToggleOffPostsNoValueLine()
	{
		GroupEvent free = deathValue(items(), 0);
		assertNull("nothing to say, nothing posted", DiscordWebhook.words(free, lookup, null));
		assertNull(DiscordWebhook.payload(gson, free, lookup, DiscordStyle.EMBED, "", false, null));
		assertNull("the old entry point too", DiscordWebhook.payload(gson, free, lookup, DiscordStyle.EMBED, "",
			false));
	}

	@Test
	public void aZeroGpDeathWithTheToggleOnPostsOnlyTheEgg()
	{
		GroupEvent free = deathValue(items(), 0);
		String egg = EasterEggs.line(free, lookup, ON);
		assertTrue(egg, Arrays.asList(EasterEggLines.FREE_TRIP).contains(egg));
		JsonObject embed = embed(DiscordWebhook.payload(gson, free, lookup, DiscordStyle.EMBED, "", false, egg));
		assertEquals(egg, embed.get("description").getAsString());
		assertFalse("no value field", embed.has("fields") && embed.toString().contains("\"Value\""));
		assertFalse(embed.toString().contains("0 gp"));
	}

	@Test
	public void aMergedDeathDropsTheZeroGpLineAndTakesTheEgg()
	{
		GroupEvent died = GroupEvent.of(GroupEvent.Type.DEATH, NOW, "Alex").text("Goblin").location("Lumbridge")
			.build();
		List<GroupEvent> moment = Arrays.asList(died, deathValue(items(), 0));
		DiscordMerge.Post post = DiscordMerge.merge(moment,
			EventFixtures.settings(EventFixtures.all(), EventFixtures.none()), lookup);
		assertEquals(died, post.lead);
		assertTrue("no 'lost about 0 gp' field", post.extras.isEmpty());
		String egg = EasterEggs.line(moment, lookup, ON);
		assertTrue(egg, Arrays.asList(EasterEggLines.FREE_TRIP).contains(egg));
		assertNull(EasterEggs.line(moment, lookup, OFF));
		JsonObject embed = embed(DiscordWebhook.payload(gson, post, lookup, DiscordStyle.EMBED, "", false, egg));
		assertEquals("died at Lumbridge, killed by Goblin\n" + egg, embed.get("description").getAsString());
	}

	@Test
	public void aDeathThatCostSomethingKeepsItsValueLine()
	{
		String words = DiscordWebhook.words(deathValue(items(WHIP, 1), 1_500_000), lookup, null);
		assertTrue(words, words.startsWith("lost about 1.5M gp on death"));
	}

	@Test
	public void aSpadeOnlyDeathBlamesTheClueHunters()
	{
		assertEquals(EasterEggLines.CLUE_HUNTERS[0], EasterEggs.line(deathValue(items(ItemID.SPADE, 1), 3),
			lookup, ON));
		assertEquals("spade and a clue", EasterEggLines.CLUE_HUNTERS[0],
			EasterEggs.line(deathValue(items(ItemID.SPADE, 1, CLUE_HARD, 1), 3), lookup, ON));
		assertEquals("a spade worth nothing is still a spade", EasterEggLines.CLUE_HUNTERS[0],
			EasterEggs.line(deathValue(items(ItemID.SPADE, 1), 0), lookup, ON));
	}

	private static GroupEvent diedCarrying(Map<Integer, Integer> lost, Map<Integer, Integer> carried)
	{
		return deathValue(lost, lost.isEmpty() ? 0 : 1_500_000).toBuilder().carried(carried).build();
	}

	@Test
	public void anUnskulledDeathThatKeptTheSpadeStillBlamesTheClueHunters()
	{
		assertEquals(EasterEggLines.CLUE_HUNTERS[0], EasterEggs.line(diedCarrying(items(),
			items(ItemID.SPADE, 1, CLUE_HARD, 1)), lookup, ON));
		assertEquals("a clue scroll alone, carried", EasterEggLines.CLUE_HUNTERS[0],
			EasterEggs.line(diedCarrying(items(CLUE_HARD, 1), items(CLUE_HARD, 1, WHIP, 1)), lookup, ON));
	}

	@Test
	public void aSkulledDeathWithTheSpadeLostStillBlamesTheClueHunters()
	{
		assertEquals(EasterEggLines.CLUE_HUNTERS[0], EasterEggs.line(diedCarrying(items(ItemID.SPADE, 1),
			items(ItemID.SPADE, 1)), lookup, ON));
	}

	@Test
	public void carryingGearThatWasLostIsNotAClueDeathEvenWithASpade()
	{
		assertNull(EasterEggs.line(diedCarrying(items(WHIP, 1), items(ItemID.SPADE, 1, WHIP, 1)), lookup, ON));
	}

	@Test
	public void aDeathCarryingNoClueKitKeepsItsOwnLine()
	{
		String egg = EasterEggs.line(diedCarrying(items(), items(WHIP, 1)), lookup, ON);
		assertTrue(egg, Arrays.asList(EasterEggLines.FREE_TRIP).contains(egg));
	}

	@Test
	public void aDeathWithNoInventorySentAndNothingLostIsNotAClueDeath()
	{
		String egg = EasterEggs.line(deathValue(items(), 0), lookup, ON);
		assertTrue(egg, Arrays.asList(EasterEggLines.FREE_TRIP).contains(egg));
	}

	@Test
	public void aClueStepToolOrLightLostWithTheSpadeIsStillClueKit()
	{
		lookup.add(9001, "Sextant", 10);
		lookup.add(9002, "Lit bug lantern", 10);
		lookup.add(9003, "Bullseye lantern", 10);
		assertEquals(EasterEggLines.CLUE_HUNTERS[0], EasterEggs.line(diedCarrying(items(9001, 1, 9002, 1, 9003, 1),
			items(ItemID.SPADE, 1, 9001, 1, 9002, 1, 9003, 1)), lookup, ON));
	}

	@Test
	public void anEmptyCarriedMapReadsTheLostItemsAlone()
	{
		assertEquals(EasterEggLines.CLUE_HUNTERS[0], EasterEggs.line(diedCarrying(items(ItemID.SPADE, 1),
			items()), lookup, ON));
	}

	@Test
	public void aSpadeWithSomethingElseIsNotAClueDeath()
	{
		assertNull(EasterEggs.line(deathValue(items(ItemID.SPADE, 1, WHIP, 1), 1_500_003), lookup, ON));
		assertNull("a clue without the spade", EasterEggs.line(deathValue(items(CLUE_HARD, 1), 5), lookup, ON));
	}

	// ---- drops ----

	@Test
	public void aTableItemInADropGetsItsLine()
	{
		GroupEvent tbow = GroupEvent.of(GroupEvent.Type.DROP, NOW, "Alex").text("Great Olm")
			.items(items(ItemID.TWISTED_BOW, 1, ItemID.BONES, 1)).build();
		String egg = EasterEggs.line(tbow, lookup, ON);
		assertTrue(egg, rowFor(ItemID.TWISTED_BOW).contains(egg));
	}

	@Test
	public void aRaidUniqueMatchesTheTableByName()
	{
		GroupEvent purple = GroupEvent.of(GroupEvent.Type.RAID_UNIQUE, NOW, "Alex").text("Twisted bow").build();
		String egg = EasterEggs.line(purple, lookup, ON);
		assertTrue(egg, rowFor(ItemID.TWISTED_BOW).contains(egg));
	}

	@Test
	public void aPetSaysYouCanStop()
	{
		String egg = EasterEggs.line(pet(), lookup, ON);
		assertTrue(egg, Arrays.asList(EasterEggLines.PET).contains(egg));
	}

	@Test
	public void aBonesOnlyValuableDropIsCalledOut()
	{
		GroupEvent bones = GroupEvent.drop(NOW, "Alex", "Goblin", items(ItemID.BONES, 1));
		assertTrue(Arrays.asList(EasterEggLines.BONES_ONLY).contains(EasterEggs.line(bones, lookup, ON)));
	}

	// ---- community memes ----

	@Test
	public void eachMemeFiresOnItsEvent()
	{
		for (Map.Entry<GroupEvent, String[]> meme : memes().entrySet())
		{
			String egg = EasterEggs.line(meme.getKey(), lookup, ON);
			assertTrue(meme.getKey().type + ": " + egg, Arrays.asList(meme.getValue()).contains(egg));
		}
	}

	@Test
	public void noMemeFiresWithEasterEggsOff()
	{
		for (GroupEvent e : memes().keySet())
		{
			assertNull(e.type.toString(), EasterEggs.line(e, lookup, OFF));
		}
	}

	@Test
	public void aNearMissGetsNoMeme()
	{
		assertNull("72 is not 73", EasterEggs.line(level(72), lookup, ON));
		assertNull("91 is not 92", EasterEggs.line(level(91), lookup, ON));
		assertNull(EasterEggs.line(GroupEvent.of(GroupEvent.Type.COMBAT_LEVEL, NOW, "Alex").number(125).build(),
			lookup, ON));
		assertNull(EasterEggs.line(GroupEvent.of(GroupEvent.Type.TOTAL_LEVEL, NOW, "Alex").number(1900).build(),
			lookup, ON));
		assertNull(EasterEggs.line(GroupEvent.of(GroupEvent.Type.XP_MILESTONE, NOW, "Alex").text("Attack")
			.number(10_000_000).build(), lookup, ON));
		assertNull("the sequel is not the original", EasterEggs.line(quest("Dragon Slayer II"), lookup, ON));
		assertNull(EasterEggs.line(GroupEvent.of(GroupEvent.Type.DEATH, NOW, "Alex").text("Goblin").build(),
			lookup, ON));
		assertNull("a death with no killer", EasterEggs.line(GroupEvent.of(GroupEvent.Type.DEATH, NOW, "Alex")
			.build(), lookup, ON));
		assertNull("a gold ring taken out is not bought", EasterEggs.line(GroupEvent.of(
			GroupEvent.Type.STORAGE_WITHDRAWAL, NOW, "Alex").items(items(EasterEggLines.GOLD_RING, 1)).build(),
			lookup, ON));
	}

	@Test
	public void aLevel73InAnySkillIsTheB0atyMeme()
	{
		for (String skill : Arrays.asList("Attack", "Agility", "Runecraft"))
		{
			GroupEvent e = GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text(skill).number(73).build();
			assertTrue(skill, Arrays.asList(EasterEggLines.LEVEL_73).contains(EasterEggs.line(e, lookup, ON)));
		}
	}

	// ---- 67 ("six seven") and 69 ("nice") ----

	@Test
	public void aSixtySevenInAnySkillIsTheSixSevenMeme()
	{
		for (String skill : Arrays.asList("Woodcutting", "Attack", "Runecraft"))
		{
			GroupEvent e = GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text(skill).number(67).build();
			assertTrue(skill, Arrays.asList(EasterEggLines.LEVEL_67).contains(EasterEggs.line(e, lookup, ON)));
		}
	}

	@Test
	public void aSixtyNineInAnySkillIsNice()
	{
		for (String skill : Arrays.asList("Woodcutting", "Attack", "Runecraft"))
		{
			GroupEvent e = GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text(skill).number(69).build();
			assertTrue(skill, Arrays.asList(EasterEggLines.LEVEL_69).contains(EasterEggs.line(e, lookup, ON)));
		}
	}

	@Test
	public void combatLevelSixtySevenAndSixtyNineGetTheSameLines()
	{
		assertTrue(Arrays.asList(EasterEggLines.LEVEL_67).contains(EasterEggs.line(combat(67), lookup, ON)));
		assertTrue(Arrays.asList(EasterEggLines.LEVEL_69).contains(EasterEggs.line(combat(69), lookup, ON)));
	}

	@Test
	public void sixtySevenAndSixtyNineSayNothingWithEasterEggsOff()
	{
		for (GroupEvent e : Arrays.asList(level(67), level(69), combat(67), combat(69)))
		{
			assertNull(e.type + " " + e.number, EasterEggs.line(e, lookup, OFF));
			assertNull(e.type + " " + e.number, EasterEggs.overlayTag(e, OFF));
			assertEquals("the in-game line is untouched", "text", EasterEggs.tagged("text", e, OFF));
		}
	}

	@Test
	public void theLevelsAroundSixtySevenAndSixtyNineAreUnchanged()
	{
		for (int n : new int[]{66, 68, 70, 76, 96, 167})
		{
			assertNull("level " + n, EasterEggs.line(level(n), lookup, ON));
			assertNull("combat " + n, EasterEggs.line(combat(n), lookup, ON));
			assertNull("level " + n, EasterEggs.overlayTag(level(n), ON));
		}
		assertNull("total level only posts at multiples of 100", EasterEggs.line(
			GroupEvent.of(GroupEvent.Type.TOTAL_LEVEL, NOW, "Alex").number(1_267).build(), lookup, ON));
		assertNull("an XP milestone is not a level", EasterEggs.line(GroupEvent.of(GroupEvent.Type.XP_MILESTONE,
			NOW, "Alex").text("Attack").number(67).build(), lookup, ON));
		assertNull("a quest with 67 in it is not a level", EasterEggs.overlayTag(quest("67"), ON));
	}

	@Test
	public void sixtySevenAndSixtyNineRotateStablyWithAFixedSeed()
	{
		assertRotates(level(67), EasterEggLines.LEVEL_67);
		assertRotates(level(69), EasterEggLines.LEVEL_69);
		assertTrue("a handful of 67 lines", EasterEggLines.LEVEL_67.length >= 3);
		assertEquals("a pinned seed picks a pinned line", EasterEggLines.LEVEL_67[EasterEggs.pick(7L,
			EasterEggLines.LEVEL_67.length)], EasterEggs.line(level(67), lookup, ON, 7L));
	}

	@Test
	public void theInGameTagIsTheDiscordLineWithoutEmoji()
	{
		for (GroupEvent e : Arrays.asList(level(67), level(69), combat(67), combat(69)))
		{
			String discord = EasterEggs.line(e, lookup, ON);
			String tag = EasterEggs.overlayTag(e, ON);
			assertNotNull(tag);
			assertTrue("the game font has no emoji: " + tag, tag.codePoints()
				.noneMatch(Character::isSupplementaryCodePoint));
			assertFalse(tag.isEmpty());
			assertTrue(tag + " is the start of " + discord, discord.startsWith(tag));
			assertEquals("reached 67 Woodcutting " + tag, EasterEggs.tagged("reached 67 Woodcutting", e, ON));
		}
		assertTrue("some 67 line carries an emoji for Discord", Arrays.stream(EasterEggLines.LEVEL_67)
			.anyMatch(l -> l.codePoints().anyMatch(Character::isSupplementaryCodePoint)));
	}

	@Test
	public void theInGameTagOnlyCoversTheLevelNumberEggs()
	{
		assertNull("a pet keeps its Discord-only egg", EasterEggs.overlayTag(pet(), ON));
		assertNull("73 keeps its Discord-only egg", EasterEggs.overlayTag(level(73), ON));
		assertEquals("text", EasterEggs.tagged("text", pet(), ON));
	}

	@Test
	public void theSixSevenLineGoesUnderTheLevelPostNotInPlaceOfIt()
	{
		GroupEvent wc = GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text("Woodcutting").number(67).build();
		String egg = EasterEggs.line(wc, lookup, ON);
		String with = embed(DiscordWebhook.payload(gson, wc, lookup, DiscordStyle.EMBED, "", false, egg))
			.get("description").getAsString();
		String without = embed(DiscordWebhook.payload(gson, wc, lookup, DiscordStyle.EMBED, "", false, null))
			.get("description").getAsString();
		assertEquals(without + "\n" + egg, with);
	}

	@Test
	public void aMergedNinetyNineTakesTheSkillCapeLine()
	{
		GroupEvent up = GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text("Fishing").number(99).build();
		GroupEvent maxed = GroupEvent.of(GroupEvent.Type.MAXED, NOW, "Alex").text("Fishing").number(99).build();
		String egg = EasterEggs.line(Arrays.asList(up, maxed), lookup, ON);
		assertTrue(egg, Arrays.asList(EasterEggLines.SKILL_99).contains(egg));
	}

	@Test
	public void aBigDepositWithAGoldRingStaysLegendary()
	{
		GroupEvent both = GroupEvent.of(GroupEvent.Type.STORAGE_DEPOSIT, NOW, "Alex")
			.items(items(ItemID.COINS, 2_000_000, EasterEggLines.GOLD_RING, 1)).build();
		assertLegend(EasterEggs.line(both, lookup, ON));
	}

	/** One event per meme trigger, with the lines it must pick from. */
	private static Map<GroupEvent, String[]> memes()
	{
		Map<GroupEvent, String[]> m = new java.util.LinkedHashMap<>();
		m.put(level(73), EasterEggLines.LEVEL_73);
		m.put(level(92), EasterEggLines.LEVEL_92);
		m.put(level(67), EasterEggLines.LEVEL_67);
		m.put(level(69), EasterEggLines.LEVEL_69);
		m.put(combat(67), EasterEggLines.LEVEL_67);
		m.put(combat(69), EasterEggLines.LEVEL_69);
		m.put(GroupEvent.of(GroupEvent.Type.MAXED, NOW, "Alex").text("Cooking").number(99).build(),
			EasterEggLines.SKILL_99);
		m.put(GroupEvent.of(GroupEvent.Type.MAXED, NOW, "Alex").text("total").number(2277).build(),
			EasterEggLines.MAXED_TOTAL);
		m.put(GroupEvent.of(GroupEvent.Type.COMBAT_LEVEL, NOW, "Alex").number(126).build(),
			EasterEggLines.COMBAT_126);
		m.put(GroupEvent.of(GroupEvent.Type.TOTAL_LEVEL, NOW, "Alex").number(2000).build(),
			EasterEggLines.TOTAL_2000);
		m.put(GroupEvent.of(GroupEvent.Type.XP_MILESTONE, NOW, "Alex").text("Attack").number(200_000_000L).build(),
			EasterEggLines.XP_200M);
		m.put(quest("Cook's Assistant"), EasterEggLines.COOKS_ASSISTANT);
		m.put(quest("Dragon Slayer I"), EasterEggLines.DRAGON_SLAYER);
		m.put(quest("Recipe for Disaster"), EasterEggLines.RECIPE_FOR_DISASTER);
		m.put(GroupEvent.of(GroupEvent.Type.DEATH, NOW, "Alex").text("TzTok-Jad").location("Mor Ul Rek").build(),
			EasterEggLines.JAD);
		m.put(GroupEvent.of(GroupEvent.Type.DRY_STREAK, NOW, "Alex").text("Vorkath").number(1500).build(),
			EasterEggLines.SIT);
		m.put(GroupEvent.of(GroupEvent.Type.STORAGE_DEPOSIT, NOW, "Alex").items(items(EasterEggLines.GOLD_RING, 1))
			.build(), EasterEggLines.BUYING_GF);
		m.put(pet(), EasterEggLines.PET);
		m.put(deathValue(items(), 0), EasterEggLines.FREE_TRIP);
		return m;
	}

	private static GroupEvent level(int level)
	{
		return GroupEvent.of(GroupEvent.Type.LEVEL_UP, NOW, "Alex").text("Attack").number(level).build();
	}

	private static GroupEvent combat(int level)
	{
		return GroupEvent.of(GroupEvent.Type.COMBAT_LEVEL, NOW, "Alex").number(level).build();
	}

	private static GroupEvent quest(String name)
	{
		return GroupEvent.of(GroupEvent.Type.QUEST, NOW, "Alex").text(name).number(1).build();
	}

	// ---- group storage ----

	@Test
	public void aDepositAtTheLegendValueIsLegendary()
	{
		assertLegend(EasterEggs.line(deposit(1_000_000), lookup, ON));
		assertNull("just under", EasterEggs.line(deposit(999_999), lookup, ON));
	}

	@Test
	public void aWithdrawalAtTheFreeloaderValueIsDetected()
	{
		assertFreeloader(EasterEggs.line(withdrawal(1_000_001), lookup, ON));
		assertFreeloader(EasterEggs.line(withdrawal(1_000_000), lookup, ON));
		assertNull("just under", EasterEggs.line(withdrawal(999_999), lookup, ON));
	}

	/** The Board's live test: Legend and Freeloader both at 10,000, 10K coins in and then out. */
	@Test
	public void tenThousandInAndOutAtTenThousandGetsBothEggs()
	{
		EasterEggs.Settings tenK = new EasterEggs.Settings(true, 10_000, 10_000);
		assertLegend(EasterEggs.line(deposit(10_000), lookup, tenK));
		assertFreeloader(EasterEggs.line(withdrawal(10_000), lookup, tenK));
		assertNull(EasterEggs.line(deposit(9_999), lookup, tenK));
		assertNull(EasterEggs.line(withdrawal(9_999), lookup, tenK));
	}

	@Test
	public void aVisitSummaryUsesBothSides()
	{
		GroupEvent took = GroupEvent.of(GroupEvent.Type.STORAGE_SUMMARY, NOW, "Alex").items(coins(10))
			.taken(coins(2_000_000)).build();
		assertFreeloader(EasterEggs.line(took, lookup, ON));
		GroupEvent gave = GroupEvent.of(GroupEvent.Type.STORAGE_SUMMARY, NOW, "Alex").items(coins(3_000_000))
			.taken(coins(2_000_000)).build();
		assertLegend("gave more than took", EasterEggs.line(gave, lookup, ON));
		GroupEvent atButGaveMore = GroupEvent.of(GroupEvent.Type.STORAGE_SUMMARY, NOW, "Alex")
			.items(coins(1_500_000)).taken(coins(1_000_000)).build();
		assertLegend("took exactly the value but gave more back", EasterEggs.line(atButGaveMore, lookup, ON));
	}

	@Test
	public void aZeroThresholdTurnsThatEggOff()
	{
		EasterEggs.Settings zero = new EasterEggs.Settings(true, 0, 0);
		assertNull(EasterEggs.line(deposit(50_000_000), lookup, zero));
		assertNull(EasterEggs.line(withdrawal(50_000_000), lookup, zero));
	}

	// ---- the pick ----

	@Test
	public void aFixedSeedPicksTheSamePhrasing()
	{
		GroupEvent free = deathValue(items(), 0);
		String first = EasterEggs.line(free, lookup, ON, 42L);
		for (int i = 0; i < 5; i++)
		{
			assertEquals(first, EasterEggs.line(free, lookup, ON, 42L));
		}
		assertEquals("the event's own seed by default", EasterEggs.line(free, lookup, ON, EasterEggs.seed(free)),
			EasterEggs.line(free, lookup, ON));
		Set<String> seen = new HashSet<>();
		for (long seed = 0; seed < 64; seed++)
		{
			seen.add(EasterEggs.line(free, lookup, ON, seed));
		}
		assertEquals("every phrasing gets a turn", new HashSet<>(Arrays.asList(EasterEggLines.FREE_TRIP)), seen);
	}

	@Test
	public void legendAndFreeloaderRotateStablyWithAFixedSeed()
	{
		assertRotates(deposit(1_000_000), EasterEggLines.LEGEND);
		assertRotates(withdrawal(1_000_000), EasterEggLines.FREELOADER);
		assertTrue("several phrasings each", EasterEggLines.LEGEND.length >= 4
			&& EasterEggLines.FREELOADER.length >= 4);
	}

	@Test
	public void anEmojiLineSurvivesTheEmbedAndPlainPayloads()
	{
		int checked = 0;
		for (String egg : EasterEggLines.all())
		{
			if (egg.codePoints().noneMatch(Character::isSupplementaryCodePoint))
			{
				continue;
			}
			checked++;
			GroupEvent in = deposit(1_000_000);
			JsonObject embed = embed(DiscordWebhook.payload(gson, in, lookup, DiscordStyle.EMBED, "", false, egg));
			assertTrue(embed.get("description").getAsString(), embed.get("description").getAsString().endsWith(egg));
			assertTrue("an emoji is a whole surrogate pair", egg.codePoints()
				.noneMatch(c -> Character.getType(c) == Character.SURROGATE));
		}
		assertTrue("the Legend and Freeloader emoji lines are checked", checked >= 2);
	}

	// ---- the post keeps its facts ----

	@Test
	public void theEggGoesUnderTheFactsNotInPlaceOfThem()
	{
		GroupEvent drop = GroupEvent.of(GroupEvent.Type.DROP, NOW, "Alex").text("Vorkath").items(items(WHIP, 1))
			.number(120).build();
		JsonObject embed = embed(DiscordWebhook.payload(gson, drop, lookup, DiscordStyle.EMBED, "", false, "Bonk."));
		assertEquals("Vorkath dropped 1 x Abyssal whip, kill count 120\nBonk.", embed.get("description").getAsString());
		assertEquals("1.5M (1,500,000) gp", embed.getAsJsonArray("fields").get(0).getAsJsonObject().get("value").getAsString());
	}

	@Test
	public void everyLineIsShortAndKind()
	{
		List<String> banned = Arrays.asList("suicide", "kill yourself", "kys", "self-harm", "self harm", "die irl");
		for (String line : EasterEggLines.all())
		{
			assertFalse("empty line", line.trim().isEmpty());
			assertTrue(line, line.length() <= 80);
			for (String word : banned)
			{
				assertFalse(line, line.toLowerCase(Locale.ROOT).contains(word));
			}
		}
		assertTrue("about ten items to start", EasterEggLines.ITEMS.size() >= 10);
	}

	// ---- fixtures ----

	private void assertRotates(GroupEvent e, String[] lines)
	{
		String first = EasterEggs.line(e, lookup, ON, 42L);
		for (int i = 0; i < 5; i++)
		{
			assertEquals(first, EasterEggs.line(e, lookup, ON, 42L));
		}
		Set<String> seen = new HashSet<>();
		for (long seed = 0; seed < 64; seed++)
		{
			seen.add(EasterEggs.line(e, lookup, ON, seed));
		}
		assertEquals("every phrasing gets a turn", new HashSet<>(Arrays.asList(lines)), seen);
	}

	private static void assertLegend(String egg)
	{
		assertLegend(null, egg);
	}

	private static void assertLegend(String why, String egg)
	{
		assertTrue(why + ": " + egg, Arrays.asList(EasterEggLines.LEGEND).contains(egg));
	}

	private static void assertFreeloader(String egg)
	{
		assertTrue(String.valueOf(egg), Arrays.asList(EasterEggLines.FREELOADER).contains(egg));
	}

	private static List<String> rowFor(int id)
	{
		String[] lines = EasterEggLines.ITEMS.get(id);
		assertNotNull("no row for " + id, lines);
		return Arrays.asList(lines);
	}

	private static Map<Integer, Integer> coins(int gp)
	{
		return items(ItemID.COINS, gp);
	}

	private static GroupEvent pet()
	{
		return GroupEvent.of(GroupEvent.Type.PET, NOW, "Alex").build();
	}

	private static GroupEvent deathValue(Map<Integer, Integer> lost, long value)
	{
		return GroupEvent.of(GroupEvent.Type.DEATH_VALUE, NOW, "Alex").items(lost).number(value)
			.location("Lumbridge").detail("gravestone: 15 min").build();
	}

	private static GroupEvent deposit(int gp)
	{
		return GroupEvent.of(GroupEvent.Type.STORAGE_DEPOSIT, NOW, "Alex").items(coins(gp)).build();
	}

	private static GroupEvent withdrawal(int gp)
	{
		return GroupEvent.of(GroupEvent.Type.STORAGE_WITHDRAWAL, NOW, "Alex").items(coins(gp)).build();
	}

	private static JsonObject embed(String json)
	{
		assertNotNull(json);
		return new JsonParser().parse(json).getAsJsonObject().getAsJsonArray("embeds").get(0).getAsJsonObject();
	}

	/** The ids the eggs key on, from the one table that holds them. */
	private static final class ItemID
	{
		static final int SPADE = EasterEggLines.SPADE;
		static final int BONES = EasterEggLines.BONES;
		static final int TWISTED_BOW = EasterEggLines.TWISTED_BOW;
		static final int COINS = 995;
	}

	/** FakeItems plus the items the eggs look at. */
	private static final class Lookup implements ItemLookup
	{
		private final FakeItems base = new FakeItems();
		private final Map<Integer, String> names = new HashMap<>();
		private final Map<Integer, Long> prices = new HashMap<>();

		Lookup()
		{
			add(ItemID.SPADE, "Spade", 3);
			add(CLUE_HARD, "Clue scroll (hard)", 0);
			add(ItemID.BONES, "Bones", 100);
			add(ItemID.TWISTED_BOW, "Twisted bow", 1_500_000_000L);
			add(ItemID.COINS, "Coins", 1);
		}

		private void add(int id, String name, long price)
		{
			names.put(id, name);
			prices.put(id, price);
		}

		@Override
		public String name(int id)
		{
			return names.containsKey(id) ? names.get(id) : base.name(id);
		}

		@Override
		public long price(int id)
		{
			return prices.containsKey(id) ? prices.get(id) : base.price(id);
		}
	}
}
