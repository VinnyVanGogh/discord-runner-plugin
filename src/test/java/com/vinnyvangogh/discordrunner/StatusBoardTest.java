package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static com.vinnyvangogh.discordrunner.EventFixtures.NOW;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The live online board: posted once, edited after, posted again when deleted, rate-limited, never leaking the URL. */
public class StatusBoardTest
{
	private static final String URL = "https://discord.com/api/webhooks/123456/secretTOKEN_value";
	private static final String OTHER = "https://discord.com/api/webhooks/999/anotherTOKEN";
	private static final Gson GSON = new Gson();
	private static final long GAP = StatusBoard.MIN_GAP_MS;

	private final StatusBoard board = new StatusBoard();
	private String saved;

	private void target(String url)
	{
		board.target(url, () -> saved);
	}

	/** Posts the board with {@code lines} at {@code at} and answers it with message id 111. */
	private void posted(String lines, long at)
	{
		target(URL);
		board.show(lines, at);
		StatusBoard.Send send = board.next(at, false);
		assertTrue("the first send posts", send.create());
		board.done(send, 200, "111", -1, at);
		saved = board.takeSaved();
	}

	@Test
	public void theBoardIsPostedOnceThenEdited()
	{
		posted("a", NOW);
		assertTrue(saved.endsWith("\t111"));
		assertFalse("only the webhook's id is saved", saved.contains("secretTOKEN") || saved.contains("discord"));
		assertNull("nothing changed", board.next(NOW + GAP, false));
		board.show("b", NOW + GAP);
		StatusBoard.Send edit = board.next(NOW + GAP, false);
		assertFalse(edit.create());
		assertEquals("111", edit.messageId);
		assertEquals("b", edit.lines);
		board.done(edit, 200, null, -1, NOW + GAP);
		assertNull("an edit keeps the id", board.takeSaved());
	}

	@Test
	public void aRestartEditsTheSavedBoardAndANewWebhookPostsItsOwn()
	{
		posted("a", NOW);
		StatusBoard restarted = new StatusBoard();
		restarted.target(URL, () -> saved);
		restarted.show("a", NOW);
		assertEquals("111", restarted.next(NOW, false).messageId);

		StatusBoard moved = new StatusBoard();
		moved.target(OTHER, () -> saved);
		moved.show("a", NOW);
		assertTrue("the saved id belongs to the other webhook", moved.next(NOW, false).create());
	}

	@Test
	public void aDeletedBoardIsPostedAgain()
	{
		posted("a", NOW);
		board.show("b", NOW + GAP);
		StatusBoard.Send edit = board.next(NOW + GAP, false);
		board.done(edit, 404, null, -1, NOW + GAP);
		assertEquals("the id is forgotten", "w123456", board.takeSaved());
		assertNull("still at most one request per gap", board.next(NOW + GAP + 1, false));
		StatusBoard.Send again = board.next(NOW + 2 * GAP, false);
		assertTrue(again.create());
		assertEquals("b", again.lines);
		board.done(again, 200, "222", -1, NOW + 2 * GAP);
		assertTrue(board.takeSaved().endsWith("\t222"));
	}

	@Test
	public void atMostOneRequestPerGapAndOnlyTheNewestLines()
	{
		posted("a", NOW);
		board.show("b", NOW + 1_000);
		assertNull(board.next(NOW + 1_000, false));
		board.show("c", NOW + 5_000);
		assertNull(board.next(NOW + GAP - 1, false));
		StatusBoard.Send edit = board.next(NOW + GAP, false);
		assertEquals("c", edit.lines);
		assertEquals("the board says when it last changed", NOW + 5_000, edit.changedAt);
		assertNull("one in flight at a time", board.next(NOW + 3 * GAP, false));
	}

	@Test
	public void quietHoursAndRetryAfterHoldTheEdit()
	{
		posted("a", NOW);
		board.show("b", NOW + GAP);
		assertNull("quiet hours", board.next(NOW + GAP, true));
		StatusBoard.Send edit = board.next(NOW + 2 * GAP, false);
		board.done(edit, 429, null, 60_000, NOW + 2 * GAP);
		assertNull(board.next(NOW + 3 * GAP, false));
		assertEquals("b", board.next(NOW + 2 * GAP + 60_000, false).lines);
	}

