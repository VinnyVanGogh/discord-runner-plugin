package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Sharing the connections without sharing the webhooks (RUNELITE-621). An export is JSON holding each connection's
 * name, events, poster choice and On switch, plus a one-way SHA-256 hash of its webhook URL, never the URL. An import
 * adds or updates connections by name; where a hash matches the URL of a connection the player already has, that URL
 * is kept, and otherwise the connection comes in with no URL, marked "needs webhook" and off until one is pasted.
 *
 * <p>Pure over its inputs and never logs: an import is untrusted text, and a URL is a secret. Errors name what is
 * wrong with the shape, never quote the text.
 */
final class ConnectionShare
{
	/** The {@code format} an export carries; an import of anything else is refused. */
	static final String FORMAT = "discord-runner-connections";
	static final int VERSION = 1;
	/** The most text an import reads: far above any real export (a few hundred bytes a connection). */
	static final int MAX_CHARS = 64 * 1024;
	/** Deepest nesting an import may have; a real export is three deep. */
	static final int MAX_DEPTH = 6;

	/** What an import did: the next connections, or the error that stopped it (then nothing changed). */
	static final class Result
	{
		final Connections connections;
		final String error;
		final int added;
		final int updated;
		final int needWebhook;
		final int skipped;

		private Result(Connections connections, String error, int added, int updated, int needWebhook, int skipped)
		{
			this.connections = connections;
			this.error = error;
			this.added = added;
			this.updated = updated;
			this.needWebhook = needWebhook;
			this.skipped = skipped;
		}

		static Result failed(Connections unchanged, String error)
		{
			return new Result(unchanged, error, 0, 0, 0, 0);
		}

		boolean ok()
		{
			return error == null;
		}

		/** One line for the player after a good import. */
		String summary()
		{
			String s = "Imported: " + added + " added, " + updated + " updated.";
			if (needWebhook > 0)
			{
				s += " " + needWebhook + (needWebhook == 1 ? " needs" : " need")
					+ " a webhook pasted before " + (needWebhook == 1 ? "it posts." : "they post.");
			}
			if (skipped > 0)
			{
				s += " " + skipped + " skipped.";
			}
			return s;
		}
	}

	private ConnectionShare()
	{
	}

	/** The lower-case hex SHA-256 of the webhook URL as {@link DiscordWebhook#clean} keeps it; empty for no URL. */
	static String hash(String url)
	{
		String cleaned = DiscordWebhook.clean(url);
		if (cleaned.isEmpty())
		{
			return "";
		}
		try
		{
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(cleaned.getBytes("UTF-8"));
			StringBuilder hex = new StringBuilder(64);
			for (byte b : digest)
			{
				hex.append(String.format(Locale.ROOT, "%02x", b));
			}
			return hex.toString();
		}
		catch (NoSuchAlgorithmException | UnsupportedEncodingException e)
		{
			throw new IllegalStateException("SHA-256 and UTF-8 are part of every Java", e);
		}
	}

	private static boolean isHash(String s)
	{
		if (s.length() != 64)
		{
			return false;
		}
		for (int i = 0; i < s.length(); i++)
		{
			if (Character.digit(s.charAt(i), 16) < 0 || s.charAt(i) > 'f')
			{
				return false;
			}
		}
		return true;
	}

	// ---- Export ----

	/** The share text for {@code connections}: pretty JSON, no URL anywhere in it. */
	static String export(Gson gson, Connections connections)
	{
		JsonArray list = new JsonArray();
		for (Connection c : connections.all())
		{
			JsonObject o = new JsonObject();
			o.addProperty("name", c.name());
			o.addProperty("enabled", c.enabled());
			o.addProperty("poster", c.poster().name());
			o.addProperty("customName", c.customName());
			JsonArray events = new JsonArray();
			for (String key : c.events())
			{
				events.add(new JsonPrimitive(key));
			}
			o.add("events", events);
			String hash = hash(c.url());
			if (!hash.isEmpty())
			{
				o.addProperty("webhookSha256", hash);
			}
			list.add(o);
		}
		JsonObject root = new JsonObject();
		root.addProperty("format", FORMAT);
		root.addProperty("version", VERSION);
		root.add("connections", list);
		return gson.newBuilder().setPrettyPrinting().create().toJson(root);
	}

