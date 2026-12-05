package com.vinnyvangogh.discordrunner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** The pre-rename config group copied into the new one once, copy only, never overwriting. */
public class LegacyGroupCopyTest
{
	private static final String OLD = LegacyGroupCopy.OLD_GROUP;
	private static final String NEW = DiscordRunnerConfig.GROUP;

	private static final class MapStore implements LegacyGroupCopy.Store
	{
		final Map<String, String> config = new HashMap<>();
		final Map<String, String> profile = new HashMap<>();
		int oldWrites;

		@Override
		public String get(String group, String key)
		{
			return config.get(group + "." + key);
		}

		@Override
		public void set(String group, String key, String value)
		{
			oldWrites += OLD.equals(group) ? 1 : 0;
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
			oldWrites += OLD.equals(group) ? 1 : 0;
			profile.put(group + "." + key, value);
		}

		@Override
		public List<String> keys(String group)
		{
			List<String> keys = new ArrayList<>();
			for (String k : config.keySet())
			{
				if (k.startsWith(group + "."))
				{
					keys.add(k.substring(group.length() + 1));
				}
			}
			return keys;
		}
	}

	// ---- Adversarial first ----

	@Test
	public void newGroupsOwnValueIsNeverOverwritten()
	{
		MapStore s = new MapStore();
		s.config.put(OLD + ".discordWebhookUrl", "https://discord.com/api/webhooks/1/old");
		s.config.put(NEW + ".discordWebhookUrl", "https://discord.com/api/webhooks/2/new");
		LegacyGroupCopy.settings(s);
		assertEquals("https://discord.com/api/webhooks/2/new", s.config.get(NEW + ".discordWebhookUrl"));
	}

	@Test
	public void oldGroupIsNeverWrittenOrDeleted()
	{
		MapStore s = new MapStore();
		s.config.put(OLD + ".discordEnabled", "true");
		s.profile.put(OLD + "." + GimMigration.DIGEST_KEY, "DROPS\tAlex: a whip\n");
		LegacyGroupCopy.settings(s);
		LegacyGroupCopy.digest(s);
		assertEquals(0, s.oldWrites);
		assertEquals("true", s.config.get(OLD + ".discordEnabled"));
		assertEquals("DROPS\tAlex: a whip\n", s.profile.get(OLD + "." + GimMigration.DIGEST_KEY));
	}

	@Test
	public void runsOnlyOnce()
	{
		MapStore s = new MapStore();
		s.config.put(OLD + ".discordEnabled", "true");
		assertEquals(1, LegacyGroupCopy.settings(s));
		s.config.remove(NEW + ".discordEnabled");
		s.config.put(OLD + ".discordMention", "x");
		assertEquals(0, LegacyGroupCopy.settings(s));
		assertNull(s.config.get(NEW + ".discordEnabled"));
		assertNull(s.config.get(NEW + ".discordMention"));
	}

	@Test
	public void nothingToCopyStillMarksDone()
	{
		MapStore s = new MapStore();
		assertEquals(0, LegacyGroupCopy.settings(s));
		assertEquals("1", s.config.get(NEW + "." + LegacyGroupCopy.KEY_COPIED));
	}

	// ---- Then the happy path ----

	@Test
	public void copiesEveryOldKeyIntoTheNewGroup()
	{
		MapStore s = new MapStore();
		s.config.put(OLD + ".discordEnabled", "true");
		s.config.put(OLD + ".discordWebhookUrl", "https://discord.com/api/webhooks/1/old");
		s.config.put(OLD + "." + DiscordRunnerConfig.KEY_MIGRATED, "1");
		assertEquals(3, LegacyGroupCopy.settings(s));
		assertEquals("true", s.config.get(NEW + ".discordEnabled"));
		assertEquals("https://discord.com/api/webhooks/1/old", s.config.get(NEW + ".discordWebhookUrl"));
		assertEquals("1", s.config.get(NEW + "." + DiscordRunnerConfig.KEY_MIGRATED));
	}

	@Test
	public void copiedValuesWinOverGimsAfterwards()
	{
		MapStore s = new MapStore();
		s.config.put(OLD + ".discordWebhookUrl", "https://discord.com/api/webhooks/1/old");
		s.config.put(GimMigration.GIM_GROUP + ".discordWebhookUrl", "https://discord.com/api/webhooks/3/gim");
		LegacyGroupCopy.settings(s);
		GimMigration.settings(s);
		assertEquals("https://discord.com/api/webhooks/1/old", s.config.get(NEW + ".discordWebhookUrl"));
	}

	@Test
	public void digestIsCopiedOncePerProfileWithoutOverwriting()
	{
		MapStore s = new MapStore();
		s.profile.put(OLD + "." + GimMigration.DIGEST_KEY, "old lines");
		s.profile.put(OLD + "." + GimMigration.DIGEST_LAST_KEY, "111");
		s.profile.put(NEW + "." + GimMigration.DIGEST_LAST_KEY, "999");
		assertTrue(LegacyGroupCopy.digest(s));
		assertEquals("old lines", s.profile.get(NEW + "." + GimMigration.DIGEST_KEY));
		assertEquals("999", s.profile.get(NEW + "." + GimMigration.DIGEST_LAST_KEY));
		s.profile.remove(NEW + "." + GimMigration.DIGEST_KEY);
		assertTrue(LegacyGroupCopy.digest(s));
		assertNull(s.profile.get(NEW + "." + GimMigration.DIGEST_KEY));
	}
}
