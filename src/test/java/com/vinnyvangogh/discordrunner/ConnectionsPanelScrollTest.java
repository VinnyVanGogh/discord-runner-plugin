package com.vinnyvangogh.discordrunner;

import java.awt.BorderLayout;
import java.awt.Dimension;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import net.runelite.client.ui.PluginPanel;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * RUNELITE-607: the connections list scrolls, so any number of cards cannot make the sidebar (and RuneLite's window)
 * taller than the screen, and it never scrolls sideways. Built the way {@link ConnectionsPanel} builds it, with
 * stand-in cards as tall as real ones, because the panel itself needs a live engine.
 */
public class ConnectionsPanelScrollTest
{
	private static final int CARD_HEIGHT = 340;

	private static JPanel card()
	{
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.add(new JLabel("a long webhook name that is wider than the sidebar could ever show on one line"));
		card.setPreferredSize(new Dimension(400, CARD_HEIGHT));
		return card;
	}

	/** The panel's shape: a PluginPanel that does not wrap, a top block, and the scroll pane in the centre. */
	private static PluginPanel panelWith(int cards, JScrollPane[] scrollOut, ConnectionsPanel.CardColumn[] columnOut)
	{
		PluginPanel panel = new PluginPanel(false)
		{
		};
		panel.setLayout(new BorderLayout());
		JPanel top = new JPanel();
		top.setPreferredSize(new Dimension(200, 120));
		panel.add(top, BorderLayout.NORTH);
		ConnectionsPanel.CardColumn column = new ConnectionsPanel.CardColumn();
		for (int i = 0; i < cards; i++)
		{
			column.add(card());
		}
		JScrollPane scroll = ConnectionsPanel.scrolling(column);
		panel.add(scroll, BorderLayout.CENTER);
		scrollOut[0] = scroll;
		columnOut[0] = column;
		return panel;
	}

	@Test
	public void twentyConnectionsKeepThePreferredHeightBounded()
	{
		JScrollPane[] scroll = new JScrollPane[1];
		ConnectionsPanel.CardColumn[] column = new ConnectionsPanel.CardColumn[1];
		PluginPanel twenty = panelWith(20, scroll, column);
		int unbounded = 20 * CARD_HEIGHT;
		int bound = 120 + ConnectionsPanel.VIEWPORT_HEIGHT + 2;
		assertTrue("column really is tall: " + column[0].getPreferredSize().height,
			column[0].getPreferredSize().height >= unbounded);
		assertTrue("panel prefers " + twenty.getPreferredSize().height, twenty.getPreferredSize().height <= bound);

		JScrollPane[] s2 = new JScrollPane[1];
		ConnectionsPanel.CardColumn[] c2 = new ConnectionsPanel.CardColumn[1];
		assertEquals("20 cards ask for no more than 1", panelWith(1, s2, c2).getPreferredSize().height,
			twenty.getPreferredSize().height);
	}

	@Test
	public void noHorizontalScrollbarAndTheColumnFollowsTheViewportWidth()
	{
		JScrollPane[] scroll = new JScrollPane[1];
		ConnectionsPanel.CardColumn[] column = new ConnectionsPanel.CardColumn[1];
		PluginPanel panel = panelWith(20, scroll, column);
		assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER, scroll[0].getHorizontalScrollBarPolicy());
		assertEquals(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, scroll[0].getVerticalScrollBarPolicy());

		panel.setSize(PluginPanel.PANEL_WIDTH, 700);
		layout(panel);
		assertFalse("no sideways bar", scroll[0].getHorizontalScrollBar().isVisible());
		assertTrue("the long list gets a vertical bar", scroll[0].getVerticalScrollBar().isVisible());
		assertEquals("the cards are as wide as the viewport", scroll[0].getViewport().getWidth(),
			column[0].getWidth());
	}

	@Test
	public void aShortListFillsNoMoreThanItNeedsAndShowsNoBar()
	{
		JScrollPane[] scroll = new JScrollPane[1];
		ConnectionsPanel.CardColumn[] column = new ConnectionsPanel.CardColumn[1];
		PluginPanel panel = panelWith(1, scroll, column);
		panel.setSize(PluginPanel.PANEL_WIDTH, 700);
		layout(panel);
		assertFalse(scroll[0].getVerticalScrollBar().isVisible());
		assertFalse(scroll[0].getHorizontalScrollBar().isVisible());
	}

	private static void layout(JPanel panel)
	{
		// validate() does nothing without a native peer, and these never open a window: lay out by hand, top down.
		layoutTree(panel);
	}

	private static void layoutTree(java.awt.Container container)
	{
		container.doLayout();
		for (java.awt.Component child : container.getComponents())
		{
			if (child instanceof java.awt.Container)
			{
				layoutTree((java.awt.Container) child);
			}
		}
	}
}
