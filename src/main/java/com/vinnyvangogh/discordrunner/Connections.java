package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The player's named Discord connections, and the one place an event is routed to them. Immutable and pure over its
 * list, so the rules are tested; the engine holds one snapshot and the panel builds the next.
 *
 * <ul>
 * <li>An event kind goes to every <em>enabled</em> connection subscribed to it. Two subscribers each get a post;
 * none gets nothing.</li>
 * <li>A connection's URL is its own when it is a valid Discord webhook, else the "main" connection's (the default
 * Town Crier) when that is enabled and valid, else none: nothing is posted. This is the old "empty uses Main".</li>
 * <li>There are no default connections: a fresh install has none. A connection migrated from the old fixed webhook
 * settings keeps one of the ids {@code main, online, drops, progress, deaths, storage, digest}, so
 * a group's shared webhooks ({@link #withGroup}) and the {@code ready} message's channels still line up with
 * {@link Webhook}.</li>
 * </ul>
 */
final class Connections
{
	/** Config key (in {@link DiscordRunnerConfig#GROUP}) the connections are saved under, as JSON. Frozen. */
	static final String KEY = "connections";
	/** Subscribe to this for anything no category lists, and plain posts with no channel. */
	static final String OTHER = "OTHER";
	/** Subscribe to this for the daily digest. */
	static final String DIGEST = "DIGEST";
	/** The id of the connection an empty URL falls back to. */
	static final String MAIN_ID = "main";
	/** Most connections the panel adds: a guard against a runaway list, far above any real use. */
	static final int MAX = 100;

	/** Where one post goes: a webhook URL and the {@code username} it is sent under (null for the webhook's own). */
	static final class Target
	{
		final String id;
		final String url;
		final String username;

		Target(String id, String url, String username)
		{
			this.id = id;
			this.url = url;
			this.username = username;
		}
	}

	private static final TypeToken<List<Connection>> LIST = new TypeToken<List<Connection>>()
	{
	};

	private final List<Connection> list;

	Connections(List<Connection> list)
	{
		this.list = Collections.unmodifiableList(new ArrayList<>(list));
	}

	static Connections empty()
	{
		return new Connections(Collections.emptyList());
	}

	// ---- The keys ----

	/** The event kinds a connection can subscribe to, with the daily digest and "everything else" last. */
	static List<String> allKeys()
	{
		List<String> keys = new ArrayList<>();
		for (GroupEvent.Type t : GroupEvent.Type.values())
		{
			keys.add(t.name());
		}
		keys.add(DIGEST);
		keys.add(OTHER);
		return keys;
	}

	/** The default subscriptions of one of the seven original webhooks. */
	static Set<String> defaultKeys(Webhook hook)
	{
		Set<String> keys = new LinkedHashSet<>();
		for (GroupEvent.Type t : GroupEvent.Type.values())
		{
			if (Webhook.of(t) == hook)
			{
				keys.add(t.name());
			}
		}
		if (hook == Webhook.MAIN)
		{
			keys.add(OTHER);
		}
		if (hook == Webhook.DIGEST)
		{
			keys.add(DIGEST);
		}
		return keys;
	}

	/** The id the default connection for {@code hook} has. */
	static String idOf(Webhook hook)
	{
		return hook.name().toLowerCase(Locale.ROOT);
	}

	// ---- Building ----

	/**
	 * The connections the old fixed webhook settings become: one per webhook the player had a URL set for, with
	 * today's names and that webhook's poster choice. A fresh install (no URL set anywhere) gets none, so there are
	 * no defaults. A webhook with no URL used to post to Main's, so when Main has one the events of the webhooks
	 * without a URL join Main's list, and nothing the player relied on is lost.
	 */
	static Connections fromLegacy(Webhooks legacy)
	{
		Map<Webhook, Webhooks.Setting> settings = legacy.settings();
		List<Connection> out = new ArrayList<>();
		for (Webhook hook : Webhook.values())
		{
			Webhooks.Setting s = settings.get(hook);
			if (!hasUrl(s))
			{
				continue;
			}
			Set<String> keys = new LinkedHashSet<>(defaultKeys(hook));
			if (hook == Webhook.MAIN)
			{
				for (Webhook other : Webhook.values())
				{
					if (!hasUrl(settings.get(other)))
					{
						keys.addAll(defaultKeys(other));
					}
				}
			}
			String custom = s.name.isEmpty() ? hook.defaultName : s.name;
			out.add(new Connection(idOf(hook), hook.defaultName, s.url, s.mode, custom, true, keys));
		}
		return new Connections(out);
	}

