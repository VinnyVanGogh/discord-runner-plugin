package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The live online board (Board 2026-11-10): one message in the Group channel, one line per member, edited on
 * every login, logout and hop instead of a post for each.
 *
 * <p>Discord's webhook API (discord/discord-api-docs 36adecb, developers/resources/webhook.mdx): Execute Webhook
 * with {@code ?wait=true} "returns the created message body", whose {@code id} is kept; Edit Webhook Message is
 * {@code PATCH /webhooks/{id}/{token}/messages/{message.id}} and "edits a previously-sent webhook message from
 * the same token". It takes {@code content}, {@code embeds} and {@code allowed_mentions}, not {@code username}.
 *
 * <ul>
 * <li>The first send for a webhook posts the board and keeps its id ({@link #takeSaved}, this client's own file
 * only, never the party), keyed by the webhook's id from its URL. Every later send edits it, after a restart
 * too; an edit Discord answers 404 (deleted) posts a new one. Any new board deletes the ones before it.</li>
 * <li>Nothing is sent until the keeper says its inputs have settled ({@link #settle}), so a restart never posts
 * to the webhook the board is on for a moment before the leader's role and shared webhooks load.</li>
 * <li>Once a day (Board 2026-11-14, 'Repost board daily'), the first send after the keeper's midnight posts a
 * new board, then deletes the old one (Delete Webhook Message, {@code DELETE .../messages/{message.id}}) once
 * the new id is saved, so the board is back at the bottom of the channel and the channel still holds one.</li>
 * <li>At most one send per {@link #MIN_GAP_MS}, and none in quiet hours. Only the newest lines are ever sent,
 * and only when they changed.</li>
 * <li>"Last seen" is Discord's own relative timestamp ({@code <t:...:R>}), so the board stays right as time
 * passes without an edit.</li>
 * <li>Requests go through the {@link DiscordSender}'s queue like every post (its edit path for an edit), so the
 * board shares the queue's {@link DiscordQueue#PER_MINUTE} limit, its 429 and retry handling, and its
 * {@code thread_id}-keeping URLs. One request is with the queue at a time.</li>
 * </ul>
 *
 * The send state is guarded by this object: the timer sends, OkHttp's thread answers.
 */
final class StatusBoard
{
	static final long MIN_GAP_MS = TimeUnit.SECONDS.toMillis(10);

	// Who keeps the board and what its lines say are worked out by the sending plugin (GIM's BoardLines) and
	// arrive in the contract's board message; Relay only posts, edits, reposts and deletes it.
	static final String TITLE = "Group status";
	private static final String SEP = "\t";

	/** One request: the board posted, the one already posted edited, or yesterday's deleted. */
	static final class Send
	{
		final String url;
		/** Null to post a new board; the board to delete for a delete. */
		final String messageId;
		/** Null for a delete. */
		final String lines;
		final long changedAt;
		/** A daily repost: the board it replaces, deleted once the new one's id is saved; else null. */
		final String replaces;
		/** The keeper's day ({@link LocalDate#toEpochDay}) the request was made on. */
		final long day;
		final boolean delete;

		Send(String url, String messageId, String lines, long changedAt)
		{
			this(url, messageId, lines, changedAt, null, UNKNOWN_DAY, false);
		}

		private Send(String url, String messageId, String lines, long changedAt, String replaces, long day,
			boolean delete)
		{
			this.url = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
			this.messageId = messageId;
			this.lines = lines;
			this.changedAt = changedAt;
			this.replaces = replaces;
			this.day = day;
			this.delete = delete;
		}

		boolean create()
		{
			return messageId == null;
		}
	}

	/** The day of a board saved before daily reposts, or posted without them: the next repost brings it down. */
	private static final long UNKNOWN_DAY = Long.MIN_VALUE;
	/** The most earlier boards kept to delete; an older one past this is left. */
	static final int MAX_OLD = 5;
	/**
	 * How long after the session's first login before the board may send (Board 2026-11-14, reposted 3x): the
	 * leader's role, the shared webhooks and the group cache are in by then, so the first send goes to the webhook
	 * the board settles on, not the Main fallback a moment before.
	 */
	static final long SETTLE_MS = TimeUnit.SECONDS.toMillis(20);
	/** Webhook URL path: {@code /api/webhooks/{id}/{token}}. The id names the webhook in every URL form. */
	private static final Pattern HOOK = Pattern.compile("/webhooks/(\\d{1,20})/");
	private static final String DIGITS = "\\d{1,20}";

	private String url;
	/** The webhook the board lives on, as saved: "w" and its id from the URL; null with no webhook. */
	private String hook;
	private String messageId;
	/** The keeper's day the board was posted on. */
	private long postedDay = UNKNOWN_DAY;
	/** Earlier boards on this webhook, oldest first, to delete now that the newest one's id is saved. */
	private final List<String> oldIds = new ArrayList<>();
	private boolean idChanged;
	private boolean settled = true;
	private String lines;
	private long changedAt;
	private String sentLines;
	private long lastTry = Long.MIN_VALUE / 2;
	private long notBefore;
	private Send inFlight;

	/**
	 * The webhook the board lives on, null when there is none (Discord off, another mode). {@code saved} is the
	 * saved boards ({@link #merge} of {@link #takeSaved}'s lines), read only when the webhook changes; a different
	 * webhook starts a new board. The same webhook in another URL form ({@code thread_id}, a trailing slash,
	 * discordapp.com) is the same board.
	 */
	synchronized void target(String url, Supplier<String> saved)
	{
		String hook = hookOf(url);
		if (Objects.equals(hook, this.hook))
		{
			this.url = hook == null ? null : url;
			return;
		}
		this.url = hook == null ? null : url;
		this.hook = hook;
		restore(hook == null ? null : savedLine(url, hook, saved.get()));
		sentLines = null;
		inFlight = null;
	}

	/** Holding the lock: the saved fields ({@link #savedLine}) for the webhook just targeted; null for none. */
	private void restore(String[] f)
	{
		String[] g = f == null ? new String[]{hook} : f;
		messageId = g.length < 2 || g[1].isEmpty() ? null : g[1];
		postedDay = g.length < 3 || g[2].isEmpty() ? UNKNOWN_DAY : Long.parseLong(g[2]);
		oldIds.clear();
		if (g.length == 4 && !g[3].isEmpty())
		{
			oldIds.addAll(Arrays.asList(g[3].split(",")));
		}
		// A line saved under the old URL-hash tag is saved again under the webhook's id.
		idChanged = !Objects.equals(g[0], hook);
	}

	/**
	 * Whether the board may send yet: false holds every request (Board 2026-11-14). Set by the keeper each tick
	 * from {@link #settled(long, long, boolean)}; true until then, so a board without a keeper's say sends.
	 */
	synchronized void settle(boolean settled)
	{
		this.settled = settled;
	}

	/**
	 * True once the inputs that decide the board's webhook have settled: the session's first login was
	 * {@link #SETTLE_MS} ago ({@code loginAt}, 0 before one) and the saved boards and group cache are read.
	 */
	static boolean settled(long loginAt, long now, boolean loaded)
	{
		return loaded && loginAt > 0 && now - loginAt >= SETTLE_MS;
	}

	/** The saved tag for {@code url}'s webhook: "w" and the id in its path; null when it is not a webhook URL. */
	static String hookOf(String url)
	{
		Matcher m = url == null ? null : HOOK.matcher(url);
		return m != null && m.find() ? "w" + m.group(1) : null;
	}

	/** The board's lines now; the edit time moves only when they change. */
	synchronized void show(String now, long at)
	{
		if (!now.equals(lines))
		{
			lines = now;
			changedAt = at;
		}
	}

	/** {@link #next(long, boolean, long, boolean)} without daily reposts. */
	synchronized Send next(long now, boolean quiet)
	{
		return next(now, quiet, UNKNOWN_DAY, false);
	}

	/**
	 * The request to make now, or null: nothing new, one in flight, quiet hours, the gap or a Retry-After.
	 * {@code day} is the keeper's local day ({@link LocalDate#toEpochDay}); with {@code repost} on, the first send
	 * on a later day than the board was posted posts a new board instead of editing (Board 2026-11-14: Discord
	 * cannot move a message, so the board comes back to the bottom of the channel as a new one). Yesterday's is
	 * deleted after, once the new id is saved ({@link #takeSaved}): a failed post never leaves no board.
	 */
	synchronized Send next(long now, boolean quiet, long day, boolean repost)
	{
		if (held(now))
		{
			return null;
		}
		if (!oldIds.isEmpty() && !idChanged)
		{
			// Deleting makes no noise in the channel, so neither quiet hours nor the gap hold it.
			return send(now, new Send(url, oldIds.get(0), null, 0, null, day, true));
		}
		String replaces = repost ? reposting(day) : null;
		if (!due(replaces) || quiet || now - lastTry < MIN_GAP_MS)
		{
			return null;
		}
		return send(now, new Send(url, replaces == null ? messageId : null, lines, changedAt, replaces, day, false));
	}

	/** Holding the lock: no webhook, not settled yet, a request already out, or a Retry-After still running. */
	private boolean held(long now)
	{
		return url == null || !settled || inFlight != null || now < notBefore;
	}

	/** Holding the lock: the board a post on {@code day} replaces, when one was posted on an earlier day. */
	private String reposting(long day)
	{
		return day > postedDay ? messageId : null;
	}

	/** Holding the lock: there are lines to send, and they changed or the day's repost is due. */
	private boolean due(String replaces)
	{
		return lines != null && (replaces != null || !lines.equals(sentLines));
	}

	/** Holding the lock: {@code send} goes out now. */
	private Send send(long now, Send send)
	{
		lastTry = now;
		inFlight = send;
		return send;
	}

	/** How {@code send} went: an HTTP status (0 for none), the new message's id for a post, a 429's wait. */
	synchronized void done(Send send, int status, String newId, long retryAfterMs, long now)
	{
		if (send != inFlight)
		{
			// The webhook changed while it was out.
			return;
		}
		inFlight = null;
		if (send.delete)
		{
			deleted(send, status, retryAfterMs, now);
		}
		else if (status >= 200 && status < 300)
		{
			sent(send, newId);
		}
		else
		{
			failed(send, status, retryAfterMs, now);
		}
	}

	/** Holding the lock: Discord refused {@code send}, a post or an edit, or it never got there. */
	private void failed(Send send, int status, long retryAfterMs, long now)
	{
		if (status == 404 && !send.create())
		{
			// Deleted in Discord: the next send posts a new board.
			messageId = null;
			idChanged = true;
		}
		else if (status == 429)
		{
			waitRetryAfter(retryAfterMs, now);
		}
		else if (status >= 400)
		{
			// A bad or deleted webhook: retrying cannot fix it, so wait for the lines to change. A failed repost
			// keeps yesterday's board, edited, until tomorrow's.
			sentLines = send.lines;
			postedDay = send.replaces == null ? postedDay : send.day;
		}
	}

	/**
	 * Holding the lock: Discord took {@code send}; a post's answer carries the board's id. Every new board, for
	 * whatever reason it was posted, puts the one it follows on the list to delete (Board 2026-11-14: one board
	 * per webhook). A repost whose id is unreadable keeps editing the old board, which is then not deleted.
	 */
	private void sent(Send send, String newId)
	{
		sentLines = send.lines;
		if (!send.create())
		{
			return;
		}
		postedDay = send.day;
		if (newId != null)
		{
			addOld(messageId);
			messageId = newId;
			idChanged = true;
		}
	}

	/** Holding the lock: {@code id} joins the boards to delete, the oldest dropped past {@link #MAX_OLD}. */
	private void addOld(String id)
	{
		if (id == null || oldIds.contains(id))
		{
			return;
		}
		oldIds.add(id);
		while (oldIds.size() > MAX_OLD)
		{
			oldIds.remove(0);
		}
	}

	/**
	 * Holding the lock: how deleting an earlier board went. A 429 or a dropped request tries again; anything
	 * else, a 404 (already gone) too, is the end of it: a board that cannot be deleted is left.
	 */
	private void deleted(Send send, int status, long retryAfterMs, long now)
	{
		if (status == 429)
		{
			waitRetryAfter(retryAfterMs, now);
		}
		else if (status != DiscordQueue.DROPPED)
		{
			oldIds.remove(send.messageId);
			idChanged = true;
		}
	}

	/** Holding the lock: a 429 holds every request for its Retry-After, or the gap when it gave none. */
	private void waitRetryAfter(long retryAfterMs, long now)
	{
		notBefore = now + (retryAfterMs >= 0 ? retryAfterMs : MIN_GAP_MS);
	}

	/**
	 * This webhook's line to {@link #merge} into the saved boards when it changed since the last call, else null:
	 * the webhook's tag ({@link #hookOf}: its id, never the token), the board's id, the day it was posted, and the
	 * earlier boards still to delete, comma-separated. Empty fields at the end are left off; the tag alone
	 * forgets the webhook's board.
	 */
	synchronized String takeSaved()
	{
		if (!idChanged || hook == null)
		{
			return null;
		}
		idChanged = false;
		String id = messageId == null ? "" : messageId;
		String day = messageId == null || postedDay == UNKNOWN_DAY ? "" : Long.toString(postedDay);
		String line = hook + SEP + id + SEP + day + SEP + String.join(",", oldIds);
		while (line.endsWith(SEP))
		{
			line = line.substring(0, line.length() - SEP.length());
		}
		return line;
	}

	/**
	 * The saved boards with {@code line} ({@link #takeSaved}) in place of its webhook's old one: one line per
	 * webhook. Lines under the old URL-hash tag go, since a target reads them only once.
	 */
	static String merge(String saved, String line)
	{
		String hook = line.split(SEP, -1)[0];
		List<String> out = new ArrayList<>();
		for (String l : saved == null ? new String[0] : saved.split("\n"))
		{
			String tag = l.split(SEP, -1)[0];
			if (tag.startsWith("w") && !tag.equals(hook))
			{
				out.add(l);
			}
		}
		if (!line.equals(hook))
		{
			out.add(line);
		}
		return String.join("\n", out);
	}

	/** The tag lines were saved under before webhook ids: a hash of the whole URL, so any URL change lost it. */
	private static String legacyTag(String url)
	{
		return Integer.toHexString(url.hashCode());
	}

	/** This webhook's saved fields, else null: tag, id, and maybe the day and the boards to delete. */
	private static String[] savedLine(String url, String hook, String saved)
	{
		String[] legacy = null;
		for (String line : saved == null ? new String[0] : saved.split("\n"))
		{
			String[] f = line.split(SEP, -1);
			if (f[0].equals(hook) && wellFormed(f))
			{
				return f;
			}
			legacy = f[0].equals(legacyTag(url)) && wellFormed(f) ? f : legacy;
		}
		return legacy;
	}

	private static boolean wellFormed(String[] f)
	{
		if (f.length < 2 || f.length > 4)
		{
			return false;
		}
		boolean ok = f[1].isEmpty() || f[1].matches(DIGITS);
		// The day is parsed as a long, so it is held to 18 digits; ids stay text.
		ok &= f.length < 3 || f[2].isEmpty() || f[2].matches("\\d{1,18}");
		return ok && (f.length < 4 || f[3].isEmpty() || f[3].matches(DIGITS + "(," + DIGITS + ")*"));
	}

	/** Discord's relative timestamp: "5 minutes ago", kept current by Discord itself. */
	private static String when(long at)
	{
		return "<t:" + at / 1000 + ":R>";
	}

	/**
	 * The request body. Only the lines and the edit time go in: never the webhook. A new board is posted under
	 * {@code username}, the Group poster name ({@link PosterNames}), none when null; an edit takes no username.
	 */
	static String payload(Gson gson, Send send, DiscordStyle style, String username)
	{
		if (send.delete)
		{
			return null;
		}
		String text = send.lines + "\nUpdated " + when(send.changedAt);
		JsonObject o = new JsonObject();
		if (send.create() && username != null)
		{
			o.addProperty("username", username);
		}
		DiscordWebhook.allowMentions(o, false);
		JsonArray embeds = new JsonArray();
		JsonObject embed = new JsonObject();
		embed.addProperty("title", TITLE);
		embed.addProperty("description", text);
		embed.addProperty("color", GroupEvent.Category.GROUP.colour);
		JsonObject footer = new JsonObject();
		footer.addProperty("text", DiscordWebhook.USERNAME);
		embed.add("footer", footer);
		embeds.add(embed);
		if (!send.create())
		{
			// An edit of a board an older build posted as plain text clears that text.
			o.addProperty("content", "");
		}
		o.add("embeds", embeds);
		return gson.toJson(o);
	}

	/**
	 * Queues {@code send} with the sender: a post that waits for its id, an edit, or a delete (no {@code json});
	 * the outcome to {@link #done}.
	 */
	void send(DiscordSender sender, Send send, String json, LongSupplier clock)
	{
		DiscordQueue.Result result = (status, id) -> done(send, status, id, -1, clock.getAsLong());
		if (send.delete)
		{
			sender.delete(send.url, send.messageId, result);
		}
		else if (send.create())
		{
			sender.post(send.url, json, null, result);
		}
		else
		{
			sender.edit(send.url, send.messageId, json, null, result);
		}
	}
}
