package com.vinnyvangogh.discordrunner;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

/**
 * Settings for Discord Runner.
 *
 * <p>The group name and every {@code keyName} below are frozen once a version
 * is live on the Plugin Hub: renaming one silently resets that setting for
 * every user who has it. The keys are the ones GIM Utilities used for the same
 * settings (docs/contracts/discord-runner-v1.md, "Config migration"), so the
 * first run copies each stored value across under the same name
 * ({@link GimMigration}).
 *
 * <p>The webhooks are the player's named connections, edited in the sidebar panel and saved as one JSON value under
 * {@link Connections#KEY}. The seven fixed webhook settings below (URL, poster name, custom name) are kept, hidden,
 * as the source the first run turns into connections (one per URL set) ({@link Connections#fromLegacy}) and are never
 * written again: the old keys stay readable, and nothing is lost.
 *
 * <p>What to post, thresholds, the digest's categories and hour, quiet hours
 * and Easter eggs are the sending plugin's (a group's shared settings) and
 * arrive in its {@code settings} message; they are not here.
 */
@ConfigGroup(DiscordRunnerConfig.GROUP)
public interface DiscordRunnerConfig extends Config
{
	/** Frozen. See the class javadoc. */
	String GROUP = "discord-runner";

	/** Frozen. Set once the GIM Utilities settings and digest have been copied in (or there were none). */
	String KEY_MIGRATED = "migratedFromGim";
	String KEY_COMBINE_LEVELS = "discordCombineLevels";

	@ConfigSection(name = "Discord: connection", description = "The switch. Connections are in the sidebar panel.",
		position = 0)
	String discordConnectionSection = "sectionDiscordConnection";

	@ConfigSection(name = "Discord: how to post", description = "Grouping, screenshots, the live board.",
		position = 1, closedByDefault = true)
	String discordHowSection = "sectionDiscordHow";

	// ---- Discord: connection ----

	@ConfigItem(keyName = "discordEnabled", name = "Post to Discord",
		description = "Post events other plugins send to your connections. Add them in the Discord Runner sidebar"
			+ " panel.", warning = DiscordWebhook.WARNING, section = discordConnectionSection, position = 0)
	default boolean discordEnabled()
	{
		return false;
	}

	/**
	 * The connections as JSON ({@link Connections#toJson}); unset until the first run builds the defaults. Hidden:
	 * the sidebar panel edits it. Secret: it holds webhook URLs, so the config panel never shows it.
	 */
	@ConfigItem(keyName = Connections.KEY, name = "Connections", description = "Edited in the sidebar panel.",
		hidden = true, secret = true, warning = DiscordWebhook.WARNING, section = discordConnectionSection,
		position = 1)
	default String connections()
	{
		return "";
	}

	// The seven fixed webhooks, three rows each: the URL, the poster-name choice, the Custom box. Hidden and read-only
	// since connections: Webhooks.of is the only reader of these keys, to build the defaults once.

