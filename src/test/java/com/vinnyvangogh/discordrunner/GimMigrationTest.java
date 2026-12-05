package com.vinnyvangogh.discordrunner;

import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** GIM Utilities' Discord settings and held digest carried into Relay once, never overwriting Relay's own. */
public class GimMigrationTest
{
	private static final String GIM = GimMigration.GIM_GROUP;
	private static final String RELAY = DiscordRunnerConfig.GROUP;

	/** Config as a map; the profile half is one loaded RS profile. Records writes to GIM's group. */
	private static final class MapStore implements GimMigration.Store
	{
		final Map<String, String> config = new HashMap<>();
		final Map<String, String> profile = new HashMap<>();
		int gimWrites;

		@Override
		public String get(String group, String key)
		{
			return config.get(group + "." + key);
		}

		@Override
		public void set(String group, String key, String value)
		{
			gimWrites += GIM.equals(group) ? 1 : 0;
			config.put(group + "." + key, value);
		}

		@Override
		public String getProfile(String group, String key)
		{
			return profile.get(group + "." + key);
		}

		@Override
		public void setProfile(String group, String key, String value)
		{
			gimWrites += GIM.equals(group) ? 1 : 0;
			profile.put(group + "." + key, value);
		}
	}

	// ---- Adversarial first ----

