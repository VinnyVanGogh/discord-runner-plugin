package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.ui.NavigationButton;
import org.junit.Test;

public class SidebarPositionTest
{
	/** Records every add and remove the plugin sends to the toolbar. */
	static final class Recorder extends DiscordRunnerPlugin
	{
		final List<NavigationButton> added = new ArrayList<>();
		final List<NavigationButton> removed = new ArrayList<>();

		@Override
		void addButton(NavigationButton button)
		{
			added.add(button);
		}

		@Override
		void removeButton(NavigationButton button)
		{
			removed.add(button);
		}
	}

	private static ConfigChanged changed(String group, String key)
	{
		ConfigChanged e = new ConfigChanged();
		e.setGroup(group);
		e.setKey(key);
		return e;
	}

	@Test
	public void defaultIsSeven()
	{
		DiscordRunnerConfig config = new DiscordRunnerConfig()
		{
		};
		assertEquals(7, config.sidebarPosition());
	}

	/** The key is a constant on the config group (the item's keyName uses it), so no reflection is needed. */
	@Test
	public void keyIsDeclaredOnTheConfigGroup()
	{
		assertEquals("sidebarPosition", DiscordRunnerConfig.KEY_SIDEBAR_POSITION);
		assertEquals("discord-runner", DiscordRunnerConfig.GROUP);
		assertEquals(7, DiscordRunnerConfig.DEFAULT_SIDEBAR_POSITION);
	}

	private static ConnectionsPanel newPanel()
	{
		return new ConnectionsPanel(new ConnectionsPanel.Host()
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
	}

	@Test
	public void changeSwapsTheButtonKeepingThePanel()
	{
		Recorder rec = new Recorder();
		DiscordRunnerPlugin plugin = rec;
		final int[] position = {7};
		plugin.config = new DiscordRunnerConfig()
		{
			@Override
			public int sidebarPosition()
			{
				return position[0];
			}
		};
		plugin.panel = newPanel();
		plugin.button = plugin.buildButton(7);
		NavigationButton old = plugin.button;
		rec.addButton(old);

		position[0] = -3;
		plugin.onConfigChanged(changed("discord-runner", "sidebarPosition"));

		assertEquals(1, rec.removed.size());
		assertSame(old, rec.removed.get(0));
		assertEquals(2, rec.added.size());
		NavigationButton next = rec.added.get(1);
		assertNotSame(old, next);
		assertEquals(-3, next.getPriority());
		assertSame(old.getPanel(), next.getPanel());
		assertSame(next, plugin.button);
	}

	@Test
	public void otherKeysAndGroupsAreIgnored()
	{
		Recorder rec = new Recorder();
		DiscordRunnerPlugin plugin = rec;
		plugin.config = new DiscordRunnerConfig()
		{
		};
		plugin.panel = newPanel();
		plugin.button = plugin.buildButton(7);

		plugin.onConfigChanged(changed("discord-runner", "discordEnabled"));
		plugin.onConfigChanged(changed("other", "sidebarPosition"));

		assertTrue(rec.added.isEmpty());
		assertTrue(rec.removed.isEmpty());
	}
}
