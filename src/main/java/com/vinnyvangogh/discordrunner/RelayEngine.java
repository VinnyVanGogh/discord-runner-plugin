package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.Rectangle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.util.Filepath;
import net.runelite.client.util.ImageUtil;
import okhttp3.OkHttpClient;

/**
 * Relay's half of what GIM Utilities' GroupEventEngine did for Discord, driven by the contract's messages
 * (docs/contracts/discord-runner-v1.md) instead of GIM's own router: moments merged and posted, level streaks and
 * grouped posts edited in place, screenshots, the picked-up edit, the gravestone's held frame, the live board and
 * the daily digest. Who posts what stays with the sender.
 *
 * <p>Threads: {@link #onPluginMessage} runs on the sender's thread, so it only stores settings and hands events to
 * the client thread. The moment batch and level pictures are client thread only, as in GIM. A one-second executor
 * timer pumps the queue, the edited posts and the board.
 */
@Slf4j
class RelayEngine
{
	static final String VERSION = "1.0.0";
	/** Plugin data files, named as GIM named them, so a legacy import is the same text. */
	static final String BOARD_FILE = "status-board.txt";
	static final String LEVEL_FILE = "level-streaks.txt";
	static final String GROUPED_FILE = "grouped-posts.txt";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private DiscordRunnerConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private Gson gson;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private DrawManager drawManager;

	@Inject
	private EventBus eventBus;

	@Inject
	private ItemManager itemManager;

	private final WebhookWarnings webhookWarnings = new WebhookWarnings();
	private final PosterNames posterNames = new PosterNames();
	private final RelayItems items = new RelayItems();
	private final DiscordBatch batch = new DiscordBatch();
	private final PickupWatch pickups = new PickupWatch();
	private final GraveShot graveShot = new GraveShot();
	private final LevelShot levelShot = new LevelShot();
	private final StatusBoard board = new StatusBoard();
	private final Object digestLock = new Object();

	private Callable<Filepath> pluginDirectory;
	private DiscordSender sender;
	private LevelPosts levels;
	private volatile boolean levelsLoaded;
	private EventPosts grouped;
	private volatile boolean groupedLoaded;
	private ScheduledFuture<?> pump;

	// What the sender's messages last said. Written on the sender's thread, read anywhere.
	private volatile EventSettings settings = EventSettings.OFF;
	private volatile EasterEggs.Settings eggs = EasterEggs.Settings.OFF;
	private volatile Map<Webhook, Webhooks.Setting> shared = Collections.emptyMap();
	/** The player's connections: where every post goes. Replaced whole, never edited. */
	private volatile Connections connections = Connections.empty();
	private volatile int quietStart;
	private volatile int quietEnd;
	private volatile boolean boardKeep;
	private volatile boolean boardSettled;
	private volatile String boardLines = "";
	/** The saved boards as {@link #BOARD_FILE} holds them; null until read this run. */
	private volatile String boardSaved;

	/** Guarded by {@link #digestLock}; null until this profile's digest is read. */
	private Digest digest;
	private long digestLastAt;