	@Test
	public void aBrokenWebhookIsNotRetriedUntilTheLinesChange()
	{
		target(URL);
		board.show("a", NOW);
		board.done(board.next(NOW, false), 401, null, -1, NOW);
		assertNull(board.next(NOW + 10 * GAP, false));
		board.show("b", NOW + 10 * GAP);
		assertTrue(board.next(NOW + 10 * GAP, false).create());
	}

	@Test
	public void noWebhookNoRequest()
	{
		target(null);
		board.show("a", NOW);
		assertNull(board.next(NOW, false));
	}

	@Test
	public void thePayloadNeverCarriesTheWebhook()
	{
		StatusBoard.Send create = new StatusBoard.Send(URL, null, "line", NOW);
		StatusBoard.Send edit = new StatusBoard.Send(URL, "111", "line", NOW);
		for (StatusBoard.Send send : Arrays.asList(create, edit))
		{
			for (DiscordStyle style : DiscordStyle.values())
			{
				String json = StatusBoard.payload(GSON, send, style, "Iron Pals");
				assertFalse(json, json.contains("secretTOKEN") || json.contains("123456") || json.contains("webhooks"));
				JsonObject o = GSON.fromJson(json, JsonObject.class);
				assertEquals("mentions nobody", 0, o.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size());
				assertEquals("an edit takes no username", send.create(), o.has("username"));
				assertFalse("the webhook's own name sends none",
					StatusBoard.payload(GSON, send, style, null).contains("username"));
				String text = o.getAsJsonArray("embeds").get(0).getAsJsonObject().get("description").getAsString();
				assertEquals("line\nUpdated <t:" + NOW / 1000 + ":R>", text.substring(text.indexOf("line")));
			}
		}
	}

	/** The board through the real sender, with a fake transport: the requests it makes, and their answers. */
	private final List<DiscordQueue.Post> requests = new ArrayList<>();
	private final List<DiscordSender.Done> answers = new ArrayList<>();
	private long now = NOW;
	private final DiscordSender sender = new DiscordSender((post, done) ->
	{
		requests.add(post);
		answers.add(done);
	}, () -> now, () -> 12);

	private void sendNext()
	{
		StatusBoard.Send send = board.next(now, false);
		board.send(sender, send, StatusBoard.payload(GSON, send, DiscordStyle.EMBED, null), () -> now);
		sender.pump();
	}

	@Test
	public void theBoardGoesThroughTheSendersQueuePostThenEdit()
	{
		String thread = URL + "?thread_id=42";
		board.target(thread, () -> null);
		board.show("a", now);
		sendNext();
		DiscordQueue.Post post = requests.get(0);
		assertNull("a new board is a post", post.edit);
		assertEquals("waits for the id, keeps the thread", URL + "?thread_id=42&wait=true", DiscordSender.target(post));
		answers.remove(0).done(200, null, "111");
		assertTrue(board.takeSaved().endsWith("\t111"));

		now += GAP;
		board.show("b", now);
		sendNext();
		DiscordQueue.Post edit = requests.get(1);
		assertEquals("then edits it in place", "111", edit.edit);
		assertEquals(URL + "/messages/111?thread_id=42", DiscordSender.target(edit));
		answers.remove(0).done(404, null);
		assertEquals("a deleted board is forgotten", "w123456", board.takeSaved());
		now += GAP;
		sendNext();
		assertNull("and posted again", requests.get(2).edit);
	}

	@Test
	public void theBoardSharesThePerMinuteLimit()
	{
		for (int i = 0; i < DiscordQueue.PER_MINUTE; i++)
		{
			sender.post(URL, "post " + i, null);
			sender.pump();
			answers.remove(0).done(204, null);
		}
		target(URL);
		board.show("a", now);
		sendNext();
		assertEquals("the minute's posts used the limit", DiscordQueue.PER_MINUTE, requests.size());
		now += 60_000;
		sender.pump();
		assertEquals("the board goes when the minute is up", DiscordQueue.PER_MINUTE + 1, requests.size());
	}

