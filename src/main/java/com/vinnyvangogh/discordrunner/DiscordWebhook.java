package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What a Discord webhook post says, and where it goes. Pure: building the
 * JSON needs no network, so its shape is tested.
 *
 * <p>Payload fields follow Discord's "Execute Webhook" endpoint
 * ({@code content}, {@code username}, {@code embeds}, {@code allowed_mentions};
 * a file goes in a multipart form beside {@code payload_json}). Item icons are
 * RuneLite's static item cache, the URL Dink uses
 * ({@code https://static.runelite.net/cache/item/icon/<id>.png},
 * pajlads/DinkPlugin {@code ItemUtils.ITEM_CACHE_BASE_URL}), at the stack's own
 * pile ({@link StackIcons}). Amounts read "450K (450,001)" ({@link Amounts#BOTH}).
 */
final class DiscordWebhook
{
	/** The third-party-server warning AGENTS.md asks for on a setting that sends anything off the client. */
	static final String WARNING = "This feature submits your IP address to a 3rd-party server not controlled or"
		+ " verified by RuneLite developers";
	static final String USERNAME = "Discord Runner";
	static final String SCREENSHOT = "screenshot.png";
	/** The second picture of a drop's post: the inventory once it was picked up. */
	static final String PICKUP = "pickup.png";
	/** Discord refuses {@code content} over 2,000 characters; a plain grouped message stops short of it. */
	static final int MAX_DIGEST = 1_900;
	static final String ICON = "https://static.runelite.net/cache/item/icon/%d.png";
	/** discord.com (and the old discordapp.com, and the ptb/canary clients' hosts), /api/webhooks/id/token. */
	private static final Pattern URL = Pattern.compile(
		"^https://(?:(?:ptb|canary)\\.)?discord(?:app)?\\.com/api/webhooks/\\d+/[A-Za-z0-9_-]+/?$");

	/** Quotes a pasted link may come wrapped in: straight, backtick and curly. */
	private static final String QUOTES = "\"'`“”‘’";

	private DiscordWebhook()
	{
	}

	/** A post's footer: the sending plugin's name when the event carried one, else "Discord Runner". */
	static String footer(String sender)
	{
		return sender == null || sender.trim().isEmpty() ? USERNAME : sender.trim();
	}

	/** {@link #footer(String)}, with the note on a post made from a game broadcast. */
	private static String footer(String sender, boolean broadcast)
	{
		return broadcast ? footer(sender) + " · " + GimText.BROADCAST_SOURCE : footer(sender);
	}

	static boolean valid(String url)
	{
		return URL.matcher(clean(url)).matches();
	}

	/**
	 * The field as typed, without surrounding whitespace or quotes: a link
	 * pasted with its quotes, straight or curly, is the common mistake. Empty
	 * for null.
	 */
	static String clean(String url)
	{
		String s = url == null ? "" : url.trim();
		while (s.length() >= 2 && QUOTES.indexOf(s.charAt(0)) >= 0 && QUOTES.indexOf(s.charAt(s.length() - 1)) >= 0)
		{
			s = s.substring(1, s.length() - 1).trim();
		}
		return s;
	}

	/** Sets {@code allowed_mentions}: role and user pings only when {@code ping}, otherwise nobody. */
	static void allowMentions(JsonObject o, boolean ping)
	{
		JsonObject allowed = new JsonObject();
		JsonArray parse = new JsonArray();
		if (ping)
		{
			parse.add("roles");
			parse.add("users");
		}
		allowed.add("parse", parse);
		o.add("allowed_mentions", allowed);
	}

	/** One event's post text; see {@link #words(DiscordMerge.Post, String)}. */
	static String words(GroupEvent e, ItemLookup lookup, String egg)
	{
		return words(DiscordMerge.single(e, lookup), egg);
	}

	/**
	 * What the post's description says: the lead's line, then the Easter egg under it. A death that cost 0 gp has
	 * no value line, so it says only the egg, or is null (nothing to post) when there is no egg.
	 */
	static String words(DiscordMerge.Post post, String egg)
	{
		String extra = egg == null || egg.trim().isEmpty() ? null : egg.trim();
		if (EasterEggs.nothingLost(post.lead))
		{
			return extra;
		}
		return extra == null ? post.description : post.description + "\n" + extra;
	}

	/** The JSON body ({@code payload_json} when a screenshot is attached), without an Easter egg. */
	static String payload(Gson gson, GroupEvent e, ItemLookup items, DiscordStyle style, String mention,
		boolean screenshot)
	{
		return payload(gson, e, items, style, mention, screenshot, null);
	}

	/** One event's post; null when there is nothing to post. */
	static String payload(Gson gson, GroupEvent e, ItemLookup items, DiscordStyle style, String mention,
		boolean screenshot, String egg)
	{
		// "450K (450,001)": the game's words, and nothing lost (Board 2026-11-10).
		ItemLookup lookup = Amounts.BOTH.words(items);
		return payload(gson, DiscordMerge.single(e, lookup), lookup, style, mention, screenshot, egg);
	}

	static String payload(Gson gson, DiscordMerge.Post post, ItemLookup lookup, DiscordStyle style, String mention,
		boolean screenshot)
	{
		return payload(gson, post, lookup, style, mention, screenshot, null);
	}

	/**
	 * One moment's post: its lead event's title and line, the other events' lines as fields, and the Easter egg
	 * under the line. {@code lookup} already words amounts the Discord way ({@link Amounts#BOTH}), as the post's
	 * text was built with it. Null when there is nothing to post.
	 */
	static String payload(Gson gson, DiscordMerge.Post post, ItemLookup lookup, DiscordStyle style, String mention,
		boolean screenshot, String egg)
	{
		return payload(gson, post, lookup, style, mention, screenshot, egg, USERNAME);
	}

	/**
	 * {@link #payload(Gson, DiscordMerge.Post, ItemLookup, DiscordStyle, String, boolean, String)} under
	 * {@code username}; null sends none, so Discord shows the webhook's own name and avatar ({@link PosterNames}).
	 * The footer says the sending plugin's name, or "Discord Runner", whatever the name.
	 */
	static String payload(Gson gson, DiscordMerge.Post post, ItemLookup lookup, DiscordStyle style, String mention,
		boolean screenshot, String egg, String username)
	{
		String words = words(post, egg);
		if (words == null)
		{
			return null;
		}
		JsonObject o = poster(username);
		String tag = post.big && mention != null && !mention.trim().isEmpty() ? mention.trim() : "";
		// Only the configured mention may ping; a member or item name can never.
		allowMentions(o, !tag.isEmpty());
		if (!tag.isEmpty())
		{
			o.addProperty("content", tag);
		}
		JsonArray embeds = new JsonArray();
		embeds.add(embed(post, words, lookup, screenshot));
		o.add("embeds", embeds);
		return gson.toJson(o);
	}

	/**
	 * A member's level message as a new post under {@code username} (null for the webhook's own,
	 * {@link PosterNames}): one embed card per skill, the most recently levelled first, the picture on the top card
	 * (Board 2026-11-14). It never mentions anyone.
	 */
	static String levels(Gson gson, String member, List<LevelThreads.Card> cards, DiscordStyle style,
		boolean screenshot, String username)
	{
		JsonObject o = poster(username);
		allowMentions(o, false);
		JsonArray embeds = new JsonArray();
		for (LevelThreads.Card c : cards)
		{
			embeds.add(card(member, c, screenshot && embeds.size() == 0));
		}
		o.add("embeds", embeds);
		return gson.toJson(o);
	}

	/** One skill's card in a level message: "Alex: Level up", "Thieving 44 → 46 (+2) in 10 min". */
	private static JsonObject card(String member, LevelThreads.Card c, boolean screenshot)
	{
		GroupEvent.Type type = c.combat() ? GroupEvent.Type.COMBAT_LEVEL : GroupEvent.Type.LEVEL_UP;
		JsonObject embed = new JsonObject();
		embed.addProperty("title", member + ": " + EventText.title(type));
		embed.addProperty("description", c.text());
		embed.addProperty("color", type.category.colour);
		embed.addProperty("timestamp", Instant.ofEpochMilli(c.lastAt).toString());
		if (screenshot)
		{
			JsonObject image = new JsonObject();
			image.addProperty("url", "attachment://" + SCREENSHOT);
			embed.add("image", image);
		}
		JsonObject footer = new JsonObject();
		footer.addProperty("text", footer(c.sender, c.broadcast));
		embed.add("footer", footer);
		return embed;
	}

	/**
	 * The same, as an edit of the member's message (Discord "Edit Webhook Message"): no {@code username}, which
	 * that endpoint does not take. A new screenshot replaces the old one: files sent with an edit are appended
	 * unless {@code attachments} lists every file the message keeps, here only the new upload.
	 */
	static String levelsEdit(Gson gson, String member, List<LevelThreads.Card> cards, DiscordStyle style,
		boolean screenshot)
	{
		return asEdit(gson, gson.fromJson(levels(gson, member, cards, style, screenshot, null), JsonObject.class),
			screenshot);
	}

	/**
	 * A drop post's body ({@code json}, with its screenshot) as the edit that adds the picked-up screenshot: a last
	 * embed "Picked up" showing {@link #PICKUP}, and an {@code attachments} list naming both uploads (the edit sends
	 * both files again, so ids 0 and 1 are the new ones). A text-only post saved by an older build has no embeds, so it
	 * first gets one for the screenshot. Null when {@code json} is unreadable.
	 */
	static String pickupEdit(Gson gson, String json)
	{
		JsonObject o;
		try
		{
			o = gson.fromJson(json, JsonObject.class);
		}
		catch (com.google.gson.JsonParseException e)
		{
			return null;
		}
		if (o == null)
		{
			return null;
		}
		JsonArray embeds = o.has("embeds") && o.get("embeds").isJsonArray() ? o.getAsJsonArray("embeds")
			: new JsonArray();
		if (embeds.size() == 0 && o.has("content"))
		{
			// Saved by an older build as text only: the screenshot has no embed to sit in, so it gets one of its own.
			JsonObject first = new JsonObject();
			JsonObject firstImage = new JsonObject();
			firstImage.addProperty("url", "attachment://" + SCREENSHOT);
			first.add("image", firstImage);
			embeds.add(first);
		}
		JsonObject card = new JsonObject();
		card.addProperty("title", "Picked up");
		JsonObject image = new JsonObject();
		image.addProperty("url", "attachment://" + PICKUP);
		card.add("image", image);
		embeds.add(card);
		o.add("embeds", embeds);
		JsonArray attachments = new JsonArray();
		attachments.add(upload(0, SCREENSHOT));
		attachments.add(upload(1, PICKUP));
		o.add("attachments", attachments);
		o.remove("username");
		return gson.toJson(o);
	}

	private static JsonObject upload(int id, String filename)
	{
		JsonObject upload = new JsonObject();
		upload.addProperty("id", id);
		upload.addProperty("filename", filename);
		return upload;
	}

	/**
	 * A post's body made an edit's (Discord "Edit Webhook Message"): no {@code username}, which that endpoint does not
	 * take, and with a screenshot the {@code attachments} list naming only the new upload, so it replaces the old one
	 * instead of being appended.
	 */
	static String asEdit(Gson gson, JsonObject o, boolean screenshot)
	{
		o.remove("username");
		if (screenshot)
		{
			JsonObject upload = new JsonObject();
			upload.addProperty("id", 0);
			upload.addProperty("filename", SCREENSHOT);
			JsonArray attachments = new JsonArray();
			attachments.add(upload);
			o.add("attachments", attachments);
		}
		return gson.toJson(o);
	}

	/**
	 * A member's grouped message ({@link EventThreads}) as a new post under {@code username}: one card per moment,
	 * newest first, at most {@link EditedThreads#MAX_CARDS}, the picture on the top card only (Board 2026-11-15: the
	 * newest event's). It never mentions anyone: a moment that pings starts its own message.
	 *
	 * <p>{@code chronological} (Slayer, Board 2026-11-20: "task done" must sit above the "new task" after it) gets the
	 * cards oldest first, so the picture goes on the last card, still the newest event's.
	 */
	static JsonObject stack(Gson gson, List<EventThreads.Card> cards, DiscordStyle style, boolean screenshot,
		String username, boolean chronological)
	{
		JsonObject o = poster(username);
		allowMentions(o, false);
		JsonArray embeds = new JsonArray();
		int pictureAt = chronological ? cards.size() - 1 : 0;
		for (int i = 0; i < cards.size(); i++)
		{
			EventThreads.Card c = cards.get(i);
			if (c.embed == null || embeds.size() >= EditedThreads.MAX_CARDS)
			{
				continue;
			}
			JsonObject embed = gson.fromJson(c.embed, JsonObject.class);
			embed.remove("image");
			if (screenshot && i == pictureAt)
			{
				JsonObject image = new JsonObject();
				image.addProperty("url", "attachment://" + SCREENSHOT);
				embed.add("image", image);
			}
			embeds.add(embed);
		}
		o.add("embeds", embeds);
		return o;
	}

	/** The first embed of a post's body, as JSON; null for a plain post. */
	static String firstEmbed(Gson gson, String json)
	{
		JsonObject o = json == null ? null : gson.fromJson(json, JsonObject.class);
		JsonArray embeds = o == null || !o.has("embeds") ? null : o.getAsJsonArray("embeds");
		return embeds == null || embeds.size() == 0 ? null : gson.toJson(embeds.get(0));
	}

	/** A post's {@code content}; null when it has none. */
	static String content(Gson gson, String json)
	{
		JsonObject o = json == null ? null : gson.fromJson(json, JsonObject.class);
		return o == null || !o.has("content") ? null : o.get("content").getAsString();
	}

	/** A post's body, with the {@code username} key only when there is a name to send. */
	static JsonObject poster(String username)
	{
		JsonObject o = new JsonObject();
		if (username != null)
		{
			o.addProperty("username", username);
		}
		return o;
	}

	private static JsonObject embed(DiscordMerge.Post post, String words, ItemLookup lookup, boolean screenshot)
	{
		GroupEvent e = post.lead;
		JsonObject embed = new JsonObject();
		embed.addProperty("title", e.member + ": " + post.title);
		embed.addProperty("description", words);
		embed.addProperty("color", e.type.category.colour);
		embed.addProperty("timestamp", Instant.ofEpochMilli(e.at).toString());
		JsonArray fields = fields(post, lookup);
		if (fields.size() > 0)
		{
			embed.add("fields", fields);
		}
		Integer icon = post.items.isEmpty() ? null : mostValuable(post.items, lookup);
		if (icon != null)
		{
			JsonObject thumb = new JsonObject();
			thumb.addProperty("url", String.format(ICON, StackIcons.variant(icon, post.items.get(icon))));
			embed.add("thumbnail", thumb);
		}
		if (screenshot)
		{
			JsonObject image = new JsonObject();
			image.addProperty("url", "attachment://" + SCREENSHOT);
			embed.add("image", image);
		}
		JsonObject footer = new JsonObject();
		footer.addProperty("text", footer(e.sender, e.broadcast));
		embed.add("footer", footer);
		return embed;
	}

	/** Value, World and Where (inline), then one full-width field per merged fact. */
	private static JsonArray fields(DiscordMerge.Post post, ItemLookup lookup)
	{
		GroupEvent e = post.lead;
		JsonArray fields = new JsonArray();
		String value = DiscordMerge.valueText(post, lookup);
		if (!value.isEmpty())
		{
			fields.add(field("Value", value, true));
		}
		if (e.world > 0)
		{
			fields.add(field("World", Integer.toString(e.world), true));
		}
		if (!e.location.isEmpty())
		{
			fields.add(field("Where", e.location, true));
		}
		for (String[] extra : post.extras)
		{
			fields.add(field(extra[0], extra[1], false));
		}
		return fields;
	}

	private static JsonObject field(String name, String value, boolean inline)
	{
		JsonObject f = new JsonObject();
		f.addProperty("name", name);
		f.addProperty("value", value);
		f.addProperty("inline", inline);
		return f;
	}

	private static Integer mostValuable(Map<Integer, Integer> items, ItemLookup lookup)
	{
		Integer best = null;
		long bestValue = -1;
		for (Map.Entry<Integer, Integer> i : items.entrySet())
		{
			long v = lookup.price(i.getKey()) * i.getValue();
			if (v > bestValue)
			{
				best = i.getKey();
				bestValue = v;
			}
		}
		return best;
	}
}
