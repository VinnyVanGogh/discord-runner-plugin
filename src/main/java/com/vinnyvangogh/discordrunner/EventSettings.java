package com.vinnyvangogh.discordrunner;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The sender's event settings at one moment, as its {@code settings} message carried them: which kinds post, the
 * digest, and the thresholds the merges read. Built by hand in tests.
 */
final class EventSettings
{
	/** Everything off: what a fresh install, and the plugin before startUp, sees. */
	static final EventSettings OFF = new EventSettings(EnumSet.noneOf(GroupEvent.Type.class),
		EnumSet.noneOf(GroupEvent.Type.class), Long.MAX_VALUE, Long.MAX_VALUE, 99, 365, false, 0, 100, 5,
		EnumSet.noneOf(GroupEvent.Category.class), 20, 1, EnumSet.noneOf(GroupEvent.Type.class), false);

	final Set<GroupEvent.Type> discord;
	final Set<GroupEvent.Type> overlay;
	final long dropMin;
	final long storageMin;
	final int levelMin;
	final int backAfterDays;
	/** "Share group events": members' non-drop events are taken in, and ours sent. */
	final boolean share;
	final long clueMin;
	/** A kill count milestone every this many kills; 0 for none. */
	final int kcEvery;
	final int graveWarnMinutes;
	/**
	 * Categories with a once-a-day summary post. In addition to the instant
	 * posts, never instead of them: a category's digest lists every event of
	 * it, ticked for instant posting or not.
	 */
	final Set<GroupEvent.Category> digest;
	final int digestHour;
	/**
	 * The sidebar Log takes every kind (Board 2026-11-10), so every kind is
	 * detected while the plugin runs. False only in {@link #OFF}.
	 */
	final boolean log;
	/** "Post every N levels": a level up counts only when its level is a multiple of this (99 always counts). */
	final int levelEvery;
	/** This member's own "don't post" kinds: kept out of the digest as well as the instant posts. */
	final Set<GroupEvent.Type> noPost;

	EventSettings(Set<GroupEvent.Type> discord, Set<GroupEvent.Type> overlay, long dropMin, long storageMin,
		int levelMin, int backAfterDays, boolean share)
	{
		this(discord, overlay, dropMin, storageMin, levelMin, backAfterDays, share, 0, 100, 5,
			EnumSet.noneOf(GroupEvent.Category.class), 20);
	}

	EventSettings(Set<GroupEvent.Type> discord, Set<GroupEvent.Type> overlay, long dropMin, long storageMin,
		int levelMin, int backAfterDays, boolean share, long clueMin, int kcEvery, int graveWarnMinutes,
		Set<GroupEvent.Category> digest, int digestHour)
	{
		this(discord, overlay, dropMin, storageMin, levelMin, backAfterDays, share, clueMin, kcEvery,
			graveWarnMinutes, digest, digestHour, 1, EnumSet.noneOf(GroupEvent.Type.class), true);
	}

	private EventSettings(Set<GroupEvent.Type> discord, Set<GroupEvent.Type> overlay, long dropMin, long storageMin,
		int levelMin, int backAfterDays, boolean share, long clueMin, int kcEvery, int graveWarnMinutes,
		Set<GroupEvent.Category> digest, int digestHour, int levelEvery, Set<GroupEvent.Type> noPost, boolean log)
	{
		this.log = log;
		this.levelEvery = Math.max(1, levelEvery);
		this.noPost = Collections.unmodifiableSet(copy(noPost));
		this.clueMin = Math.max(0, clueMin);
		this.kcEvery = Math.max(0, kcEvery);
		this.graveWarnMinutes = Math.max(1, Math.min(14, graveWarnMinutes));
		this.digest = Collections.unmodifiableSet(digest.isEmpty()
			? EnumSet.noneOf(GroupEvent.Category.class) : EnumSet.copyOf(digest));
		this.digestHour = Math.max(0, Math.min(23, digestHour));
		this.discord = Collections.unmodifiableSet(copy(discord));
		this.overlay = Collections.unmodifiableSet(copy(overlay));
		this.dropMin = Math.max(0, dropMin);
		this.storageMin = Math.max(0, storageMin);
		this.levelMin = levelMin;
		this.backAfterDays = Math.max(1, backAfterDays);
		this.share = share;
	}

	private static Set<GroupEvent.Type> copy(Set<GroupEvent.Type> types)
	{
		return types.isEmpty() ? EnumSet.noneOf(GroupEvent.Type.class) : EnumSet.copyOf(types);
	}

	/**
	 * The contract's {@code settings} message (docs/contracts/discord-runner-v1.md): the kinds ticked for Discord,
	 * the digest's categories and hour, and the thresholds. The sender already applied the group's settings and
	 * the member's opt-outs, so nothing here is per member. Unknown kind or category names are skipped, so a newer
	 * sender's kinds do not break an older Relay.
	 */
	static EventSettings fromMessage(Map<String, Object> data)
	{
		Set<GroupEvent.Type> discord = EnumSet.noneOf(GroupEvent.Type.class);
		for (String name : RelayContract.strings(data.get("discordTypes")))
		{
			GroupEvent.Type t = RelayContract.enumOf(GroupEvent.Type.class, name);
			if (t != null)
			{
				discord.add(t);
			}
		}
		Set<GroupEvent.Category> digest = EnumSet.noneOf(GroupEvent.Category.class);
		for (String name : RelayContract.strings(data.get("digestCategories")))
		{
			GroupEvent.Category c = RelayContract.enumOf(GroupEvent.Category.class, name);
			if (c != null)
			{
				digest.add(c);
			}
		}
		return new EventSettings(discord, EnumSet.noneOf(GroupEvent.Type.class),
			RelayContract.number(data.get("dropMin"), 0), RelayContract.number(data.get("storageMin"), 0), 0, 1,
			false, RelayContract.number(data.get("clueMin"), 0), 0, 5, digest,
			(int) RelayContract.number(data.get("digestHour"), 20), 1, EnumSet.noneOf(GroupEvent.Type.class), true);
	}

	/** A copy with other level-up thresholds. */
	EventSettings levels(int min, int every)
	{
		return new EventSettings(discord, overlay, dropMin, storageMin, min, backAfterDays, share, clueMin, kcEvery,
			graveWarnMinutes, digest, digestHour, every, noPost, log);
	}

	/** Discord, the overlay or the digest wants this kind. */
	boolean wants(GroupEvent.Type type)
	{
		return discord.contains(type) || overlay.contains(type) || digests(type);
	}

	/** Worth detecting: the Log takes every kind, so any settings but {@link #OFF} detect all of them. */
	boolean detects(GroupEvent.Type type)
	{
		return log || wants(type);
	}

	/** This kind goes in its category's daily digest. The weekly recap is a post of its own. */
	boolean digests(GroupEvent.Type type)
	{
		return type != GroupEvent.Type.WEEKLY_RECAP && digest.contains(type.category) && !noPost.contains(type);
	}
}
