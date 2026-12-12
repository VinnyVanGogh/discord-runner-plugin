package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.lang.reflect.Method;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.ui.NavigationButton;
import org.junit.Test;

/**
 * Guards the removal of the "Sidebar position" setting: RuneLite's own drag order replaces it, so the icon has a
 * fixed priority and an old {@code discord-runner.sidebarPosition} value left in a profile is simply ignored.
 */
public class SidebarPositionTest
{
	private static final String REMOVED_KEY = "sidebarPosition";

	@Test
	public void configHasNoSidebarPositionItem()
	{
		for (Method m : DiscordRunnerConfig.class.getDeclaredMethods())
		{
			ConfigItem item = m.getAnnotation(ConfigItem.class);
			if (item != null)
			{
				assertTrue("config still declares " + item.keyName(), !REMOVED_KEY.equals(item.keyName()));
			}
			assertTrue("config still has method " + m.getName(), !REMOVED_KEY.equals(m.getName()));
		}
	}

	@Test
	public void pluginUsesFixedPriorityAndDoesNotRebuildTheNavOnConfigChange()
	{
		assertEquals(7, DiscordRunnerPlugin.NAV_PRIORITY);
		for (Method m : DiscordRunnerPlugin.class.getDeclaredMethods())
		{
			assertTrue("plugin still has " + m.getName(), !"onConfigChanged".equals(m.getName()));
		}
	}

	/** A stale stored sidebarPosition is never read, so startup-time button building is unaffected by it. */
	@Test
	public void buttonIsBuiltAtFixedPriorityWithAnOldValueInConfig()
	{
		DiscordRunnerPlugin plugin = new DiscordRunnerPlugin();
		// Any config object works: the plugin must not consult a stored sidebarPosition at all.
		plugin.config = new DiscordRunnerConfig()
		{
		};
		plugin.panel = new ConnectionsPanel(new ConnectionsPanel.Host()
		{
			@Override
			public Connections connections()
			{
				return Connections.empty();
			}

			@Override
			public void saveConnections(Connections next)
			{
			}

			@Override
			public Gson gson()
			{
				return new Gson();
			}

			@Override
			public boolean posting()
			{
				return false;
			}

			@Override
			public void setPosting(boolean on)
			{
			}
		});

		NavigationButton button = plugin.buildButton();

		assertNotNull(button);
		assertEquals(7, button.getPriority());
		assertEquals(DiscordRunnerPlugin.NAME, button.getTooltip());
	}
}
