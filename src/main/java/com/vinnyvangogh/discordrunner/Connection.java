package com.vinnyvangogh.discordrunner;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * One Discord connection the player named: a webhook, how its posts are signed, whether it is on, and the event
 * kinds routed to it ({@link Connections#allKeys}). Immutable; every {@code with} returns a changed copy, so a
 * snapshot handed to the engine never changes under it.
 *
 * <p>Saved as JSON by {@link Connections#toJson}; the field names are the saved names, so they are frozen like a
 * config key.
 */
final class Connection
{
	/** The longest name the panel accepts. */
	static final int NAME_MAX = 40;

	private final String id;
	private final String name;
	private final String url;
	private final DiscordPosterName poster;
	private final String customName;
	private final boolean enabled;
	private final Set<String> events;
	/** Set by an import that brought no webhook of the player's own; cleared when a URL is pasted. */
	private final boolean needsWebhook;

	Connection(String id, String name, String url, DiscordPosterName poster, String customName, boolean enabled,
		Set<String> events)
	{
		this(id, name, url, poster, customName, enabled, events, false);
	}

	Connection(String id, String name, String url, DiscordPosterName poster, String customName, boolean enabled,
		Set<String> events, boolean needsWebhook)
	{
		this.needsWebhook = needsWebhook;
		this.id = id == null ? "" : id;
		this.name = clean(name);
		this.url = url == null ? "" : url;
		this.poster = poster == null ? DiscordPosterName.WEBHOOK : poster;
		this.customName = customName == null ? "" : customName;
		this.enabled = enabled;
		this.events = events == null ? Collections.emptySet()
			: Collections.unmodifiableSet(new LinkedHashSet<>(events));
	}

	/** A name as the panel keeps it: trimmed, one line, at most {@link #NAME_MAX} characters. */
	static String clean(String name)
	{
		String s = name == null ? "" : name.replaceAll("\\s+", " ").trim();
		return s.length() > NAME_MAX ? s.substring(0, NAME_MAX).trim() : s;
	}

	String id()
	{
		return id;
	}

	String name()
	{
		return name;
	}

	String url()
	{
		return url;
	}

	DiscordPosterName poster()
	{
		return poster;
	}

	String customName()
	{
		return customName;
	}

	boolean enabled()
	{
		return enabled;
	}

	/** Event keys routed here, in a stable order. */
	Set<String> events()
	{
		return events;
	}

	/** True after an import left the webhook blank: the connection is off until the player pastes one. */
	boolean needsWebhook()
	{
		return needsWebhook;
	}

	/** True while it must not post: it needs a webhook and still has none. */
	boolean waiting()
	{
		return needsWebhook && DiscordWebhook.clean(url).isEmpty();
	}

	Connection withName(String value)
	{
		return new Connection(id, value, url, poster, customName, enabled, events, needsWebhook);
	}

	/** A non-blank URL is the webhook the import was waiting for, so the "needs webhook" mark goes. */
	Connection withUrl(String value)
	{
		boolean still = needsWebhook && (value == null || DiscordWebhook.clean(value).isEmpty());
		return new Connection(id, name, value, poster, customName, enabled, events, still);
	}

	Connection withPoster(DiscordPosterName value, String custom)
	{
		return new Connection(id, name, url, value, custom, enabled, events, needsWebhook);
	}

	Connection withEnabled(boolean value)
	{
		return new Connection(id, name, url, poster, customName, value, events, needsWebhook);
	}

	Connection withEvents(Set<String> value)
	{
		return new Connection(id, name, url, poster, customName, enabled, value, needsWebhook);
	}

	Connection withId(String value)
	{
		return new Connection(value, name, url, poster, customName, enabled, events, needsWebhook);
	}

	Connection withNeedsWebhook(boolean value)
	{
		return new Connection(id, name, url, poster, customName, enabled, events, value);
	}

	/**
	 * The {@code username} this connection's posts go out under; null sends none, so the webhook's own shows.
	 * Webhook's own: none. Default name: the connection's name. Custom: the box, or the connection's name when the
	 * box is blank or a name Discord refuses ({@link PosterNames#refused}). A name Discord refuses sends none.
	 */
	String username()
	{
		String chosen;
		switch (poster)
		{
			case CUSTOM:
				String custom = PosterNames.clean(customName);
				chosen = custom.isEmpty() || PosterNames.refused(custom) ? name : custom;
				break;
			case GIM_UTILITIES:
				chosen = name;
				break;
			default:
				return null;
		}
		String cleaned = PosterNames.clean(chosen);
		return cleaned.isEmpty() || PosterNames.refused(cleaned) ? null : cleaned;
	}
}