	@Test
	public void aBoardRequestAFullQueueDropsIsSentAgain()
	{
		target(URL);
		board.show("a", now);
		StatusBoard.Send send = board.next(now, false);
		board.send(sender, send, "{}", () -> now);
		for (int i = 0; i < DiscordQueue.MAX_QUEUED; i++)
		{
			sender.post(URL, "post " + i, null);
		}
		assertNull("not before the gap", board.next(now + 1, false));
		assertTrue("dropped, so tried again", board.next(now + GAP, false).create());
	}

	// ---- Board 2026-11-14: the board comes back to the bottom of the channel once a day ----

	private static final long DAY = 20_000;

	/** Posts the board on {@code day} with daily reposts on, answered with message id 111, and saves it. */
	private void postedOn(long day, long at)
	{
		target(URL);
		board.show("a", at);
		StatusBoard.Send send = board.next(at, false, day, true);
		assertTrue(send.create());
		board.done(send, 200, "111", -1, at);
		saved = board.takeSaved();
	}

	/** The repost on {@code day}: a new board that replaces 111. */
	private StatusBoard.Send repost(long day, long at)
	{
		board.show("b", at);
		StatusBoard.Send send = board.next(at, false, day, true);
		assertTrue("the first send of a new day posts", send.create());
		assertEquals("and replaces yesterday's", "111", send.replaces);
		return send;
	}

	@Test
	public void sameDaySendsOnlyEdit()
	{
		postedOn(DAY, NOW);
		board.show("b", NOW + GAP);
		StatusBoard.Send edit = board.next(NOW + GAP, false, DAY, true);
		assertFalse(edit.create());
		assertEquals("111", edit.messageId);
		assertNull(edit.replaces);
		board.done(edit, 200, null, -1, NOW + GAP);
		assertNull("an edit changes nothing saved", board.takeSaved());
		assertNull("nothing left to send", board.next(NOW + 2 * GAP, false, DAY, true));
	}

	@Test
	public void theFirstSendAfterMidnightPostsThenDeletesTheOldBoard()
	{
		postedOn(DAY, NOW);
		StatusBoard.Send post = repost(DAY + 1, NOW + GAP);
		board.done(post, 200, "222", -1, NOW + GAP);
		assertNull("no delete before the new id is saved", board.next(NOW + 3 * GAP, false, DAY + 1, true));
		saved = board.takeSaved();
		assertTrue(saved, saved.contains("\t222\t"));

		StatusBoard.Send delete = board.next(NOW + GAP + 1, false, DAY + 1, true);
		assertTrue("then the old board is deleted, without waiting the gap", delete.delete);
		assertEquals("111", delete.messageId);
		assertNull("a delete has no body", StatusBoard.payload(GSON, delete, DiscordStyle.EMBED, null));
		assertNull("one in flight at a time", board.next(NOW + 5 * GAP, false, DAY + 1, true));
		board.done(delete, 204, null, -1, NOW + 2 * GAP);
		saved = board.takeSaved();
		assertTrue("the saved line forgets the deleted board", saved.endsWith("\t222\t" + (DAY + 1)));

		board.show("c", NOW + 3 * GAP);
		StatusBoard.Send edit = board.next(NOW + 3 * GAP, false, DAY + 1, true);
		assertEquals("the rest of the day edits the new board", "222", edit.messageId);
		assertFalse(edit.create() || edit.delete);
	}

	@Test
	public void aNewDayRepostsEvenWhenNothingChanged()
	{
		postedOn(DAY, NOW);
		assertNull(board.next(NOW + GAP, false, DAY, true));
		StatusBoard.Send post = board.next(NOW + 2 * GAP, false, DAY + 1, true);
		assertTrue(post.create());
		assertEquals("a", post.lines);
	}

