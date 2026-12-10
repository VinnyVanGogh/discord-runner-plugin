package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;

/**
 * Discord Runner: posts other plugins' events to the Discord webhooks the player adds. Plugins talk to it only
 * through RuneLite's {@code PluginMessage} on the event bus, namespace {@code discord-runner}
 * (docs/contracts/discord-runner-v1.md); GIM Utilities is the first sender, and any plugin may send plain posts.
 * The player's webhooks are named connections, edited in the sidebar panel ({@link ConnectionsPanel}).
 */
@Slf4j
@PluginDescriptor(
	name = "Discord Runner",
	// The Plugin Hub name. getPluginDirectory() (the Filepath API, required for
	// new Hub plugins) is .runelite/plugin-data/discord-runner. Frozen like the
	// config group: changing it orphans every user's files.
	internalName = "discord-runner",
	description = "Posts events from your plugins to Discord webhooks you add",
	// The third-party warning sits on 'Post to Discord' (DiscordRunnerConfig.discordEnabled), which defaults off:
	// RuneLite 1.13.8's @PluginDescriptor has no warning attribute.
	tags = {"discord", "webhook", "group", "ironman", "gim", "discordrunner"}
)
public class DiscordRunnerPlugin extends Plugin
{
	/** The name chat lines lead with. */
	static final String NAME = "Discord Runner";

	@Inject
	private RelayEngine engine;

	@Inject
	ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	DiscordRunnerConfig config;

	@Inject
	private Gson gson;

	NavigationButton button;

	ConnectionsPanel panel;

	@Provides
	DiscordRunnerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(DiscordRunnerConfig.class);
	}

	@Override
	protected void startUp()
	{
		// The engine builds the connections (from the old settings on first run) before the panel reads them.
		engine.startUp(this::getPluginDirectory);
		panel = new ConnectionsPanel(new ConnectionsPanel.Host()
			{
				@Override
				public Connections connections()
				{
					return engine.connections();
				}

				@Override
				public void saveConnections(Connections next)
				{
					engine.saveConnections(next);
				}

				@Override
				public Gson gson()
				{
					return gson;
				}

				@Override
				public boolean posting()
				{
					return config.discordEnabled();
				}

				@Override
				public void setPosting(boolean on)
				{
					configManager.setConfiguration(DiscordRunnerConfig.GROUP, "discordEnabled", on);
				}
			});
		button = buildButton(config.sidebarPosition());
		clientToolbar.addNavigation(button);
	}

	/** A sidebar button at {@code priority} for the one connections panel, with the plugin icon. */
	NavigationButton buildButton(int priority)
	{
		return NavigationButton.builder()
			.tooltip(NAME)
			.icon(icon())
			.priority(priority)
			.panel(panel)
			.build();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!DiscordRunnerConfig.GROUP.equals(event.getGroup())
			|| !DiscordRunnerConfig.KEY_SIDEBAR_POSITION.equals(event.getKey()) || button == null)
		{
			return;
		}
		// Swap the button; the panel and its state are reused.
		removeButton(button);
		button = buildButton(config.sidebarPosition());
		addButton(button);
	}

	/** Seams over the toolbar (ClientToolbar cannot be subclassed), so a test can watch the swap. */
	void addButton(NavigationButton b)
	{
		clientToolbar.addNavigation(b);
	}

	void removeButton(NavigationButton b)
	{
		clientToolbar.removeNavigation(b);
	}

	@Override
	protected void shutDown()
	{
		if (button != null)
		{
			clientToolbar.removeNavigation(button);
			button = null;
		}
		panel = null;
		// Never blocks: the engine cancels its timer with cancel(false) and drops unsent posts.
		engine.shutDown();
	}

	/** The plugin icon (icon.png beside this class), scaled to the 16x16 the sidebar draws. */
	static BufferedImage icon()
	{
		return ImageUtil.resizeImage(ImageUtil.loadImageResource(DiscordRunnerPlugin.class, "icon.png"), 16, 16);
	}
}
