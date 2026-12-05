package com.vinnyvangogh.discordrunner;

import com.google.common.base.Charsets;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The few wording helpers GIM Utilities' post text used from classes Relay does not port (its storage log, request
 * board, presence and broadcasts), copied as they were so a post reads the same from either plugin.
 */
final class GimText
{
	/** A request event's {@code number}: made, claimed, or done ({@code RequestBoard} in GIM). */
	static final long REQUEST_MADE = 1;
	static final long REQUEST_CLAIMED = 2;
	static final long REQUEST_DONE = 3;
	/** The footer's note on a post made from a game broadcast. */
	static final String BROADCAST_SOURCE = "from the game's group broadcast";

	private GimText()
	{
	}

	/** "5 x Shark, 40K x Coins"; amounts in {@code items}' style. */
	static String items(Map<Integer, Integer> counts, ItemLookup items)
	{
		List<String> parts = new ArrayList<>();
		for (Map.Entry<Integer, Integer> e : counts.entrySet())
		{
			parts.add(items.amount(e.getValue()) + " x " + items.name(e.getKey()));
		}
		return String.join(", ", parts);
	}

	/** A request event's line. */
	static String request(GroupEvent e)
	{
		if (e.number == REQUEST_CLAIMED)
		{
			int cut = e.detail.lastIndexOf(" for ");
			return cut < 0 ? "will get " + e.detail + " ('" + e.text + "')"
				: "will get " + e.detail.substring(0, cut) + " for " + e.detail.substring(cut + 5) + "'s '" + e.text
				+ "'";
		}
		if (e.number == REQUEST_DONE)
		{
			return "'" + e.text + "' is done: the group has it all";
		}
		return "made a request, '" + e.text + "'" + (e.detail.isEmpty() ? "" : ": " + e.detail);
	}

	/** "1h 12m", "45m", "under a minute". */
	static String played(long minutes)
	{
		if (minutes < 1)
		{
			return "under a minute";
		}
		return minutes < 60 ? minutes + "m" : minutes / 60 + "h " + minutes % 60 + "m";
	}

	/** A bundled text resource next to this class, or "" when missing or unreadable. */
	static String resource(String name)
	{
		// getResourceAsStream, never getResource: the resource is inside a jar, not a file.
		try (InputStream stream = GimText.class.getResourceAsStream(name))
		{
			if (stream == null)
			{
				return "";
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			int n;
			while ((n = stream.read(buf)) > 0)
			{
				out.write(buf, 0, n);
			}
			return new String(out.toByteArray(), Charsets.UTF_8);
		}
		catch (IOException e)
		{
			return "";
		}
	}
}
