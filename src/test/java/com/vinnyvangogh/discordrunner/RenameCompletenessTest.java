package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * The plugin was renamed from Discord Relay to Discord Runner before it reached the Plugin Hub. Nothing under
 * src/main may still use the old name.
 */
public class RenameCompletenessTest
{
	private static final Path MAIN = Paths.get("src", "main");
	private static final String[] OLD_NAMES = {"discordrelay", "discord-relay", "Discord Relay", "DiscordRelay"};

	@Test
	public void oldNameDoesNotAppearUnderSrcMain() throws IOException
	{
		List<String> hits = new ArrayList<>();
		for (Path file : files())
		{
			// Paths count too: a leftover discordrelay directory or DiscordRelay* file name.
			String where = MAIN.relativize(file).toString();
			String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
			for (String old : OLD_NAMES)
			{
				if (where.contains(old))
				{
					hits.add(where + "  (path contains " + old + ")");
				}
				if (text.contains(old))
				{
					hits.add(where + "  (text contains " + old + ")");
				}
			}
		}
		assertTrue("Old name still under src/main:\n  " + String.join("\n  ", hits), hits.isEmpty());
	}

	private static List<Path> files() throws IOException
	{
		try (Stream<Path> s = Files.walk(MAIN))
		{
			return s.filter(Files::isRegularFile).collect(Collectors.toList());
		}
	}
}