	@Test
	public void aFailedRepostKeepsTheOldBoardAndDeletesNothing()
	{
		postedOn(DAY, NOW);
		long at = NOW + GAP;
		for (int status : new int[]{0, DiscordQueue.DROPPED})
		{
			board.done(repost(DAY + 1, at), status, null, -1, at);
			assertNull("status " + status + ": nothing saved", board.takeSaved());
			at += GAP;
			StatusBoard.Send next = board.next(at, false, DAY + 1, true);
			assertTrue("status " + status + ": tries the repost again, never a delete", next.create() && !next.delete);
			assertEquals("111", next.replaces);
			board.done(next, 0, null, -1, at);
			at += GAP;
		}
		long day = DAY + 1;
		for (int status : new int[]{400, 500})
		{
			board.done(repost(day, at), status, null, -1, at);
			assertNull("status " + status + ": nothing saved", board.takeSaved());
			assertNull("and not tried again every gap", board.next(at + GAP, false, day, true));
			board.show("c" + status, at + GAP);
			StatusBoard.Send edit = board.next(at + GAP, false, day, true);
			assertFalse("yesterday's board is kept and edited", edit.create() || edit.delete);
			assertEquals("111", edit.messageId);
			board.done(edit, 200, null, -1, at + GAP);
			at += 2 * GAP;
			StatusBoard.Send tomorrow = board.next(at, false, day + 1, true);
			assertTrue("tomorrow tries again", tomorrow.create());
			assertEquals("111", tomorrow.replaces);
			board.done(tomorrow, 400, null, -1, at);
			at += GAP;
			day += 2;
		}
		assertNull(board.takeSaved());
	}

	@Test
	public void aRepost429WaitsItsRetryAfterAndStillReplaces()
	{
		postedOn(DAY, NOW);
		board.done(repost(DAY + 1, NOW + GAP), 429, null, 60_000, NOW + GAP);
		assertNull(board.next(NOW + 2 * GAP, false, DAY + 1, true));
		StatusBoard.Send again = board.next(NOW + GAP + 60_000, false, DAY + 1, true);
		assertTrue(again.create());
		assertEquals("111", again.replaces);
	}

	@Test
	public void aDelete404IsIgnored()
	{
		postedOn(DAY, NOW);
		board.done(repost(DAY + 1, NOW + GAP), 200, "222", -1, NOW + GAP);
		saved = board.takeSaved();
		StatusBoard.Send delete = board.next(NOW + GAP, false, DAY + 1, true);
		board.done(delete, 404, null, -1, NOW + GAP);
		assertTrue("already gone: forgotten", board.takeSaved().endsWith("\t222\t" + (DAY + 1)));
		assertNull("not deleted again", board.next(NOW + 5 * GAP, false, DAY + 1, true));
		board.show("c", NOW + 5 * GAP);
		assertEquals("and the new board is not forgotten", "222",
			board.next(NOW + 5 * GAP, false, DAY + 1, true).messageId);
	}

	@Test
	public void aDelete429IsTriedAgainAfterItsRetryAfter()
	{
		postedOn(DAY, NOW);
		board.done(repost(DAY + 1, NOW + GAP), 200, "222", -1, NOW + GAP);
		board.takeSaved();
		board.done(board.next(NOW + GAP, false, DAY + 1, true), 429, null, 30_000, NOW + GAP);
		assertNull(board.next(NOW + GAP + 29_999, false, DAY + 1, true));
		assertTrue(board.next(NOW + GAP + 30_000, false, DAY + 1, true).delete);
	}

	@Test
	public void theSettingOffNeverReposts()
	{
		postedOn(DAY, NOW);
		board.show("b", NOW + GAP);
		StatusBoard.Send edit = board.next(NOW + GAP, false, DAY + 5, false);
		assertFalse(edit.create());
		assertEquals("111", edit.messageId);
		board.done(edit, 200, null, -1, NOW + GAP);
		assertNull("and an unchanged board is not sent for the day", board.next(NOW + 2 * GAP, false, DAY + 6, false));
	}

