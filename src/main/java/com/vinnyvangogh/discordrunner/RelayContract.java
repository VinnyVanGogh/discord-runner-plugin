package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The Discord Runner contract, v1 (docs/contracts/discord-runner-v1.md): the namespace, the envelope, and the
 * reading and writing of each message's {@code data} map. Pure, so the shared fixtures test it.
 *
 * <p>Everything here takes the loosest shape the contract allows: any {@link Number} for a number, a missing field
 * as its default, an unknown kind as nothing. A message that cannot be read is dropped, never thrown on: it
 * arrives on another plugin's thread.
 */
final class RelayContract
{
	static final String NAMESPACE = "discord-runner";
	static final String SOURCE = "discord-runner";
	static final int VERSION = 1;

	static final String HELLO = "hello";
	static final String READY = "ready";
	static final String EVENT = "event";
	static final String BOARD = "board";
	static final String SETTINGS = "settings";
	static final String CAPTURE = "capture";
	static final String RELEASE = "release";
	static final String LEGACY = "legacy";
	static final String BYE = "bye";

	static final String SHOT_NONE = "none";
	static final String SHOT_FRAME = "frame";
	static final String SHOT_GRAVE = "grave";

	/** Discord's embed limits: title 256, description 4096, field value 1024, at most 25 fields. */
	private static final int TITLE_MAX = 256;
	private static final int TEXT_MAX = 4096;
	private static final int FIELD_NAME_MAX = 256;
	private static final int FIELD_VALUE_MAX = 1024;
	private static final int FIELDS_MAX = 25;

	private RelayContract()
	{
	}

	/** A message for Relay: this namespace, a version it knows, and not one of its own. */
	static boolean accepts(String namespace, Map<String, Object> data)
	{
		return NAMESPACE.equals(namespace) && data != null && number(data.get("v"), -1) == VERSION
			&& !SOURCE.equals(data.get("source"));
	}