	// ---- Import ----

	/**
	 * {@code current} with the connections in {@code text} added or updated by name. An error (nothing changed) for
	 * text that is empty, too long, too deep, not JSON, not an export, or holds more than {@link Connections#MAX}
	 * connections. An entry with no usable name is skipped and counted. An update keeps the connection's id, and its
	 * own URL when it has one: an import never removes a webhook the player has.
	 */
	static Result importFrom(Gson gson, Connections current, String text)
	{
		if (text == null || text.trim().isEmpty())
		{
			return Result.failed(current, "Paste the exported connections first.");
		}
		if (text.length() > MAX_CHARS)
		{
			return Result.failed(current, "That is too long to be exported connections (over " + MAX_CHARS / 1024
				+ " KB).");
		}
		if (depth(text) > MAX_DEPTH)
		{
			return Result.failed(current, "That is not exported connections: it is nested too deeply.");
		}
		JsonElement root;
		try
		{
			root = gson.fromJson(text, JsonElement.class);
		}
		catch (JsonParseException | IllegalStateException e)
		{
			return Result.failed(current, "That is not valid JSON, so nothing was imported.");
		}
		if (root == null || !root.isJsonObject())
		{
			return Result.failed(current, "That is not exported connections.");
		}
		JsonObject object = root.getAsJsonObject();
		if (!FORMAT.equals(string(object.get("format"))))
		{
			return Result.failed(current, "That is not exported Discord Runner connections.");
		}
		if (!object.has("version") || !object.get("version").isJsonPrimitive()
			|| !object.get("version").getAsJsonPrimitive().isNumber()
			|| object.get("version").getAsDouble() != VERSION)
		{
			return Result.failed(current, "These connections were exported by a different version of Discord Runner.");
		}
		JsonElement listElement = object.get("connections");
		if (listElement == null || !listElement.isJsonArray())
		{
			return Result.failed(current, "That has no list of connections.");
		}
		JsonArray list = listElement.getAsJsonArray();
		if (list.size() > Connections.MAX)
		{
			return Result.failed(current, "That has more than " + Connections.MAX + " connections.");
		}

		Map<String, String> urlByHash = new HashMap<>();
		for (Connection c : current.all())
		{
			String hash = hash(c.url());
			if (!hash.isEmpty())
			{
				urlByHash.put(hash, c.url());
			}
		}

		Connections next = current;
		int added = 0;
		int updated = 0;
		int waiting = 0;
		int skipped = 0;
		for (JsonElement element : list)
		{
			Entry entry = Entry.read(element);
			if (entry == null)
			{
				skipped++;
				continue;
			}
			Connection existing = byName(next, entry.name);
			if (existing == null)
			{
				Connections grown = next.add(entry.name);
				if (grown == next)
				{
					skipped++;
					continue;
				}
				Connection made = grown.all().get(grown.all().size() - 1);
				Connection filled = entry.applyTo(made, urlByHash.get(entry.hash));
				next = grown.replace(filled);
				added++;
				if (filled.needsWebhook())
				{
					waiting++;
				}
			}
			else
			{
				// Keep the player's own webhook; and a blank one of theirs is not switched off by a blank one
				// in the share (nothing was hidden from them, there was just no webhook there either).
				boolean keep = !DiscordWebhook.clean(existing.url()).isEmpty() || entry.hash.isEmpty();
				Connection filled = keep ? entry.applyKeepingUrl(existing)
					: entry.applyTo(existing, urlByHash.get(entry.hash));
				next = next.replace(filled);
				updated++;
				if (filled.needsWebhook())
				{
					waiting++;
				}
			}
		}
		return new Result(next, null, added, updated, waiting, skipped);
	}

