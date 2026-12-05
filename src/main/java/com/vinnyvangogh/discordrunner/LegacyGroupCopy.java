package com.vinnyvangogh.discordrunner;

import java.util.List;

/**
 * The plugin was called Discord Relay before it reached the Plugin Hub. This copies that name's config group into
 * {@link DiscordRunnerConfig#GROUP} once, so the settings already on a test profile survive the rename. Copy only:
 * the old group is read and never written or deleted, and a value already set in the new group is never replaced.
 * The one place in src/main that may name the old group and data directory (RenameCompletenessTest).
 */
final class LegacyGroupCopy
{
	/** The pre-rename config group. Read only. */
	static final String OLD_GROUP = "discord-relay";

	/** The pre-rename plugin data directory, a sibling of the current one. Read only. */
	static final String OLD_DIR = "discord-relay";

	/** Set in the new group once its settings have been copied (or there were none). */
	static final String KEY_COPIED = "copiedFromOldGroup";

	/** RS-profile key in the new group: this profile's digest keys have been looked for in the old group. */
	static final String DIGEST_COPIED_KEY = "digestCopiedFromOldGroup";

	/** {@link GimMigration.Store} plus the one thing a copy needs: every key stored under a group. */
	interface Store extends GimMigration.Store
	{
		/** The key names (without the group) stored under {@code group}. */
		List<String> keys(String group);
	}

	private LegacyGroupCopy()
	{
	}

	/** Once per install. Returns how many values were copied. */
	static int settings(Store store)
	{
		if (store.get(DiscordRunnerConfig.GROUP, KEY_COPIED) != null)
		{
			return 0;
		}
		int copied = 0;
		for (String key : store.keys(OLD_GROUP))
		{
			String old = store.get(OLD_GROUP, key);
			if (old != null && store.get(DiscordRunnerConfig.GROUP, key) == null)
			{
				store.set(DiscordRunnerConfig.GROUP, key, old);
				copied++;
			}
		}
		store.set(DiscordRunnerConfig.GROUP, KEY_COPIED, "1");
		return copied;
	}

	/** Once per RS profile, with one loaded: the old group's held digest lines and last digest time. */
	static boolean digest(Store store)
	{
		if (store.getProfile(DiscordRunnerConfig.GROUP, DIGEST_COPIED_KEY) != null)
		{
			return true;
		}
		copyProfile(store, GimMigration.DIGEST_KEY);
		copyProfile(store, GimMigration.DIGEST_LAST_KEY);
		store.setProfile(DiscordRunnerConfig.GROUP, DIGEST_COPIED_KEY, "1");
		return true;
	}

	private static void copyProfile(Store store, String key)
	{
		String old = store.getProfile(OLD_GROUP, key);
		if (old != null && store.getProfile(DiscordRunnerConfig.GROUP, key) == null)
		{
			store.setProfile(DiscordRunnerConfig.GROUP, key, old);
		}
	}
}