	@Test
	public void gimsSettingsAreNeverWritten()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + ".discordWebhookUrl", "https://discord.com/api/webhooks/1/a");
		s.profile.put(GIM + "." + GimMigration.DIGEST_KEY, "DROPS\tAlex: a whip\n");
		GimMigration.settings(s);
		GimMigration.digest(s);
		assertEquals(0, s.gimWrites);
		assertEquals("https://discord.com/api/webhooks/1/a", s.config.get(GIM + ".discordWebhookUrl"));
	}

	@Test
	public void relaysOwnValueIsNeverOverwritten()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + ".discordWebhookUrl", "https://discord.com/api/webhooks/1/gim");
		s.config.put(RELAY + ".discordWebhookUrl", "https://discord.com/api/webhooks/2/relay");
		GimMigration.settings(s);
		assertEquals("https://discord.com/api/webhooks/2/relay", s.config.get(RELAY + ".discordWebhookUrl"));
	}

	@Test
	public void itRunsOnceSoALaterClearIsKept()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + ".discordEnabled", "true");
		assertEquals(1, GimMigration.settings(s));
		// The user turns posting off in Relay (RuneLite unsets a key set back to its default).
		s.config.remove(RELAY + ".discordEnabled");
		assertEquals(0, GimMigration.settings(s));
		assertNull(s.config.get(RELAY + ".discordEnabled"));
	}

	@Test
	public void retiredKeysAreNotCarried()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + ".discordActivitiesUrl", "https://discord.com/api/webhooks/3/old");
		s.config.put(GIM + ".discordNameActivities", "Old");
		s.config.put(GIM + ".discordOnline", "true");
		GimMigration.settings(s);
		assertNull(s.config.get(RELAY + ".discordActivitiesUrl"));
		assertNull(s.config.get(RELAY + ".discordNameActivities"));
		assertNull(s.config.get(RELAY + ".discordOnline"));
		assertEquals("1", s.config.get(RELAY + "." + DiscordRunnerConfig.KEY_MIGRATED));
	}

	@Test
	public void aFreshInstallWithoutGimCopiesNothing()
	{
		MapStore s = new MapStore();
		assertEquals(0, GimMigration.settings(s));
		assertEquals("1", s.config.get(RELAY + "." + DiscordRunnerConfig.KEY_MIGRATED));
		assertNull(s.config.get(RELAY + "." + DiscordRunnerConfig.KEY_COMBINE_LEVELS));
	}

	// ---- What is carried ----

	@Test
	public void everyMigratedKeyIsARelaySetting() throws Exception
	{
		for (String key : GimMigration.KEYS)
		{
			boolean found = false;
			for (java.lang.reflect.Method m : DiscordRunnerConfig.class.getMethods())
			{
				net.runelite.client.config.ConfigItem item = m.getAnnotation(net.runelite.client.config.ConfigItem.class);
				found |= item != null && item.keyName().equals(key);
			}
			assertTrue(key + " has a Relay @ConfigItem under the same key", found);
		}
	}

	@Test
	public void theSevenWebhooksAndTheirNamesCarryAcross()
	{
		MapStore s = new MapStore();
		for (String key : GimMigration.KEYS)
		{
			s.config.put(GIM + "." + key, "v-" + key);
		}
		GimMigration.settings(s);
		for (String key : GimMigration.KEYS)
		{
			assertEquals(key, "v-" + key, s.config.get(RELAY + "." + key));
		}
	}

	@Test
	public void combineLevelsKeepsGimsValue()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + "." + DiscordRunnerConfig.KEY_COMBINE_LEVELS, "15");
		GimMigration.settings(s);
		assertEquals("15", s.config.get(RELAY + "." + DiscordRunnerConfig.KEY_COMBINE_LEVELS));
	}

	@Test
	public void anOldGimInstallThatNeverSettledItsWindowKeepsThirty()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + "." + GimMigration.GIM_ONLINE_STATUS_CHOSEN, "1");
		GimMigration.settings(s);
		assertEquals("30", s.config.get(RELAY + "." + DiscordRunnerConfig.KEY_COMBINE_LEVELS));
	}

	@Test
	public void aSettledGimInstallOnTheDefaultGetsRelaysDefault()
	{
		MapStore s = new MapStore();
		s.config.put(GIM + "." + GimMigration.GIM_ONLINE_STATUS_CHOSEN, "1");
		s.config.put(GIM + "." + GimMigration.GIM_COMBINE_CHOSEN, "1");
		GimMigration.settings(s);
		assertNull(s.config.get(RELAY + "." + DiscordRunnerConfig.KEY_COMBINE_LEVELS));
	}

	@Test
	public void theHeldDigestAndItsLastTimeCarryOncePerProfile()
	{
		MapStore s = new MapStore();
		s.profile.put(GIM + "." + GimMigration.DIGEST_KEY, "DROPS\tAlex: a whip\nNOT_A_CATEGORY\tx\n");
		s.profile.put(GIM + "." + GimMigration.DIGEST_LAST_KEY, "1700000000000");
		assertTrue(GimMigration.digest(s));
		assertEquals("DROPS\tAlex: a whip\n", s.profile.get(RELAY + "." + GimMigration.DIGEST_KEY));
		assertEquals("1700000000000", s.profile.get(RELAY + "." + GimMigration.DIGEST_LAST_KEY));

		// Relay's digest moves on; a second look never brings GIM's lines back.
		s.profile.put(RELAY + "." + GimMigration.DIGEST_KEY, "");
		GimMigration.digest(s);
		assertEquals("", s.profile.get(RELAY + "." + GimMigration.DIGEST_KEY));
	}

	@Test
	public void relaysOwnDigestIsKept()
	{
		MapStore s = new MapStore();
		s.profile.put(GIM + "." + GimMigration.DIGEST_KEY, "DROPS\tAlex: gim\n");
		s.profile.put(RELAY + "." + GimMigration.DIGEST_KEY, "DROPS\tAlex: relay\n");
		GimMigration.digest(s);
		assertEquals("DROPS\tAlex: relay\n", s.profile.get(RELAY + "." + GimMigration.DIGEST_KEY));
	}

	@Test
	public void theSavedDigestIsBoundedWhateverTheSenderSends()
	{
		Digest d = new Digest();
		StringBuilder huge = new StringBuilder();
		for (int i = 0; i < 10_000; i++)
		{
			huge.append('x');
		}
		Map<Integer, Integer> items = new HashMap<>();
		for (int i = 1; i <= 500; i++)
		{
			items.put(2_000_000_000 + i, Integer.MAX_VALUE);
		}
		int perCategory = Digest.MAX_LINES * 3;
		for (GroupEvent.Type t : new GroupEvent.Type[]{GroupEvent.Type.DROP, GroupEvent.Type.DEATH,
			GroupEvent.Type.STORAGE_SUMMARY, GroupEvent.Type.LEVEL_UP, GroupEvent.Type.BACK,
			GroupEvent.Type.SLAYER})
		{
			for (int i = 0; i < perCategory; i++)
			{
				d.add(GroupEvent.of(t, Long.MAX_VALUE, huge + "\t\n" + i).text(huge.toString()).items(items)
					.taken(items).number(Long.MAX_VALUE).previous(Long.MAX_VALUE).build(), huge + "\t\n" + i);
			}
		}
		String saved = d.save();
		int categories = GroupEvent.Category.values().length;
		// Each row: the line, the member and the text clipped, and at most 60 items twice at 22 characters, 30
		// characters of numbers and codes and ten separators.
		int row = Digest.MAX_LINE + 2 * GroupEvent.MAX_TEXT + 2 * GroupEvent.MAX_REQUEST_ITEMS * 22 + 30 + 10 + 12;
		assertTrue(saved.length() + " characters", saved.length() <= categories * Digest.MAX_LINES * row);
		assertEquals(categories * Digest.MAX_LINES, saved.split("\n").length);
		assertEquals(Digest.MAX_LINES, Digest.parse(saved).drain(GroupEvent.Category.DROPS).size());
	}

	@Test
	public void aRequestKeepsSixtyItemsAndADropForty()
	{
		Map<Integer, Integer> many = new HashMap<>();
		for (int i = 1; i <= 80; i++)
		{
			many.put(i, 1);
		}
		assertEquals(GroupEvent.MAX_REQUEST_ITEMS,
			GroupEvent.of(GroupEvent.Type.REQUEST, 1, "Alex").text("Raid").items(many).build().items.size());
		assertEquals(GroupEvent.MAX_DROP_ITEMS,
			GroupEvent.of(GroupEvent.Type.DROP, 1, "Alex").text("Vorkath").items(many).build().items.size());
	}
}
