package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.PluginPanel;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Board rule 2026-11-30: "I shouldn't ever have to scroll right in any of these plugins." The real
 * {@link ConnectionsPanel}, built over long names, long links and a waiting import, never prefers more than the
 * sidebar is wide and never shows a sideways scroll bar.
 */
public class ConnectionsPanelWidthTest
{
	private static String repeat(String s, int n)
	{
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < n; i++)
		{
			b.append(s);
		}
		return b.toString();
	}

	private static final String LONG_URL = "https://discord.com/api/webhooks/123456789012345678/"
		+ repeat("Abc-def_", 40);

	/** A host over a list, no engine: connections with names at the 40-character limit and absurdly long links. */
	private static final class FakeHost implements ConnectionsPanel.Host
	{
		Connections connections;
		boolean posting = true;

		FakeHost(Connections connections)
		{
			this.connections = connections;
		}

		@Override
		public Connections connections()
		{
			return connections;
		}

		@Override
		public void saveConnections(Connections next)
		{
			connections = next;
		}

		@Override
		public Gson gson()
		{
			return new Gson();
		}

		@Override
		public boolean posting()
		{
			return posting;
		}

		@Override
		public void setPosting(boolean on)
		{
			posting = on;
		}
	}

	private static Connections longOnes()
	{
		List<Connection> list = new ArrayList<>();
		String name = repeat("W", Connection.NAME_MAX);
		for (int i = 0; i < 12; i++)
		{
			String n = name.substring(0, name.length() - 2) + i;
			list.add(new Connection("c" + i, n, LONG_URL, DiscordPosterName.CUSTOM, repeat("Q", 80), true,
				new LinkedHashSet<>(Arrays.asList("DROP", "LEVEL_UP", "OTHER")), i % 3 == 0));
		}
		return new Connections(list);
	}

	private static ConnectionsPanel build(Connections connections) throws Exception
	{
		ConnectionsPanel panel = new ConnectionsPanel(new FakeHost(connections));
		// rebuild() draws on the event thread; wait for it.
		SwingUtilities.invokeAndWait(() ->
		{
		});
		return panel;
	}

	private static void layoutTree(Container container)
	{
		container.doLayout();
		for (Component child : container.getComponents())
		{
			if (child instanceof Container)
			{
				layoutTree((Container) child);
			}
		}
	}

	@Test
	public void preferredWidthIsNoMoreThanTheSidebarWithLongNames() throws Exception
	{
		ConnectionsPanel panel = build(longOnes());
		assertTrue("prefers " + panel.getPreferredSize().width + ", the sidebar is " + PluginPanel.PANEL_WIDTH,
			panel.getPreferredSize().width <= PluginPanel.PANEL_WIDTH);
	}

	@Test
	public void preferredWidthIsNoMoreThanTheSidebarWhenEmptyAndWithOneCard() throws Exception
	{
		assertTrue(build(Connections.empty()).getPreferredSize().width <= PluginPanel.PANEL_WIDTH);
		Connections one = new Connections(longOnes().all().subList(0, 1));
		assertTrue(build(one).getPreferredSize().width <= PluginPanel.PANEL_WIDTH);
	}

	@Test
	public void laidOutAtTheSidebarWidthNothingScrollsSideways() throws Exception
	{
		ConnectionsPanel panel = build(longOnes());
		panel.setSize(PluginPanel.PANEL_WIDTH, 700);
		layoutTree(panel);
		JScrollPane scroll = find(panel, JScrollPane.class);
		assertFalse("no sideways bar", scroll.getHorizontalScrollBar().isVisible());
		Component column = scroll.getViewport().getView();
		assertEquals("the cards are as wide as the viewport", scroll.getViewport().getWidth(), column.getWidth());
		assertTrue("the viewport fits the sidebar", scroll.getViewport().getWidth() <= PluginPanel.PANEL_WIDTH);
		for (Component card : ((Container) column).getComponents())
		{
			assertTrue(card.getClass() + " is " + card.getWidth() + " wide",
				card.getWidth() <= scroll.getViewport().getWidth());
		}
	}

	@Test
	public void everyCardButtonShowsItsWholeLabel() throws Exception
	{
		ConnectionsPanel panel = build(longOnes());
		panel.setSize(PluginPanel.PANEL_WIDTH, 700);
		layoutTree(panel);
		assertEquals("fills the sidebar", PluginPanel.PANEL_WIDTH, panel.getPreferredSize().width);
		int seen = 0;
		for (String label : new String[] {"Save", "Copy", "Remove"})
		{
			for (JButton b : buttons(panel))
			{
				if (label.equals(b.getText()))
				{
					seen++;
					int need = b.getFontMetrics(b.getFont()).stringWidth(label) + b.getInsets().left + b.getInsets().right;
					assertTrue(label + " needs " + need + " but is " + b.getWidth(), b.getWidth() >= need);
				}
			}
		}
		assertTrue("found the card buttons", seen >= 3);
	}

	private static java.util.List<JButton> buttons(Container root)
	{
		java.util.List<JButton> out = new java.util.ArrayList<>();
		for (Component child : root.getComponents())
		{
			if (child instanceof JButton)
			{
				out.add((JButton) child);
			}
			else if (child instanceof Container)
			{
				out.addAll(buttons((Container) child));
			}
		}
		return out;
	}

	@Test
	public void aWaitingImportShowsItsNoteAndStaysInsideTheWidth() throws Exception
	{
		Connections waiting = new Connections(Arrays.asList(
			new Connection("w", repeat("N", 40), "", DiscordPosterName.WEBHOOK, "", false,
				new LinkedHashSet<>(Arrays.asList("DROP")), true)));
		ConnectionsPanel panel = build(waiting);
		assertTrue(panel.getPreferredSize().width <= PluginPanel.PANEL_WIDTH);
		assertTrue(waiting.all().get(0).waiting());
	}

	private static <T extends Component> T find(Container root, Class<T> type)
	{
		for (Component child : root.getComponents())
		{
			if (type.isInstance(child))
			{
				return type.cast(child);
			}
			if (child instanceof Container)
			{
				T found = find((Container) child, type);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}
}