	@Test
	public void aNonKeeperNeverReposts()
	{
		// The engine targets no webhook unless StatusBoard.keeps (SharedWebhooksTest pins who keeps it).
		postedOn(DAY, NOW);
		board.target(null, () -> saved);
		board.show("b", NOW + GAP);
		assertNull(board.next(NOW + GAP, false, DAY + 1, true));
		assertNull(board.next(NOW + 10 * GAP, false, DAY + 2, true));
	}

	@Test
	public void quietHoursHoldTheRepostUntilTheFirstAllowedSend()
	{
		postedOn(DAY, NOW);
		board.show("b", NOW + GAP);
		assertNull("quiet hours", board.next(NOW + GAP, true, DAY + 1, true));
		StatusBoard.Send post = board.next(NOW + 2 * GAP, false, DAY + 1, true);
		assertTrue("the first allowed send reposts", post.create());
		assertEquals("111", post.replaces);
	}

	@Test
	public void aRestartKeepsTheBoardsDayAndAPendingDelete()
	{
		postedOn(DAY, NOW);
		StatusBoard sameDay = new StatusBoard();
		sameDay.target(URL, () -> saved);
		sameDay.show("b", NOW);
		assertFalse("posted today: a restart edits", sameDay.next(NOW, false, DAY, true).create());

		board.done(repost(DAY + 1, NOW + GAP), 200, "222", -1, NOW + GAP);
		saved = board.takeSaved();
		StatusBoard restarted = new StatusBoard();
		restarted.target(URL, () -> saved);
		StatusBoard.Send delete = restarted.next(NOW + GAP, false, DAY + 1, true);
		assertTrue("closed before the delete: it still goes", delete.delete);
		assertEquals("111", delete.messageId);
	}

	@Test
	public void aBoardSavedBeforeDailyRepostsIsRepostedOnItsFirstSend()
	{
		saved = Integer.toHexString(URL.hashCode()) + "\t111";
		target(URL);
		board.show("a", NOW);
		StatusBoard.Send send = board.next(NOW, false, DAY, true);
		assertTrue("its day is unknown, so it is brought down", send.create());
		assertEquals("111", send.replaces);
	}

	@Test
	public void theRepostAndDeleteGoThroughTheSendersQueue()
	{
		String thread = URL + "?thread_id=42";
		board.target(thread, () -> null);
		board.show("a", now);
		sendOn(DAY);
		answers.remove(0).done(200, null, "111");
		board.takeSaved();

		now += GAP;
		sendOn(DAY + 1);
		DiscordQueue.Post post = requests.get(1);
		assertNull("the repost is a post", post.edit);
		assertEquals(URL + "?thread_id=42&wait=true", DiscordSender.target(post));
		answers.remove(0).done(200, null, "222");
		board.takeSaved();

		sendOn(DAY + 1);
		DiscordQueue.Post delete = requests.get(2);
		assertTrue(delete.delete);
		assertEquals("Delete Webhook Message, in the thread", URL + "/messages/111?thread_id=42",
			DiscordSender.target(delete));
		assertEquals("DELETE", DiscordSender.request(delete).method());
		assertEquals("PATCH", DiscordSender.request(new DiscordQueue.Post(URL, "{}", null, "1", null)).method());
		assertEquals("POST", DiscordSender.request(post).method());
		answers.remove(0).done(204, null);
		assertTrue(board.takeSaved().endsWith("\t222\t" + (DAY + 1)));
	}

	private void sendOn(long day)
	{
		StatusBoard.Send send = board.next(now, false, day, true);
		board.send(sender, send, StatusBoard.payload(GSON, send, DiscordStyle.EMBED, null), () -> now);
		sender.pump();
	}

	@Test
	public void anUpgradeKeepsWhatItsOldSwitchDid()
	{
		assertEquals(OnlineStatus.POSTS, OnlineStatus.upgrading(true, true));
		assertEquals(OnlineStatus.OFF, OnlineStatus.upgrading(false, true));
		assertNull("a new install takes the default", OnlineStatus.upgrading(false, false));
	}
}