	private static boolean hasUrl(Webhooks.Setting s)
	{
		return s != null && !DiscordWebhook.clean(s.url).isEmpty();
	}

	/**
	 * These without the default connections: an earlier version saved all seven on first run, blank, with the poster
	 * choices the player had in the old fixed settings. One is a leftover default when it has a default id and name
	 * and no URL; a connection the player filled in (has a URL) or renamed stays, as does any of their own. The
	 * poster, custom name, switch and events are not tested: they were copied from the old settings, so requiring
	 * them pristine kept every default of a player who had used those (RUNELITE-621). Nothing is recreated.
	 */
	Connections withoutUntouchedDefaults()
	{
		List<Connection> next = new ArrayList<>(list);
		next.removeIf(Connections::untouchedDefault);
		return next.size() == list.size() ? this : new Connections(next);
	}

	private static boolean untouchedDefault(Connection c)
	{
		for (Webhook hook : Webhook.values())
		{
			if (c.id().equals(idOf(hook)))
			{
				return c.name().equals(hook.defaultName) && DiscordWebhook.clean(c.url()).isEmpty();
			}
		}
		return false;
	}

	/** The saved connections; null when nothing is saved or the text is not a connection list. */
	static Connections parse(Gson gson, String json)
	{
		if (json == null || json.trim().isEmpty())
		{
			return null;
		}
		try
		{
			List<Connection> read = gson.fromJson(json, LIST.getType());
			if (read == null)
			{
				return null;
			}
			List<Connection> out = new ArrayList<>();
			Set<String> ids = new LinkedHashSet<>();
			for (Connection c : read)
			{
				if (c == null || c.id() == null || c.id().isEmpty() || !ids.add(c.id()))
				{
					continue;
				}
				// Gson skips the constructor: rebuild so null fields and the set's type are normal.
				out.add(new Connection(c.id(), c.name(), c.url(), c.poster(), c.customName(), c.enabled(),
					c.events(), c.needsWebhook()));
			}
			return new Connections(out);
		}
		catch (JsonParseException | IllegalStateException e)
		{
			return null;
		}
	}

	String toJson(Gson gson)
	{
		return gson.toJson(list, LIST.getType());
	}

	// ---- Reading ----

	List<Connection> all()
	{
		return list;
	}

	Connection find(String id)
	{
		for (Connection c : list)
		{
			if (c.id().equals(id))
			{
				return c;
			}
		}
		return null;
	}

	// ---- Editing: each returns the next snapshot ----

	/** A new connection with a fresh id, subscribed to nothing, on. Unchanged past {@link #MAX}. */
	Connections add(String name)
	{
		if (list.size() >= MAX)
		{
			return this;
		}
		List<Connection> next = new ArrayList<>(list);
		String clean = Connection.clean(name);
		next.add(new Connection(freshId(), clean.isEmpty() ? uniqueName("New connection") : clean, "",
			DiscordPosterName.WEBHOOK, "", true, Collections.emptySet()));
		return new Connections(next);
	}

	Connections remove(String id)
	{
		List<Connection> next = new ArrayList<>(list);
		next.removeIf(c -> c.id().equals(id));
		return new Connections(next);
	}

	/** Swaps in {@code changed} for the connection with its id; unchanged when there is none. */
	Connections replace(Connection changed)
	{
		List<Connection> next = new ArrayList<>(list);
		for (int i = 0; i < next.size(); i++)
		{
			if (next.get(i).id().equals(changed.id()))
			{
				next.set(i, changed);
			}
		}
		return new Connections(next);
	}

	Connections rename(String id, String name)
	{
		Connection c = find(id);
		return c == null || Connection.clean(name).isEmpty() ? this : replace(c.withName(name));
	}

	/** A copy right after the original, with a fresh id and "(copy)" in its name. Unchanged past {@link #MAX}. */
	Connections duplicate(String id)
	{
		Connection c = find(id);
		if (c == null || list.size() >= MAX)
		{
			return this;
		}
		List<Connection> next = new ArrayList<>(list);
		String name = uniqueName(c.name() + " (copy)");
		next.add(next.indexOf(c) + 1, c.withId(freshId()).withName(name));
		return new Connections(next);
	}

	private String freshId()
	{
		long n = System.currentTimeMillis();
		while (true)
		{
			String id = "c" + Long.toString(n++, 36);
			if (find(id) == null)
			{
				return id;
			}
		}
	}