	@ConfigItem(keyName = "discordWebhookUrl", name = "Main webhook", description = "Replaced by connections.",
		secret = true, hidden = true, section = discordConnectionSection, position = 2)
	default String discordWebhookUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterName", name = "Main name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 3)
	default DiscordPosterName discordPosterName()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameMain", name = "Main custom name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 4)
	default String discordNameMain()
	{
		return "Town Crier";
	}

	@ConfigItem(keyName = "discordGroupUrl", name = "Online status webhook", description = "Replaced by connections.",
		secret = true, hidden = true, section = discordConnectionSection, position = 5)
	default String discordGroupUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterOnline", name = "Online name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 6)
	default DiscordPosterName discordPosterOnline()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameGroup", name = "Online custom name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 7)
	default String discordNameGroup()
	{
		return "World Hopper";
	}

	@ConfigItem(keyName = "discordDropsUrl", name = "Drops & loot webhook", description = "Replaced by connections.",
		secret = true, hidden = true, section = discordConnectionSection, position = 8)
	default String discordDropsUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterDrops", name = "Drops name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 9)
	default DiscordPosterName discordPosterDrops()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameDrops", name = "Drops custom name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 10)
	default String discordNameDrops()
	{
		return "Party Pete";
	}

	@ConfigItem(keyName = "discordProgressUrl", name = "Progress webhook", description = "Replaced by connections.",
		secret = true, hidden = true, section = discordConnectionSection, position = 11)
	default String discordProgressUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterProgress", name = "Progress name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 12)
	default DiscordPosterName discordPosterProgress()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameProgress", name = "Progress custom name",
		description = "Replaced by connections.", hidden = true, section = discordConnectionSection, position = 13)
	default String discordNameProgress()
	{
		return "Skillcape Seller";
	}

	@ConfigItem(keyName = "discordDeathsUrl", name = "Deaths & danger webhook",
		description = "Replaced by connections.", secret = true, hidden = true, section = discordConnectionSection,
		position = 14)
	default String discordDeathsUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterDeaths", name = "Deaths name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 15)
	default DiscordPosterName discordPosterDeaths()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameDeaths", name = "Deaths custom name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 16)
	default String discordNameDeaths()
	{
		return "Death's Office";
	}

	@ConfigItem(keyName = "discordStorageUrl", name = "Group storage webhook",
		description = "Replaced by connections.", secret = true, hidden = true, section = discordConnectionSection,
		position = 17)
	default String discordStorageUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterStorage", name = "Storage name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 18)
	default DiscordPosterName discordPosterStorage()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameStorage", name = "Storage custom name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 19)
	default String discordNameStorage()
	{
		return "Gielinor Banker";
	}

	@ConfigItem(keyName = "discordDigestUrl", name = "Daily digest webhook", description = "Replaced by connections.",
		secret = true, hidden = true, section = discordConnectionSection, position = 20)
	default String discordDigestUrl()
	{
		return "";
	}

	@ConfigItem(keyName = "discordPosterDigest", name = "Digest name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 21)
	default DiscordPosterName discordPosterDigest()
	{
		return DiscordPosterName.WEBHOOK;
	}

	@ConfigItem(keyName = "discordNameDigest", name = "Digest custom name", description = "Replaced by connections.",
		hidden = true, section = discordConnectionSection, position = 22)
	default String discordNameDigest()
	{
		return "Varrock Herald";
	}

	/** Frozen. Where the Discord Runner icon sits in the sidebar; lower is nearer the top. */
	String KEY_SIDEBAR_POSITION = "sidebarPosition";

	/** Where today's icon sits (the priority it was hard-coded to before this setting). */
	int DEFAULT_SIDEBAR_POSITION = 7;

	@ConfigItem(keyName = KEY_SIDEBAR_POSITION, name = "Sidebar position",
		description = "Where the Discord Runner icon sits in the sidebar. Lower is nearer the top.",
		section = discordConnectionSection, position = 23)
	@Range(min = -99, max = 99)
	default int sidebarPosition()
	{
		return DEFAULT_SIDEBAR_POSITION;
	}

	// ---- Discord: how to post ----

	@ConfigItem(keyName = KEY_COMBINE_LEVELS, name = "Combine level-ups",
		description = "Levels within this many minutes edit one message, a card per skill. 0 is off.",
		section = discordHowSection, position = 0)
	@Range(max = 240)
	@Units(Units.MINUTES)
	default int discordCombineLevels()
	{
		return 60;
	}

	@ConfigItem(keyName = "discordGroupPosts", name = "Group posts (minutes)",
		description = "Same-kind events within this many minutes edit one message, up to 10 cards. Storage shows net"
			+ " totals. 0 is off.", section = discordHowSection, position = 1)
	@Range(max = 240)
	@Units(Units.MINUTES)
	default int discordGroupPosts()
	{
		return 30;
	}

	@ConfigItem(keyName = "discordScreenshot", name = "Attach a screenshot",
		description = "A game screenshot on each post.", section = discordHowSection, position = 3)
	default boolean discordScreenshot()
	{
		return false;
	}

	@ConfigItem(keyName = "discordGravestoneScreenshot", name = "Grave picture",
		description = "For gravestone posts: where you died, where you stand, or none. Needs 'Attach a screenshot'.",
		section = discordHowSection, position = 4)
	default GraveScreenshot discordGravestoneScreenshot()
	{
		return GraveScreenshot.DEATH;
	}

	@ConfigItem(keyName = "discordChatShot", name = "Chat-only events: just the chat",
		description = "Posts that are only a chat line (levels, quests, pets, collection log, deaths...) show a picture"
			+ " of the chat box, not the whole screen. Drops keep the full screen. Falls back to the full screen when"
			+ " the chat is hidden. Needs 'Attach a screenshot'.",
		section = discordHowSection, position = 5)
	default boolean discordChatShot()
	{
		return true;
	}

	@ConfigItem(keyName = "discordPickupShot", name = "Add picked-up screenshot",
		description = "Your drop posts get a second screenshot once you pick the drop up, so the inventory shows it."
			+ " The post goes on its own, not in a grouped message. Needs 'Attach a screenshot'.",
		section = discordHowSection, position = 6)
	default boolean discordPickupShot()
	{
		return false;
	}

	@ConfigItem(keyName = "discordPickupMinutes", name = "Pickup wait (minutes)",
		description = "How long after a drop posts a pickup still adds the second screenshot.",
		section = discordHowSection, position = 7)
	@Range(min = 1, max = 30)
	@Units(Units.MINUTES)
	default int discordPickupMinutes()
	{
		return 5;
	}

	@ConfigItem(keyName = "discordMention", name = "Mention for big events",
		description = "Pinged on pets, 99s, max and Hardcore lives, e.g. <@&role id>.", section = discordHowSection,
		position = 8)
	default String discordMention()
	{
		return "";
	}

	@ConfigItem(keyName = "discordRepostBoard", name = "Repost board daily",
		description = "Live board: after midnight, repost it at the bottom and delete the old one.",
		section = discordHowSection, position = 9)
	default boolean discordRepostBoard()
	{
		return true;
	}

	@ConfigItem(keyName = "discordDigestHideRoundTrips", name = "Hide storage round trips",
		description = "Daily digest: leave out items taken from group storage and put back the same day.",
		section = discordHowSection, position = 9)
	default boolean discordDigestHideRoundTrips()
	{
		return false;
	}
}