	/** The envelope every message Relay sends carries. */
	static Map<String, Object> envelope()
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("v", VERSION);
		m.put("source", SOURCE);
		return m;
	}

	/** {@code ready}: Relay's version, its "Post to Discord" switch, and its own webhooks (never the group's). */
	static Map<String, Object> ready(String version, boolean enabled, Map<Webhook, Webhooks.Setting> own)
	{
		Map<String, Object> m = envelope();
		m.put("version", version);
		m.put("enabled", enabled);
		Map<String, Object> channels = new LinkedHashMap<>();
		for (Map.Entry<Webhook, Webhooks.Setting> e : own.entrySet())
		{
			Map<String, Object> c = new LinkedHashMap<>();
			c.put("url", e.getValue().url);
			c.put("poster", e.getValue().mode.name());
			c.put("name", e.getValue().name);
			channels.put(e.getKey().name(), c);
		}
		m.put("channels", channels);
		return m;
	}

	// ---- Reading ----

	static long number(Object o, long fallback)
	{
		return o instanceof Number ? ((Number) o).longValue() : fallback;
	}

	static String string(Object o)
	{
		return o instanceof String ? (String) o : "";
	}

	static boolean bool(Object o)
	{
		return Boolean.TRUE.equals(o);
	}

	/** The strings of a list; anything else in it is skipped. */
	static List<String> strings(Object o)
	{
		List<String> out = new ArrayList<>();
		if (o instanceof List)
		{
			for (Object e : (List<?>) o)
			{
				if (e instanceof String)
				{
					out.add((String) e);
				}
			}
		}
		return out;
	}

	/** The constant named {@code name}; null when this build has none by that name. */
	static <E extends Enum<E>> E enumOf(Class<E> type, String name)
	{
		for (E e : type.getEnumConstants())
		{
			if (e.name().equals(name))
			{
				return e;
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> map(Object o)
	{
		return o instanceof Map ? (Map<String, Object>) o : Collections.emptyMap();
	}

	/** Longest sender name kept for a footer. */
	static final int SENDER_MAX = 64;

	/**
	 * The optional {@code sender} of an {@code event} message: the sending plugin's display name, shown as the
	 * footer. Empty when absent or blank.
	 */
	static String sender(Map<String, Object> data)
	{
		return clip(string(data.get("sender")), SENDER_MAX);
	}

	/**
	 * The structured {@code event} of an {@code event} message as GIM's own {@link GroupEvent}; null when there is
	 * none (a plain post from any plugin) or its type is one this build does not know.
	 */
	static GroupEvent event(Map<String, Object> data)
	{
		Object raw = data.get("event");
		if (!(raw instanceof Map))
		{
			return null;
		}
		Map<String, Object> e = map(raw);
		GroupEvent.Type type = enumOf(GroupEvent.Type.class, string(e.get("type")));
		if (type == null)
		{
			type = GroupEvent.Type.of(string(e.get("code")));
		}
		if (type == null)
		{
			return null;
		}
		return GroupEvent.of(type, number(e.get("at"), 0), string(e.get("member")))
			.text(string(e.get("text")))
			.detail(string(e.get("detail")))
			.location(string(e.get("location")))
			.number(number(e.get("number"), 0))
			.previous(number(e.get("previous"), 0))
			.world((int) number(e.get("world"), 0))
			.broadcast(bool(e.get("broadcast")))
			.items(items(e.get("items")))
			.taken(items(e.get("taken")))
			.carried(items(e.get("carried")))
			.sender(sender(data))
			.build();
	}

	/** {@code [{id, quantity, ...}]} as id to quantity, in id order; amounts of one id add up. */
	static Map<Integer, Integer> items(Object o)
	{
		Map<Integer, Integer> out = new TreeMap<>();
		if (!(o instanceof List))
		{
			return out;
		}
		for (Object item : (List<?>) o)
		{
			Map<String, Object> m = map(item);
			long id = number(m.get("id"), -1);
			long quantity = number(m.get("quantity"), 0);
			if (id >= 0 && id <= Integer.MAX_VALUE && quantity > 0)
			{
				out.merge((int) id, (int) Math.min(Integer.MAX_VALUE, quantity), (a, b) ->
					(int) Math.min(Integer.MAX_VALUE, (long) a + b));
			}
		}
		return out;
	}

	/**
	 * Every item's name and price the event carries ({@code items}, {@code taken} and a death's {@code carried}),
	 * into {@code into}.
	 */
	static void learnItems(Map<String, Object> data, RelayItems into)
	{
		Map<String, Object> e = map(data.get("event"));
		for (String list : new String[]{"items", "taken", "carried"})
		{
			Object o = e.get(list);
			if (!(o instanceof List))
			{
				continue;
			}
			for (Object item : (List<?>) o)
			{
				Map<String, Object> m = map(item);
				long id = number(m.get("id"), -1);
				if (id >= 0 && id <= Integer.MAX_VALUE)
				{
					into.learn((int) id, string(m.get("name")), number(m.get("price"), 0));
				}
			}
		}
	}

	/**
	 * {@code settings.shared}: the leader's shared webhooks by channel; empty when the group shares none. Unknown
	 * channel names and poster choices are skipped (a poster this build does not know reads as Webhook's own).
	 */
	static Map<Webhook, Webhooks.Setting> shared(Object shared)
	{
		Map<Webhook, Webhooks.Setting> out = new EnumMap<>(Webhook.class);
		for (Map.Entry<String, Object> e : map(map(shared).get("channels")).entrySet())
		{
			Webhook hook = enumOf(Webhook.class, e.getKey());
			if (hook == null)
			{
				continue;
			}
			Map<String, Object> c = map(e.getValue());
			out.put(hook, new Webhooks.Setting(string(c.get("url")),
				enumOf(DiscordPosterName.class, string(c.get("poster"))), string(c.get("name"))));
		}
		return out;
	}

	/** The event's webhook: its {@code channel}, Main when unset or unknown. */
	static Webhook channel(Map<String, Object> data)
	{
		Webhook hook = enumOf(Webhook.class, string(data.get("channel")));
		return hook == null ? Webhook.MAIN : hook;
	}

	/**
	 * A plain post for an {@code event} with no structured event: what any plugin may send. Title, text and
	 * fields, clipped to Discord's limits; mentions never ping unless the sender said it is worth the configured
	 * mention. Null when there is nothing to say.
	 */
	static String plainPayload(Gson gson, Map<String, Object> data, DiscordStyle style, String mention,
		String username)
	{
		String title = clip(string(data.get("title")), TITLE_MAX);
		String text = clip(string(data.get("text")), TEXT_MAX);
		List<String[]> fields = new ArrayList<>();
		Object rawFields = data.get("fields");
		if (rawFields instanceof List)
		{
			for (Object f : (List<?>) rawFields)
			{
				Map<String, Object> m = map(f);
				String name = clip(string(m.get("name")), FIELD_NAME_MAX);
				String value = clip(string(m.get("value")), FIELD_VALUE_MAX);
				if (!name.isEmpty() && !value.isEmpty() && fields.size() < FIELDS_MAX)
				{
					fields.add(new String[]{name, value, Boolean.toString(bool(m.get("inline")))});
				}
			}
		}
		if (title.isEmpty() && text.isEmpty() && fields.isEmpty())
		{
			return null;
		}
		boolean ping = bool(data.get("mention")) && mention != null && !mention.trim().isEmpty();
		JsonObject o = new JsonObject();
		if (username != null)
		{
			o.addProperty("username", username);
		}
		DiscordWebhook.allowMentions(o, ping);
		String lead = ping ? mention.trim() + " " : "";
		if (!lead.isEmpty())
		{
			o.addProperty("content", lead.trim());
		}
		JsonObject embed = new JsonObject();
		if (!title.isEmpty())
		{
			embed.addProperty("title", title);
		}
		if (!text.isEmpty())
		{
			embed.addProperty("description", text);
		}
		if (!fields.isEmpty())
		{
			JsonArray array = new JsonArray();
			for (String[] f : fields)
			{
				JsonObject field = new JsonObject();
				field.addProperty("name", f[0]);
				field.addProperty("value", f[1]);
				field.addProperty("inline", Boolean.parseBoolean(f[2]));
				array.add(field);
			}
			embed.add("fields", array);
		}
		JsonObject footer = new JsonObject();
		footer.addProperty("text", DiscordWebhook.footer(sender(data)));
		embed.add("footer", footer);
		JsonArray embeds = new JsonArray();
		embeds.add(embed);
		o.add("embeds", embeds);
		return gson.toJson(o);
	}

	private static String clip(String s, int max)
	{
		String t = s.trim();
		return t.length() > max ? t.substring(0, max - 1) + "…" : t;
	}
}