	private String uniqueName(String wanted)
	{
		String base = Connection.clean(wanted);
		String name = base;
		for (int i = 2; hasName(name); i++)
		{
			name = Connection.clean(base + " " + i);
		}
		return name;
	}

	private boolean hasName(String name)
	{
		for (Connection c : list)
		{
			if (c.name().equalsIgnoreCase(name))
			{
				return true;
			}
		}
		return false;
	}

	// ---- Group's shared webhooks ----

	/**
	 * These (this member's own) with the leader's shared webhooks filling in: a default connection whose own URL is
	 * empty takes the shared URL and poster choice, as the fixed webhooks always did, and a shared webhook with no
	 * connection of its id gets one for routing only. Custom connections are the player's own and never borrow.
	 * Unchanged when the group shares none.
	 */
	Connections withGroup(Map<Webhook, Webhooks.Setting> shared)
	{
		if (shared == null || shared.isEmpty())
		{
			return this;
		}
		List<Connection> next = new ArrayList<>(list);
		for (Map.Entry<Webhook, Webhooks.Setting> e : shared.entrySet())
		{
			Webhook hook = e.getKey();
			Webhooks.Setting s = e.getValue();
			Connection own = find(idOf(hook));
			if (own == null)
			{
				// No defaults are saved, so the leader's share is a connection for routing only: never saved
				// and never in the panel.
				next.add(new Connection(idOf(hook), hook.defaultName, s.url, s.mode,
					s.name.isEmpty() ? hook.defaultName : s.name, true, defaultKeys(hook)));
			}
			else if (DiscordWebhook.clean(own.url()).isEmpty())
			{
				next.set(next.indexOf(own), own.withUrl(s.url).withPoster(s.mode,
					s.name.isEmpty() ? own.name() : s.name));
			}
		}
		return new Connections(next);
	}

	// ---- Routing ----

	/** The webhook an empty URL falls back to: the main connection's, when it is on and valid; else null. */
	private String mainUrl()
	{
		Connection main = find(MAIN_ID);
		return main != null && main.enabled() && !main.waiting() && DiscordWebhook.valid(main.url())
			? DiscordWebhook.clean(main.url()) : null;
	}

	/** Where {@code c}'s posts go: its own URL, else the main connection's; null when neither is a webhook. */
	private String urlOf(Connection c)
	{
		return DiscordWebhook.valid(c.url()) ? DiscordWebhook.clean(c.url()) : mainUrl();
	}

	/** Every enabled connection subscribed to {@code key} that has somewhere to post, in list order. */
	List<Target> targets(String key)
	{
		List<Target> out = new ArrayList<>();
		for (Connection c : list)
		{
			String url = c.enabled() && !c.waiting() && c.events().contains(key) ? urlOf(c) : null;
			if (url != null)
			{
				out.add(new Target(c.id(), url, c.username()));
			}
		}
		return out;
	}

	/** Where a plain post for {@code channel} goes: the connections subscribed to anything that channel carries. */
	List<Target> targetsForChannel(Webhook channel)
	{
		Set<String> keys = defaultKeys(channel);
		List<Target> out = new ArrayList<>();
		for (Connection c : list)
		{
			String url = c.enabled() && !c.waiting() && !Collections.disjoint(c.events(), keys) ? urlOf(c) : null;
			if (url != null)
			{
				out.add(new Target(c.id(), url, c.username()));
			}
		}
		return out;
	}

	// ---- The old fixed shape, for what still speaks it ----

	/** Every URL field by the connection's name, for the bad-link warning. */
	Map<String, String> urlFields()
	{
		Map<String, String> out = new LinkedHashMap<>();
		for (Connection c : list)
		{
			out.put(c.name(), c.url());
		}
		return out;
	}

	/** Every Custom box by connection name; blank for a connection not on Custom, which never warns. */
	Map<String, String> customNames()
	{
		Map<String, String> out = new LinkedHashMap<>();
		for (Connection c : list)
		{
			out.put(c.name(), c.poster() == DiscordPosterName.CUSTOM ? c.customName() : "");
		}
		return out;
	}

	/** The seven default connections as the old fixed settings, for the {@code ready} message's channels. */
	Map<Webhook, Webhooks.Setting> legacySettings()
	{
		Map<Webhook, Webhooks.Setting> out = new EnumMap<>(Webhook.class);
		for (Webhook hook : Webhook.values())
		{
			Connection c = find(idOf(hook));
			out.put(hook, c == null ? new Webhooks.Setting("", DiscordPosterName.WEBHOOK, "")
				: new Webhooks.Setting(c.url(), c.poster(), c.customName()));
		}
		return out;
	}
}
