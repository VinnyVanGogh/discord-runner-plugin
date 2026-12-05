package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.HeadlessException;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/**
 * The sidebar: every connection as a card, with Add. Each card edits one {@link Connection}: name, webhook URL
 * (hidden as dots, like the old secret settings), how its posts are signed, the event kinds routed to it, and an On
 * switch; plus Duplicate and Remove. All edits go through {@link RelayEngine#saveConnections}, which is also what
 * the plugin posts with, so the panel never holds state of its own. Export and Import share the connections without
 * their webhook links ({@link ConnectionShare}). It tracks the sidebar's width: nothing scrolls sideways.
 */
class ConnectionsPanel extends PluginPanel
{
	/** The poster choices as the panel words them; the saved value is the {@link DiscordPosterName} constant. */
	private static final Map<DiscordPosterName, String> POSTER_LABELS = new LinkedHashMap<>();

	static
	{
		POSTER_LABELS.put(DiscordPosterName.WEBHOOK, "Webhook's own name");
		POSTER_LABELS.put(DiscordPosterName.GIM_UTILITIES, "This connection's name");
		POSTER_LABELS.put(DiscordPosterName.CUSTOM, "Custom name");
	}

	/** What the panel reads and writes; the plugin backs it with the engine and the config, a test with a list. */
	interface Host
	{
		Connections connections();

		/** Saves {@code next} as the connections and uses it at once. */
		void saveConnections(Connections next);

		Gson gson();

		/** The master "Post to Discord" switch. */
		boolean posting();

		void setPosting(boolean on);
	}

	private final Host host;
	private final CardColumn list = new CardColumn();
	private final JCheckBox enabled = new JCheckBox("Post to Discord");
	/** Connections whose event list is open; kept across a rebuild. */
	private final Set<String> open = new LinkedHashSet<>();

	ConnectionsPanel(Host host)
	{
		super(false);
		this.host = host;
		setLayout(new BorderLayout());
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

		JPanel top = new JPanel();
		top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
		JLabel title = new JLabel("Discord connections");
		title.setForeground(Color.WHITE);
		top.add(title);
		top.add(Box.createVerticalStrut(4));
		enabled.addActionListener(e -> switchPosting(enabled.isSelected()));
		top.add(enabled);
		top.add(note("Webhook posts send your IP address to Discord, a 3rd-party server. Each connection routes the"
			+ " events you tick to one Discord webhook."));
		JButton add = new JButton("Add connection");
		add.addActionListener(e -> change(host.connections().add("")));
		top.add(Box.createVerticalStrut(6));
		top.add(add);
		top.add(Box.createVerticalStrut(4));
		JButton export = new JButton("Export");
		export.setToolTipText("Copies your connections to the clipboard, without the webhook links.");
		export.addActionListener(e -> exportToClipboard());
		JButton importer = new JButton("Import");
		importer.setToolTipText("Adds connections from exported text. Webhook links are never in it.");
		importer.addActionListener(e -> importFromDialog());
		JPanel share = new JPanel(new GridLayout(1, 2, 4, 0));
		share.setOpaque(false);
		share.add(export);
		share.add(importer);
		share.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(share);
		top.add(Box.createVerticalStrut(6));
		add(top, BorderLayout.NORTH);

		add(scrolling(list), BorderLayout.CENTER);
		rebuild();
	}

	/** The tallest the list's viewport asks for; the panel never prefers more, so the sidebar cannot outgrow the window. */
	static final int VIEWPORT_HEIGHT = 300;

	/**
	 * The connections list as the cards' column: it follows the viewport's width (so nothing scrolls sideways) and
	 * prefers at most {@link #VIEWPORT_HEIGHT}, however many cards it holds.
	 */
	static final class CardColumn extends JPanel implements Scrollable
	{
		CardColumn()
		{
			setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		}

		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			Dimension d = getPreferredSize();
			return new Dimension(Math.min(d.width, PluginPanel.PANEL_WIDTH), Math.min(d.height, VIEWPORT_HEIGHT));
		}