	private static Connection byName(Connections connections, String name)
	{
		for (Connection c : connections.all())
		{
			if (c.name().equalsIgnoreCase(name))
			{
				return c;
			}
		}
		return null;
	}

	private static String string(JsonElement e)
	{
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
	}

	/** The deepest bracket nesting outside strings; cheap, so a hostile paste is refused before it is parsed. */
	private static int depth(String text)
	{
		int depth = 0;
		int deepest = 0;
		boolean inString = false;
		for (int i = 0; i < text.length(); i++)
		{
			char ch = text.charAt(i);
			if (inString)
			{
				if (ch == '\\')
				{
					i++;
				}
				else if (ch == '"')
				{
					inString = false;
				}
			}
			else if (ch == '"')
			{
				inString = true;
			}
			else if (ch == '{' || ch == '[')
			{
				deepest = Math.max(deepest, ++depth);
			}
			else if (ch == '}' || ch == ']')
			{
				depth--;
			}
		}
		return deepest;
	}

	/** One imported connection, read defensively: every field is optional except a name. */
	private static final class Entry
	{
		final String name;
		final boolean enabled;
		final DiscordPosterName poster;
		final String customName;
		final Set<String> events;
		/** Lower-case hex, or empty. */
		final String hash;

		private Entry(String name, boolean enabled, DiscordPosterName poster, String customName, Set<String> events,
			String hash)
		{
			this.name = name;
			this.enabled = enabled;
			this.poster = poster;
			this.customName = customName;
			this.events = events;
			this.hash = hash;
		}

		static Entry read(JsonElement element)
		{
			if (element == null || !element.isJsonObject())
			{
				return null;
			}
			JsonObject o = element.getAsJsonObject();
			String name = Connection.clean(string(o.get("name")));
			if (name.isEmpty())
			{
				return null;
			}
			JsonElement on = o.get("enabled");
			boolean enabled = on == null || !on.isJsonPrimitive() || !on.getAsJsonPrimitive().isBoolean()
				|| on.getAsBoolean();
			DiscordPosterName poster = DiscordPosterName.WEBHOOK;
			String posterName = string(o.get("poster"));
			if (posterName != null)
			{
				for (DiscordPosterName p : DiscordPosterName.values())
				{
					if (p.name().equals(posterName))
					{
						poster = p;
					}
				}
			}
			String custom = PosterNames.clean(string(o.get("customName")));
			if (PosterNames.refused(custom))
			{
				custom = "";
			}
			Set<String> known = new LinkedHashSet<>(Connections.allKeys());
			Set<String> events = new LinkedHashSet<>();
			JsonElement list = o.get("events");
			if (list != null && list.isJsonArray())
			{
				for (JsonElement key : list.getAsJsonArray())
				{
					String k = string(key);
					if (k != null && known.contains(k))
					{
						events.add(k);
					}
				}
			}
			String hash = string(o.get("webhookSha256"));
			hash = hash != null && isHash(hash.toLowerCase(Locale.ROOT)) ? hash.toLowerCase(Locale.ROOT) : "";
			return new Entry(name, enabled, poster, custom, events, hash);
		}

		/** {@code base} with this entry's settings; the matched URL when there is one, else blank, off, waiting. */
		Connection applyTo(Connection base, String matchedUrl)
		{
			Connection c = base.withPoster(poster, customName).withEvents(events);
			if (matchedUrl != null)
			{
				return c.withUrl(matchedUrl).withNeedsWebhook(false).withEnabled(enabled);
			}
			return c.withUrl("").withNeedsWebhook(true).withEnabled(false);
		}

		/** {@code base} with this entry's settings, its own webhook and "needs webhook" state left as they are. */
		Connection applyKeepingUrl(Connection base)
		{
			return base.withPoster(poster, customName).withEvents(events).withEnabled(enabled);
		}
	}
}
