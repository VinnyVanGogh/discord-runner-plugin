package com.vinnyvangogh.discordrunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Carries GIM Utilities' Discord settings and held digest into Relay, once (docs/contracts/discord-runner-v1.md,
 * "Config migration"). GIM never unsets its keys, and this only ever reads them: each value is written into Relay's
 * own group under the same key name when Relay's is unset, so nothing a user set in Relay is overwritten and a
 * user who never had GIM gets the defaults. Pure over {@link Store}, so the rules are tested.
 */
final class GimMigration
{
	/** GIM Utilities' config group. Read only. */
	static final String GIM_GROUP = "gimutilities";

	/** GIM's install markers for 'Combine level-ups' (its {@code keepCombineWindow}). */
	static final String GIM_COMBINE_CHOSEN = "combineLevelsChosen";
	static final String GIM_ONLINE_STATUS_CHOSEN = "onlineStatusChosen";

	/** RS-profile keys: the day's held digest lines, and when the last digest went. GIM's and Relay's alike. */
	static final String DIGEST_KEY = "digestLines";
	static final String DIGEST_LAST_KEY = "digestLastAt";
	/** RS-profile key in Relay's group: this profile's digest has been looked for in GIM's. */
	static final String DIGEST_MIGRATED_KEY = "digestMigrated";

	/**
	 * The keys copied as they are. Not the retired {@code discordActivitiesUrl}, {@code discordNameActivities} or
	 * {@code discordOnline}; 'Combine level-ups' is handled on its own ({@link #combineLevels}).
	 */
	static final List<String> KEYS = Collections.unmodifiableList(Arrays.asList(
		"discordEnabled",
		"discordWebhookUrl", "discordPosterName", "discordNameMain",
		"discordGroupUrl", "discordPosterOnline", "discordNameGroup",
		"discordDropsUrl", "discordPosterDrops", "discordNameDrops",
		"discordProgressUrl", "discordPosterProgress", "discordNameProgress",
		"discordDeathsUrl", "discordPosterDeaths", "discordNameDeaths",
		"discordStorageUrl", "discordPosterStorage", "discordNameStorage",
		"discordDigestUrl", "discordPosterDigest", "discordNameDigest",
		"discordRepostBoard", "discordGroupPosts", "discordScreenshot", "discordChatShot",
		"discordPickupShot",
		"discordPickupMinutes", "discordGravestoneScreenshot", "discordMention"));

	/** Config reads and writes; RuneLite's {@code ConfigManager} in the plugin, a map in tests. */
	interface Store
	{
		String get(String group, String key);

		void set(String group, String key, String value);

		/** The current RS profile's value; null when none, or when no profile is loaded. */
		String getProfile(String group, String key);

		void setProfile(String group, String key, String value);
	}

	private GimMigration()
	{
	}

	/** Once per install: GIM's Discord settings. Returns how many values were copied. */
	static int settings(Store store)
	{
		if (store.get(DiscordRunnerConfig.GROUP, DiscordRunnerConfig.KEY_MIGRATED) != null)
		{
			return 0;
		}
		int copied = 0;
		for (String key : KEYS)
		{
			copied += copy(store, key) ? 1 : 0;
		}
		copied += combineLevels(store) ? 1 : 0;
		store.set(DiscordRunnerConfig.GROUP, DiscordRunnerConfig.KEY_MIGRATED, "1");
		return copied;
	}

	private static boolean copy(Store store, String key)
	{
		String gim = store.get(GIM_GROUP, key);
		if (gim == null || store.get(DiscordRunnerConfig.GROUP, key) != null)
		{
			return false;
		}
		store.set(DiscordRunnerConfig.GROUP, key, gim);
		return true;
	}

	/**
	 * 'Combine level-ups': GIM's stored value when it has one. A GIM install from before the 60 min default that
	 * never settled its window ({@code combineLevelsChosen} unset, {@code onlineStatusChosen} set) keeps the old
	 * 30, as GIM itself would have ({@link LevelPosts#windowToKeep}).
	 */
	static boolean combineLevels(Store store)
	{
		String key = DiscordRunnerConfig.KEY_COMBINE_LEVELS;
		if (store.get(DiscordRunnerConfig.GROUP, key) != null)
		{
			return false;
		}
		String gim = store.get(GIM_GROUP, key);
		if (gim == null && store.get(GIM_GROUP, GIM_COMBINE_CHOSEN) == null)
		{
			Integer kept = LevelPosts.windowToKeep(store.get(GIM_GROUP, GIM_ONLINE_STATUS_CHOSEN) != null, null);
			gim = kept == null ? null : kept.toString();
		}
		if (gim == null)
		{
			return false;
		}
		store.set(DiscordRunnerConfig.GROUP, key, gim);
		return true;
	}

	/**
	 * Once per RS profile, with one loaded: GIM's held digest lines and last digest time, when Relay holds none
	 * for this profile. True when it looked (a profile was loaded), so the caller can stop asking.
	 */
	static boolean digest(Store store)
	{
		if (store.getProfile(DiscordRunnerConfig.GROUP, DIGEST_MIGRATED_KEY) != null)
		{
			return true;
		}
		String lines = store.getProfile(GIM_GROUP, DIGEST_KEY);
		String last = store.getProfile(GIM_GROUP, DIGEST_LAST_KEY);
		if (lines != null && store.getProfile(DiscordRunnerConfig.GROUP, DIGEST_KEY) == null)
		{
			store.setProfile(DiscordRunnerConfig.GROUP, DIGEST_KEY, Digest.parse(lines).save());
		}
		if (last != null && store.getProfile(DiscordRunnerConfig.GROUP, DIGEST_LAST_KEY) == null)
		{
			store.setProfile(DiscordRunnerConfig.GROUP, DIGEST_LAST_KEY, last);
		}
		store.setProfile(DiscordRunnerConfig.GROUP, DIGEST_MIGRATED_KEY, "1");
		return true;
	}
}