	void startUp(Callable<Filepath> pluginDirectory)
	{
		this.pluginDirectory = pluginDirectory;
		migrate();
		loadConnections();
		sender = new DiscordSender(DiscordSender.okHttp(okHttpClient, gson), System::currentTimeMillis,
			() -> LocalTime.now().getHour());
		levels = new LevelPosts(sender, gson, System::currentTimeMillis, () -> DiscordStyle.EMBED,
			() -> firstName(Webhook.PROGRESS));
		grouped = new EventPosts(sender, gson, System::currentTimeMillis, () -> DiscordStyle.EMBED,
			this::discordWords);
		eventBus.register(this);
		pump = executor.scheduleWithFixedDelay(this::tick, 1, 1, TimeUnit.SECONDS);
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				loggedIn();
			}
		});
		sendReady();
	}

	void shutDown()
	{
		send(RelayContract.BYE, RelayContract.envelope());
		eventBus.unregister(this);
		if (pump != null)
		{
			pump.cancel(false);
			pump = null;
		}
		if (sender != null)
		{
			sender.clear();
		}
		saveBoard();
		board.target(null, () -> null);
		boardSaved = null;
		batch.drain();
		levelShot.clear();
		if (levels != null)
		{
			saveLevels();
			levelsLoaded = false;
			levels.clear();
		}
		if (grouped != null)
		{
			saveGrouped();
			groupedLoaded = false;
			grouped.clear();
		}
		pickups.clear();
		graveShot.free();
		synchronized (digestLock)
		{
			digest = null;
		}
	}

	// ---- The contract ----

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		Map<String, Object> data = message.getData();
		if (!RelayContract.accepts(message.getNamespace(), data))
		{
			return;
		}
		try
		{
			receive(message.getName(), data);
		}
		catch (RuntimeException e)
		{
			// Never thrown back into the sender's thread.
			log.debug("discord-runner message {} could not be read", message.getName(), e);
		}
	}

	private void receive(String name, Map<String, Object> data)
	{
		switch (name)
		{
			case RelayContract.HELLO:
				sendReady();
				break;
			case RelayContract.EVENT:
				RelayContract.learnItems(data, items);
				clientThread.invokeLater(() -> event(data));
				break;
			case RelayContract.SETTINGS:
				settings(data);
				break;
			case RelayContract.BOARD:
				boardKeep = RelayContract.bool(data.get("keep"));
				boardSettled = RelayContract.bool(data.get("settled"));
				boardLines = RelayContract.string(data.get("lines"));
				break;
			case RelayContract.CAPTURE:
				if (RelayContract.SHOT_GRAVE.equals(RelayContract.string(data.get("key"))))
				{
					clientThread.invokeLater(this::captureGrave);
				}
				break;
			case RelayContract.RELEASE:
				if (RelayContract.SHOT_GRAVE.equals(RelayContract.string(data.get("key"))))
				{
					graveShot.free();
				}
				break;
			case RelayContract.LEGACY:
				legacy(data);
				break;
			case RelayContract.BYE:
				// The sender stopped: its board is no longer kept, and a held grave frame is not wanted.
				boardKeep = false;
				boardLines = "";
				graveShot.free();
				break;
			default:
				break;
		}
	}

	private void settings(Map<String, Object> data)
	{
		settings = EventSettings.fromMessage(data);
		eggs = EasterEggs.Settings.of(data.get("easterEggs"));
		shared = RelayContract.shared(data.get("shared"));
		quietStart = (int) RelayContract.number(data.get("quietStart"), 0);
		quietEnd = (int) RelayContract.number(data.get("quietEnd"), 0);
		DiscordSender s = sender;
		if (s != null)
		{
			s.quietHours(quietStart, quietEnd);
		}
	}

	/** Relay's own webhooks and switch, for the sender to sign into a share and to apply the board's keeper rule. */
	void sendReady()
	{
		send(RelayContract.READY, RelayContract.ready(VERSION, config.discordEnabled(), connections.legacySettings()));
	}

	private void send(String name, Map<String, Object> data)
	{
		eventBus.post(new PluginMessage(RelayContract.NAMESPACE, name, data));
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!DiscordRunnerConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		if (Connections.KEY.equals(event.getKey()))
		{
			// Saved by the panel (or another client of the config): take the saved list.
			Connections saved = Connections.parse(gson, config.connections());
			if (saved != null)
			{
				connections = saved;
			}
		}
		sendReady();
		clientThread.invokeLater(this::warnBadWebhooks);
	}

	/**
	 * Client thread. One {@code event} message: a line for the digest, a summary for this member's open moment,
	 * and/or a post now. A message without a structured event is a plain post from any plugin.
	 */
	private void event(Map<String, Object> data)
	{
		GroupEvent event = RelayContract.event(data);
		if (event == null)
		{
			if (RelayContract.bool(data.get("post")))
			{
				plainPost(data);
			}
			return;
		}
		if (!event.isValid())
		{
			return;
		}
		if (RelayContract.bool(data.get("digest")))
		{
			toDigest(event);
		}
		if (RelayContract.bool(data.get("attach")))
		{
			batch.attach(event);
		}
		if (RelayContract.bool(data.get("post")))
		{
			toDiscord(event, RelayContract.string(data.get("screenshot")));
		}
	}

	private void plainPost(Map<String, Object> data)
	{
		List<Connections.Target> targets = targetsForChannel(RelayContract.channel(data));
		Map<String, String> payloads = new java.util.LinkedHashMap<>();
		for (Connections.Target t : targets)
		{
			String json = RelayContract.plainPayload(gson, data, DiscordStyle.EMBED,config.discordMention(),
				t.username);
			if (json != null)
			{
				payloads.put(t.url + "\n" + t.id, json);
			}
		}
		if (payloads.isEmpty())
		{
			return;
		}
		boolean frame = RelayContract.SHOT_FRAME.equals(RelayContract.string(data.get("screenshot")));
		Consumer<byte[]> sendAll = png ->
		{
			for (Connections.Target t : targets)
			{
				String json = payloads.get(t.url + "\n" + t.id);
				if (json != null)
				{
					sender.post(t.url, json, png);
				}
			}
		};
		if (frame && config.discordScreenshot())
		{
			nextFrame(sendAll);
		}
		else
		{
			sendAll.accept(null);
		}
	}

	/** Client thread: the sender's {@code capture grave}, the frame of this player's death for its gravestone post. */
	private void captureGrave()
	{
		if (!config.discordScreenshot() || config.discordGravestoneScreenshot() != GraveScreenshot.DEATH)
		{
			return;
		}
		int key = graveShot.died();
		if (graveShot.ask(key))
		{
			drawManager.requestNextFrameListener(image -> executor.execute(() -> graveShot.keep(key, png(image))));
		}
	}

	/**
	 * Once per sender run: what GIM kept for its own posts before the split. Imported only where Relay holds
	 * nothing of its own yet, so a Relay that already posted keeps its own messages.
	 */
	private void legacy(Map<String, Object> data)
	{
		executor.execute(() ->
		{
			String statusBoard = RelayContract.string(data.get("statusBoard"));
			if (!statusBoard.isEmpty() && readData(BOARD_FILE) == null)
			{
				writeData(BOARD_FILE, statusBoard, "status-board");
				if (boardSaved != null && boardSaved.isEmpty())
				{
					boardSaved = statusBoard;
				}
			}
			String streaks = RelayContract.string(data.get("levelStreaks"));
			if (!streaks.isEmpty() && readData(LEVEL_FILE) == null)
			{
				writeData(LEVEL_FILE, streaks, "level-streaks");
				if (levelsLoaded && levels != null)
				{
					levels.restore(streaks, TimeUnit.MINUTES.toMillis(config.discordCombineLevels()));
				}
			}
			String groupedPosts = RelayContract.string(data.get("groupedPosts"));
			if (!groupedPosts.isEmpty() && readData(GROUPED_FILE) == null)
			{
				writeData(GROUPED_FILE, groupedPosts, "grouped-posts");
				if (groupedLoaded && grouped != null)
				{
					grouped.restore(groupedPosts, TimeUnit.MINUTES.toMillis(config.discordGroupPosts()));
				}
			}
		});
	}

	// ---- Settings ----

	private void migrate()
	{
		int renamed = LegacyGroupCopy.settings(store());
		if (renamed > 0)
		{
			log.debug("copied {} settings from the pre-rename group", renamed);
		}
		int copied = GimMigration.settings(store());
		if (copied > 0)
		{
			log.debug("copied {} Discord settings from the previous plugin", copied);
		}
	}

	private LegacyGroupCopy.Store store()
	{
		return new LegacyGroupCopy.Store()
		{
			@Override
			public List<String> keys(String group)
			{
				String prefix = group + ".";
				List<String> keys = new ArrayList<>();
				for (String full : configManager.getConfigurationKeys(prefix))
				{
					keys.add(full.substring(prefix.length()));
				}
				return keys;
			}

			@Override
			public String get(String group, String key)
			{
				return configManager.getConfiguration(group, key);
			}

			@Override
			public void set(String group, String key, String value)
			{
				configManager.setConfiguration(group, key, value);
			}

			@Override
			public String getProfile(String group, String key)
			{
				return configManager.getRSProfileConfiguration(group, key);
			}

			@Override
			public void setProfile(String group, String key, String value)
			{
				configManager.setRSProfileConfiguration(group, key, value);
			}
		};
	}

	/**
	 * Builds the connections once: the saved list, else the connections from the old fixed webhook settings (only
	 * the ones with a URL, so a fresh install starts with none), saved so this never runs again. A saved list, even
	 * one the player emptied, is never rebuilt, and the old keys are only read. Blank default connections an earlier
	 * version saved are dropped once, if the player never touched them.
	 */
	private void loadConnections()
	{
		Connections saved = Connections.parse(gson, config.connections());
		if (saved == null)
		{
			saved = Connections.fromLegacy(Webhooks.of(config));
			configManager.setConfiguration(DiscordRunnerConfig.GROUP, Connections.KEY, saved.toJson(gson));
		}
		else
		{
			Connections pruned = saved.withoutUntouchedDefaults();
			if (pruned != saved)
			{
				saved = pruned;
				configManager.setConfiguration(DiscordRunnerConfig.GROUP, Connections.KEY, saved.toJson(gson));
			}
		}
		connections = saved;
	}

	/** The connections now, for the sidebar panel. */
	Connections connections()
	{
		return connections;
	}

	/** Saves {@code next} as the connections (the panel's edit) and uses it at once. */
	void saveConnections(Connections next)
	{
		connections = next;
		configManager.setConfiguration(DiscordRunnerConfig.GROUP, Connections.KEY, next.toJson(gson));
	}

	/** Where posts of event kind {@code key} go now: empty when posting is off. The leader's shared webhooks fill in. */
	private List<Connections.Target> targets(String key)
	{
		if (!config.discordEnabled() || sender == null)
		{
			return Collections.emptyList();
		}
		return connections.withGroup(shared).targets(key);
	}

	private List<Connections.Target> targetsForChannel(Webhook channel)
	{
		if (!config.discordEnabled() || sender == null)
		{
			return Collections.emptyList();
		}
		return connections.withGroup(shared).targetsForChannel(channel);
	}

	/** The poster name of the first connection that carries {@code hook}'s events; null for the webhook's own. */
	private String firstName(Webhook hook)
	{
		List<Connections.Target> ts = connections.withGroup(shared).targetsForChannel(hook);
		return ts.isEmpty() ? null : ts.get(0).username;
	}

	/**
	 * Client thread. A webhook field that is set but not a Discord webhook link gets one chat line, naming the
	 * field and never the URL. Logged out, it waits for the login.
	 */
	private void warnBadWebhooks()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		Connections own = connections;
		List<String> lines = new ArrayList<>(webhookWarnings.check(own.urlFields()));
		lines.addAll(posterNames.check(own.customNames()));
		for (String line : lines)
		{
			chatMessageManager.queue(QueuedMessage.builder()
				.type(ChatMessageType.GAMEMESSAGE)
				.runeLiteFormattedMessage(line)
				.build());
		}
	}

	// ---- Timer ----

	/** Executor, once a second: the edited posts, the queue, the board and the digest's schedule. */
	private void tick()
	{
		try
		{
			loadLevels();
			levels.tick();
			saveLevels();
			loadGrouped();
			grouped.tick();
			saveGrouped();
			sender.pump();
			long now = System.currentTimeMillis();
			boardTick(now);
			digestTick(now);
		}
		catch (RuntimeException e)
		{
			// A scheduled task that throws is never run again; keep the pump alive.
			log.debug("relay tick failed", e);
		}
	}

	/** Timer: the live board, when the sender says this client keeps it and the Online status webhook is set. */
	private void boardTick(long now)
	{
		loadBoards();
		saveBoard();
		// One live message, so the first connection carrying online status keeps it.
		List<Connections.Target> online = boardKeep ? targets(GroupEvent.Type.ONLINE.name())
			: Collections.emptyList();
		String url = online.isEmpty() ? null : online.get(0).url;
		board.settle(boardSettled && boardSaved != null);
		board.target(url, () -> boardSaved);
		if (url != null)
		{
			String lines = boardLines;
			if (!lines.isEmpty())
			{
				board.show(lines, now);
			}
			boolean quiet = DiscordQueue.quiet(LocalTime.now().getHour(), quietStart, quietEnd);
			StatusBoard.Send send = board.next(now, quiet, LocalDate.now().toEpochDay(), config.discordRepostBoard());
			if (send != null)
			{
				board.send(sender, send, StatusBoard.payload(gson, send, DiscordStyle.EMBED,
					online.get(0).username), System::currentTimeMillis);
			}
		}
		saveBoard();
	}

	private void loadBoards()
	{
		if (boardSaved == null)
		{
			String text = readData(BOARD_FILE);
			boardSaved = text == null ? "" : text;
		}
	}

	/** Timer, and shutdown: a changed board id, written to the plugin's file at once. */
	private void saveBoard()
	{
		String before = boardSaved;
		String line = before == null ? null : board.takeSaved();
		if (line == null)
		{
			return;
		}
		String text = StatusBoard.merge(before, line);
		boardSaved = text;
		writeData(BOARD_FILE, text, "status-board");
	}

	private void loadLevels()
	{
		if (!levelsLoaded)
		{
			levels.restore(readData(LEVEL_FILE), TimeUnit.MINUTES.toMillis(config.discordCombineLevels()));
			levelsLoaded = true;
		}
	}

	private void saveLevels()
	{
		writeData(LEVEL_FILE, levelsLoaded ? levels.saved() : null, "level-streaks");
	}

	private void loadGrouped()
	{
		if (!groupedLoaded)
		{
			grouped.restore(readData(GROUPED_FILE), TimeUnit.MINUTES.toMillis(config.discordGroupPosts()));
			groupedLoaded = true;
		}
	}

	private void saveGrouped()
	{
		writeData(GROUPED_FILE, groupedLoaded ? grouped.saved() : null, "grouped-posts");
	}

	private Filepath dataFile(String name) throws Exception
	{
		return pluginDirectory.call().joinSegment(name);
	}

	/** A plugin data file's text; null when it is missing or unreadable. */
	private String readData(String file)
	{
		try
		{
			String own = PluginFiles.read(dataFile(file));
			if (own != null)
			{
				return own;
			}
			// Pre-rename data directory, read while the new one has no such file; the next write goes to the new one.
			return PluginFiles.read(pluginDirectory.call().getParent().joinSegment(LegacyGroupCopy.OLD_DIR)
				.joinSegment(file));
		}
		catch (Exception e)
		{
			log.debug("could not read {}", file, e);
			return null;
		}
	}

	private void writeData(String file, String text, String what)
	{
		if (text == null)
		{
			return;
		}
		try
		{
			PluginFiles.write(dataFile(file), text, what);
		}
		catch (Exception e)
		{
			log.debug("could not write {}", file, e);
		}
	}

	// ---- The daily digest ----

	/** Client thread, at a login or profile change: this profile's held digest, GIM's carried over once. */
	private void loggedIn()
	{
		LegacyGroupCopy.digest(store());
		GimMigration.digest(store());
		String lines = configManager.getRSProfileConfiguration(DiscordRunnerConfig.GROUP, GimMigration.DIGEST_KEY);
		String last = configManager.getRSProfileConfiguration(DiscordRunnerConfig.GROUP,
			GimMigration.DIGEST_LAST_KEY);
		synchronized (digestLock)
		{
			digest = Digest.parse(lines);
			digestLastAt = parseTime(last);
		}
		warnBadWebhooks();
	}

	private static long parseTime(String saved)
	{
		try
		{
			return saved == null ? 0 : Long.parseLong(saved);
		}
		catch (NumberFormatException e)
		{
			return 0;
		}
	}

	/** Client thread: one of this player's events as a line of its category's daily digest. */
	private void toDigest(GroupEvent event)
	{
		if (targets(Connections.DIGEST).isEmpty())
		{
			return;
		}
		// A compact line, "450K": the digest sums a whole day. A 0 gp death has no value line, so without an egg
		// there is nothing to list.
		String words = DiscordWebhook.words(event, Amounts.GAME.words(items), egg(Collections.singletonList(event)));
		if (words == null)
		{
			return;
		}
		String saved;
		synchronized (digestLock)
		{
			if (digest == null)
			{
				// No profile loaded yet: nothing to keep it under.
				return;
			}
			digest.add(event, words.replace('\n', ' '));
			saved = digest.save();
		}
		configManager.setRSProfileConfiguration(DiscordRunnerConfig.GROUP, GimMigration.DIGEST_KEY, saved);
	}

	/** Timer: the daily digest when due. A first run records the time and sends nothing. */
	private void digestTick(long now)
	{
		EventSettings s = settings;
		synchronized (digestLock)
		{
			if (digest == null || s.digest.isEmpty())
			{
				return;
			}
			if (digestLastAt <= 0)
			{
				digestLastAt = now;
				configManager.setRSProfileConfiguration(DiscordRunnerConfig.GROUP, GimMigration.DIGEST_LAST_KEY,
					Long.toString(now));
				return;
			}
			if (!Digest.dailyDue(digestLastAt, now, s.digestHour, ZoneId.systemDefault()))
			{
				return;
			}
			List<Connections.Target> to = targets(Connections.DIGEST);
			// Draining first would lose the day's lines when the webhook has been cleared.
			if (!to.isEmpty())
			{
				postDigest(to, s, digestLastAt, now);
			}
			digestLastAt = now;
			configManager.setRSProfileConfiguration(DiscordRunnerConfig.GROUP, GimMigration.DIGEST_KEY, digest.save());
			configManager.setRSProfileConfiguration(DiscordRunnerConfig.GROUP, GimMigration.DIGEST_LAST_KEY,
				Long.toString(now));
		}
	}

	/**
	 * The day's digest as one embed per section ({@link DigestPost}), split over as many posts as Discord's limits
	 * need, to the Daily digest webhook under its poster name. Holds {@link #digestLock}.
	 */
	private void postDigest(List<Connections.Target> to, EventSettings s, long from, long now)
	{
		Map<GroupEvent.Category, List<Digest.Entry>> held = new EnumMap<>(GroupEvent.Category.class);
		for (GroupEvent.Category category : s.digest)
		{
			held.put(category, digest.drain(category));
		}
		List<DigestPost.Section> sections = DigestPost.sections(held, items, config.discordDigestHideRoundTrips());
		ZoneId zone = ZoneId.systemDefault();
		String footer = DigestPost.footer(from, now, Digest.nextDaily(now, s.digestHour, zone), zone);
		for (Connections.Target t : to)
		{
			for (String json : DigestPost.payloads(gson, sections, DiscordStyle.EMBED,t.username, footer, now))
			{
				sender.post(t.url, json, null);
			}
		}
	}

	// ---- Posts ----

	/** Client thread. One event posted now; kinds that share a moment wait in {@link #batch}. */
	private void toDiscord(GroupEvent event, String screenshot)
	{
		List<Connections.Target> to = targets(event.type.name());
		if (to.isEmpty())
		{
			return;
		}
		if (event.broadcast)
		{
			to.forEach(t -> broadcastToDiscord(t, event));
			return;
		}
		DiscordMerge.Family family = DiscordMerge.family(event.type);
		if (family == null)
		{
			GraveShot.Choice shot = picture(event, screenshot);
			post(to, DiscordMerge.single(event, discordWords()), Collections.singletonList(event), shot.picture,
				shot.png);
			return;
		}
		List<DiscordBatch.Pending> done = new ArrayList<>();
		DiscordBatch.Pending moment = batch.add(event, System.currentTimeMillis(),
			DiscordMerge.window(family, settings), done);
		if (moment.events.size() == 1 && !done.contains(moment) && config.discordScreenshot()
			&& event.type != GroupEvent.Type.LEVEL_UP && !RelayContract.SHOT_NONE.equals(screenshot))
		{
			// The frame of the moment itself, not of whenever the post goes out (a death's respawn).
			// A death's gravestone frame is captured on its own (captureGrave), so this one may be cropped.
			Rectangle chat = ChatCrop.chatOnly(event.type) ? chatBounds() : null;
			Dimension real = chat == null ? null : client.getRealDimensions();
			drawManager.requestNextFrameListener(image -> executor.execute(() ->
				moment.screenshot = png(ChatCrop.crop(ImageUtil.bufferedImageFromImage(image), chat, real))));
		}
		done.forEach(this::flush);
	}

	/** Another member's moment: never merged with this player's own, never a screenshot of this screen. */
	private void broadcastToDiscord(Connections.Target to, GroupEvent event)
	{
		List<GroupEvent> one = Collections.singletonList(event);
		DiscordMerge.Post single = DiscordMerge.single(event, discordWords());
		Consumer<byte[]> streak = combineLevels(to,
			LevelThreads.combinableBroadcast(event) == null ? null : one, single, one);
		if (streak != null)
		{
			streak.accept(null);
			return;
		}
		post(Collections.singletonList(to), single, one, false, null);
	}

	/** The picture for a post made at once: as the sender says, a gravestone's by 'Grave picture'. */
	private GraveShot.Choice picture(GroupEvent event, String screenshot)
	{
		if (RelayContract.SHOT_GRAVE.equals(screenshot) || event.type == GroupEvent.Type.GRAVESTONE_EXPIRING)
		{
			return graveShot.choose(config.discordGravestoneScreenshot(), config.discordScreenshot());
		}
		if (RelayContract.SHOT_NONE.equals(screenshot) || event.type == GroupEvent.Type.ONLINE)
		{
			return GraveShot.Choice.NOTHING;
		}
		return GraveShot.Choice.NEXT_FRAME;
	}

	/** Names and prices, amounts read the Discord way: "450K (450,001)". */
	private ItemLookup discordWords()
	{
		return Amounts.BOTH.words(items);
	}

	/** Client thread. One held moment as one post; a level-up's waits for its picture ({@link LevelShot}). */
	private void flush(DiscordBatch.Pending moment)
	{
		DiscordMerge.Post post = DiscordMerge.merge(moment.events, settings, discordWords());
		List<Connections.Target> to = post == null ? Collections.emptyList() : targets(post.lead.type.name());
		List<Consumer<byte[]>> sends = new ArrayList<>();
		for (Connections.Target t : to)
		{
			Consumer<byte[]> one = combineLevels(t, LevelThreads.combinable(moment.events), post, moment.events);
			sends.add(one != null ? one : poster(t, post, moment.events, true));
		}
		Consumer<byte[]> send = all(sends);
		if (send == null)
		{
			return;
		}
		GroupEvent level = moment.events.stream().filter(e -> e.type == GroupEvent.Type.LEVEL_UP).findFirst()
			.orElse(null);
		if (!config.discordScreenshot() || moment.screenshot != null)
		{
			send.accept(moment.screenshot);
		}
		else if (level != null)
		{
			levelShot.hold(level.text, level.number, level.at, send);
			shootLevels(System.currentTimeMillis());
		}
		else
		{
			nextFrame(send, ChatCrop.allChatOnly(moment.events));
		}
	}

	private void shootLevels(long now)
	{
		levelShot.due(now).forEach(this::shoot);
	}

	private void shoot(LevelShot.Held shot)
	{
		nextFrame(png -> shot.sends.forEach(send -> send.accept(png)), true);
	}

	/** A moment of one member's level-ups joins their streak post when 'Combine level-ups' is on; else null. */
	private Consumer<byte[]> combineLevels(Connections.Target to, List<GroupEvent> levelUps, DiscordMerge.Post first,
		List<GroupEvent> events)
	{
		String url = to.url;
		long window = TimeUnit.MINUTES.toMillis(config.discordCombineLevels());
		if (window <= 0 || levelUps == null)
		{
			return null;
		}
		String egg = egg(events);
		return png ->
		{
			String json = DiscordWebhook.payload(gson, first, discordWords(), DiscordStyle.EMBED,
				config.discordMention(), png != null, egg, to.username);
			levels.level(url, levelUps, window, png, json);
		};
	}

	/** The Easter egg line for a moment's events; null when Easter eggs are off or none applies. */
	private String egg(List<GroupEvent> events)
	{
		return EasterEggs.line(events, items, eggs);
	}

	/** One consumer that hands the picture to each of {@code sends}; null when there are none. */
	private static Consumer<byte[]> all(List<Consumer<byte[]>> sends)
	{
		List<Consumer<byte[]>> live = new ArrayList<>();
		for (Consumer<byte[]> s : sends)
		{
			if (s != null)
			{
				live.add(s);
			}
		}
		if (live.isEmpty())
		{
			return null;
		}
		return png -> live.forEach(s -> s.accept(png));
	}

	private void post(List<Connections.Target> to, DiscordMerge.Post post, List<GroupEvent> events, boolean picture,
		byte[] shot)
	{
		List<Consumer<byte[]>> sends = new ArrayList<>();
		for (Connections.Target t : to)
		{
			sends.add(poster(t, post, events, picture));
		}
		Consumer<byte[]> send = all(sends);
		if (send == null)
		{
			return;
		}
		if (!picture || !config.discordScreenshot() || shot != null)
		{
			send.accept(shot);
			return;
		}
		nextFrame(send, ChatCrop.allChatOnly(events));
	}

	/**
	 * Client thread. What sends a post, given its picture; null for nothing to say. Within 'Group posts', a kind
	 * that groups joins its member's message for that kind.
	 */
	private Consumer<byte[]> poster(Connections.Target to, DiscordMerge.Post post, List<GroupEvent> events,
		boolean picture)
	{
		String url = to.url;
		boolean picked = picture && config.discordScreenshot();
		ItemLookup words = discordWords();
		String egg = egg(events);
		String mention = config.discordMention();
		String username = to.username;
		String json = DiscordWebhook.payload(gson, post, words, DiscordStyle.EMBED, mention, picked, egg, username);
		if (json == null)
		{
			return null;
		}
		if (picked && config.discordPickupShot() && pickable(post))
		{
			return pickupPost(url, json, post.lead.items);
		}
		long window = TimeUnit.MINUTES.toMillis(config.discordGroupPosts());
		boolean pings = post.big && mention != null && !mention.trim().isEmpty();
		EventThreads.Moment moment = window <= 0 ? null
			: EventPosts.moment(gson, url, post, words, egg, username, pings, DeathBoard.row(events, words));
		if (moment != null)
		{
			return png -> grouped.add(moment, json, picked ? png : null, window);
		}
		return png -> sender.post(url, json, picked ? png : null);
	}

	/** A post of this player's own drop, with items to pick up. */
	private static boolean pickable(DiscordMerge.Post post)
	{
		return post.lead.type == GroupEvent.Type.DROP && !post.lead.broadcast && !post.lead.items.isEmpty();
	}

	/** Client thread. A drop's post on its own, then watched for its pickup: {@link #pickedUp} edits it. */
	private Consumer<byte[]> pickupPost(String url, String json, Map<Integer, Integer> dropped)
	{
		Player me = client.getLocalPlayer();
		if (me == null)
		{
			return png -> sender.post(url, json, png);
		}
		WorldPoint at = me.getWorldLocation();
		Map<Integer, Integer> baseline = inventoryCounts();
		long expires = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(config.discordPickupMinutes());
		return png -> sender.post(url, json, png, (status, id) ->
		{
			if (EditedThreads.ok(status) && id != null && png != null)
			{
				pickups.add(new PickupWatch.Watch(url, id, json, png, dropped, baseline, at.getX(), at.getY(),
					at.getPlane(), expires));
			}
		});
	}

	/** Client thread. The inventory's amounts by item id. */
	private Map<Integer, Integer> inventoryCounts()
	{
		Map<Integer, Integer> counts = new TreeMap<>();
		ItemContainer inv = client.getItemContainer(InventoryID.INV);
		if (inv != null)
		{
			for (Item item : inv.getItems())
			{
				if (item.getId() > 0)
				{
					// Canonical, as the sender's drop ids are: a noted drop matches its picked-up notes.
					counts.merge(itemManager.canonicalize(item.getId()), item.getQuantity(), Integer::sum);
				}
			}
		}
		return counts;
	}

	private void pickedUp(PickupWatch.Watch w)
	{
		String edit = DiscordWebhook.pickupEdit(gson, w.json);
		if (edit != null)
		{
			nextFrame(png -> sender.edit(w.url, w.messageId, edit, w.shot, png, null));
		}
	}

	/** The ScreenshotPlugin pattern: the next drawn frame, encoded off the client thread. */
	private void nextFrame(Consumer<byte[]> send)
	{
		nextFrame(send, false);
	}

	/** {@code chatOnly}: the chat box alone ({@link ChatCrop}) when the setting is on and the chat is showing. */
	private void nextFrame(Consumer<byte[]> send, boolean chatOnly)
	{
		Rectangle chat = chatOnly ? chatBounds() : null;
		Dimension real = chat == null ? null : client.getRealDimensions();
		drawManager.requestNextFrameListener(image -> executor.execute(() ->
			send.accept(png(ChatCrop.crop(ImageUtil.bufferedImageFromImage(image), chat, real)))));
	}

	/** Client thread. The chat box's canvas bounds; null when chat-only crops are off or the chat is not showing. */
	private Rectangle chatBounds()
	{
		if (!config.discordChatShot())
		{
			return null;
		}
		Widget w = client.getWidget(InterfaceID.Chatbox.UNIVERSE);
		return w == null || w.isHidden() ? null : w.getBounds();
	}

	private static byte[] png(Image image)
	{
		try
		{
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(ImageUtil.bufferedImageFromImage(image), "png", out);
			return out.toByteArray();
		}
		catch (IOException e)
		{
			log.debug("screenshot could not be encoded", e);
			return null;
		}
	}

	// ---- Game events ----

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		long now = System.currentTimeMillis();
		batch.due(now).forEach(this::flush);
		shootLevels(now);
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		// A level-up's picture waits for its chat line, so the chat box shows the level.
		if (event.getType() == ChatMessageType.GAMEMESSAGE && levelShot.chat(event.getMessage(),
			System.currentTimeMillis()))
		{
			shootLevels(System.currentTimeMillis());
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		GameState state = event.getGameState();
		if (state == GameState.HOPPING || state == GameState.LOGIN_SCREEN)
		{
			// No ticks until the new world loads, or the next login: post the held moments now.
			batch.drain().forEach(this::flush);
			levelShot.drain().forEach(this::shoot);
		}
		if (state == GameState.LOGIN_SCREEN)
		{
			// A logout ends every level streak; an edit already owed still goes.
			levels.close();
			graveShot.free();
			synchronized (digestLock)
			{
				digest = null;
			}
		}
		if (state == GameState.LOGGED_IN)
		{
			loggedIn();
		}
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		if (client.getGameState() == GameState.LOGGED_IN)
		{
			loggedIn();
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		if (event.getContainerId() != InventoryID.INV || pickups.size() == 0)
		{
			return;
		}
		Player me = client.getLocalPlayer();
		if (me == null)
		{
			return;
		}
		WorldPoint at = me.getWorldLocation();
		for (PickupWatch.Watch w : pickups.inventory(inventoryCounts(), at.getX(), at.getY(), at.getPlane(),
			System.currentTimeMillis()))
		{
			pickedUp(w);
		}
	}
}