		@Override
		public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction)
		{
			return Math.max(16, visible.height - 16);
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}

	/** Wraps {@code column} in a vertical-only scroll pane with no border, the usual RuneLite sidebar shape. */
	static JScrollPane scrolling(JPanel column)
	{
		JScrollPane scroll = new JScrollPane(column, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(BorderFactory.createEmptyBorder());
		scroll.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
		scroll.getVerticalScrollBar().setUnitIncrement(16);
		return scroll;
	}

	@Override
	public void onActivate()
	{
		rebuild();
	}

	private static JTextArea note(String text)
	{
		JTextArea area = new JTextArea(text);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setEditable(false);
		area.setOpaque(false);
		area.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		area.setAlignmentX(Component.LEFT_ALIGNMENT);
		return area;
	}

	/** The master switch: turning it on shows the Plugin Hub's third-party warning first, as the setting does. */
	private void switchPosting(boolean on)
	{
		if (on && JOptionPane.showConfirmDialog(this, DiscordWebhook.WARNING + "\n\nTurn on Discord posting?",
			"Post to Discord", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
		{
			enabled.setSelected(false);
			return;
		}
		host.setPosting(on);
	}

	/** Saves {@code next} and redraws. */
	private void change(Connections next)
	{
		host.saveConnections(next);
		rebuild();
	}

	/** Never asks for more than the sidebar is wide, however long a name or link is: nothing scrolls sideways. */
	@Override
	public Dimension getPreferredSize()
	{
		Dimension d = super.getPreferredSize();
		return new Dimension(PluginPanel.PANEL_WIDTH, d.height);
	}

	/** Copies the share text (no webhook links) to the clipboard and says so. */
	private void exportToClipboard()
	{
		String text = ConnectionShare.export(host.gson(), host.connections());
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
		}
		catch (HeadlessException | IllegalStateException | SecurityException e)
		{
			JOptionPane.showMessageDialog(this, "The clipboard is not available, so nothing was copied.", "Export",
				JOptionPane.WARNING_MESSAGE);
			return;
		}
		int n = host.connections().all().size();
		JOptionPane.showMessageDialog(this, "Copied " + n + (n == 1 ? " connection" : " connections")
			+ " to the clipboard.\nWebhook links are not in it, only a one-way hash of each.", "Export",
			JOptionPane.INFORMATION_MESSAGE);
	}

	/** Asks for pasted share text and imports it; says what happened, or why nothing did. */
	private void importFromDialog()
	{
		JTextArea paste = new JTextArea(12, 28);
		paste.setLineWrap(true);
		JScrollPane box = new JScrollPane(paste, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		if (JOptionPane.showConfirmDialog(this, new Object[] {"Paste exported connections:", box},
			"Import connections", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION)
		{
			return;
		}
		ConnectionShare.Result result = ConnectionShare.importFrom(host.gson(), host.connections(), paste.getText());
		if (!result.ok())
		{
			JOptionPane.showMessageDialog(this, result.error, "Import", JOptionPane.WARNING_MESSAGE);
			return;
		}
		change(result.connections);
		JOptionPane.showMessageDialog(this, result.summary(), "Import", JOptionPane.INFORMATION_MESSAGE);
	}

	void rebuild()
	{
		Runnable draw = () ->
		{
			enabled.setSelected(host.posting());
			list.removeAll();
			if (host.connections().all().isEmpty())
			{
				list.add(note("No connections yet. Add one to choose a Discord webhook and the events it gets."));
			}
			for (Connection c : host.connections().all())
			{
				list.add(card(c));
				list.add(Box.createVerticalStrut(8));
			}
			list.revalidate();
			list.repaint();
		};
		if (SwingUtilities.isEventDispatchThread())
		{
			draw.run();
		}
		else
		{
			SwingUtilities.invokeLater(draw);
		}
	}

	private JPanel card(Connection c)
	{
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		card.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
		card.setAlignmentX(Component.LEFT_ALIGNMENT);

		JCheckBox on = new JCheckBox("On", c.enabled());
		on.setOpaque(false);
		on.addActionListener(e -> change(host.connections().replace(c.withEnabled(on.isSelected()))));
		JTextField name = new JTextField(c.name());
		name.setToolTipText(c.name());
		JPasswordField url = new JPasswordField(c.url());
		url.setToolTipText("From Discord channel settings, Integrations. Empty uses the Town Crier connection's, if you have one.");
		JComboBox<DiscordPosterName> poster = new JComboBox<>(DiscordPosterName.values());
		poster.setRenderer((l, value, i, sel, focus) ->
		{
			JLabel label = new JLabel(POSTER_LABELS.get(value));
			label.setOpaque(true);
			label.setBackground(sel ? ColorScheme.DARK_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
			label.setForeground(Color.WHITE);
			return label;
		});
		poster.setSelectedItem(c.poster());
		JTextField custom = new JTextField(c.customName());
		custom.setEnabled(c.poster() == DiscordPosterName.CUSTOM);
		poster.addActionListener(e -> custom.setEnabled(poster.getSelectedItem() == DiscordPosterName.CUSTOM));

		Map<String, JCheckBox> boxes = new LinkedHashMap<>();
		JPanel events = eventBoxes(c, boxes);
		events.setVisible(open.contains(c.id()));
		JButton toggle = new JButton(events.isVisible() ? "Hide events" : "Events (" + c.events().size() + ")");
		toggle.addActionListener(e ->
		{
			boolean show = !events.isVisible();
			events.setVisible(show);
			if (show)
			{
				open.add(c.id());
			}
			else
			{
				open.remove(c.id());
			}
			toggle.setText(show ? "Hide events" : "Events (" + selected(boxes).size() + ")");
			list.revalidate();
		});

		JLabel problem = new JLabel(" ");
		problem.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
		JButton save = new JButton("Save");
		save.addActionListener(e ->
		{
			String error = check(name.getText(), new String(url.getPassword()), custom.getText());
			if (error != null)
			{
				problem.setText(error);
				return;
			}
			DiscordPosterName mode = (DiscordPosterName) poster.getSelectedItem();
			Connection next = host.connections().find(c.id());
			if (next == null)
			{
				return;
			}
			String pasted = DiscordWebhook.clean(new String(url.getPassword()));
			Connection saved = next.withName(name.getText()).withUrl(pasted)
				.withPoster(mode, custom.getText()).withEvents(selected(boxes));
			if (next.waiting() && !pasted.isEmpty())
			{
				// The webhook an import was waiting for: it is no longer waiting, so it goes on.
				saved = saved.withEnabled(true);
			}
			change(host.connections().replace(saved));
		});
		JButton copy = new JButton("Copy");
		copy.setToolTipText("Duplicate this connection.");
		copy.addActionListener(e -> change(host.connections().duplicate(c.id())));
		JButton remove = new JButton("Remove");
		remove.addActionListener(e ->
		{
			if (JOptionPane.showConfirmDialog(this, "Remove the connection '" + c.name() + "'?", "Remove",
				JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
			{
				open.remove(c.id());
				change(host.connections().remove(c.id()));
			}
		});

		card.add(on);
		if (c.waiting())
		{
			JTextArea needs = note("Needs webhook: paste a Discord webhook link below and Save. Until then this"
				+ " connection posts nothing.");
			needs.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
			card.add(needs);
		}
		card.add(labelled("Name", name));
		card.add(labelled("Webhook URL", url));
		card.add(labelled("Posts as", poster));
		card.add(labelled("Custom name", custom));
		card.add(toggle);
		card.add(events);
		card.add(problem);
		// Two rows so every label fits the narrow sidebar: Save on its own, Duplicate and Remove side by side.
		JPanel buttons = new JPanel(new GridLayout(2, 1, 0, 4));
		buttons.setOpaque(false);
		JPanel second = new JPanel(new GridLayout(1, 2, 4, 0));
		second.setOpaque(false);
		second.add(copy);
		second.add(remove);
		buttons.add(save);
		buttons.add(second);
		buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
		card.add(buttons);
		for (Component part : card.getComponents())
		{
			if (part instanceof JComponent)
			{
				((JComponent) part).setAlignmentX(Component.LEFT_ALIGNMENT);
			}
		}
		return card;
	}

	/** What is wrong with the card's fields, in words; null when it can be saved. Pure, so it is tested. */
	static String check(String name, String url, String customName)
	{
		if (Connection.clean(name).isEmpty())
		{
			return "Give the connection a name.";
		}
		String cleaned = DiscordWebhook.clean(url);
		if (!cleaned.isEmpty() && !DiscordWebhook.valid(cleaned))
		{
			return "That is not a Discord webhook link.";
		}
		String custom = PosterNames.clean(customName);
		if (PosterNames.refused(custom))
		{
			return "Discord refuses that custom name.";
		}
		return null;
	}

	private static JPanel labelled(String text, JComponent field)
	{
		JPanel row = new JPanel(new BorderLayout(0, 2));
		row.setOpaque(false);
		JLabel label = new JLabel(text);
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		row.add(label, BorderLayout.NORTH);
		row.add(field, BorderLayout.CENTER);
		row.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height + 4));
		return row;
	}

	/** One checkbox per event kind, grouped as the old fixed webhooks grouped them. */
	private static JPanel eventBoxes(Connection c, Map<String, JCheckBox> boxes)
	{
		JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setOpaque(false);
		for (Webhook hook : Webhook.values())
		{
			JLabel head = new JLabel(groupTitle(hook));
			head.setForeground(ColorScheme.BRAND_ORANGE);
			panel.add(head);
			for (String key : Connections.defaultKeys(hook))
			{
				JCheckBox box = new JCheckBox(label(key), c.events().contains(key));
				box.setOpaque(false);
				boxes.put(key, box);
				panel.add(box);
			}
		}
		// Event kinds no category lists still have a box; keep any the connection already holds.
		List<String> rest = new ArrayList<>(Connections.allKeys());
		rest.removeAll(boxes.keySet());
		for (String key : rest)
		{
			JCheckBox box = new JCheckBox(label(key), c.events().contains(key));
			box.setOpaque(false);
			boxes.put(key, box);
			panel.add(box);
		}
		return panel;
	}

	private static Set<String> selected(Map<String, JCheckBox> boxes)
	{
		Set<String> out = new LinkedHashSet<>();
		for (Map.Entry<String, JCheckBox> e : boxes.entrySet())
		{
			if (e.getValue().isSelected())
			{
				out.add(e.getKey());
			}
		}
		return out;
	}

	static String groupTitle(Webhook hook)
	{
		switch (hook)
		{
			case MAIN:
				return "Everything else";
			case ONLINE:
				return "Online status";
			case DROPS:
				return "Drops & loot";
			case PROGRESS:
				return "Progress";
			case DEATHS:
				return "Deaths & danger";
			case STORAGE:
				return "Group storage";
			default:
				return "Daily digest";
		}
	}

	/** {@code LEVEL_UP} as "Level up"; the digest and catch-all keys in words. */
	static String label(String key)
	{
		if (Connections.OTHER.equals(key))
		{
			return "Other posts";
		}
		if (Connections.DIGEST.equals(key))
		{
			return "Daily digest";
		}
		String s = key.replace('_', ' ').toLowerCase(Locale.ROOT);
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}
}
