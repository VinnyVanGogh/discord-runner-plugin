package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * Discord Runner is a standalone plugin: nothing a player sees names GIM, and any plugin is a first-class sender.
 */
public class NoGimWordingTest
{
	private static final Gson GSON = new Gson();
	private static final Path MAIN = Paths.get("src", "main");
	/** The read-only, one-time import of the old plugin's settings is the one place that names it. */
	private static final String EXEMPT = "GimMigration.java";
	private static final Pattern LITERAL = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"");

	@Test
	public void defaultUsernameIsDiscordRunner()
	{
		assertEquals("Discord Runner", DiscordWebhook.USERNAME);
		assertEquals("Discord Runner", DiscordWebhook.footer(null));
		assertEquals("Discord Runner", DiscordWebhook.footer("  "));
	}

	@Test
	public void plainPostFooterDefaultsToDiscordRunner()
	{
		Map<String, Object> data = new HashMap<>();
		data.put("title", "Hello");
		data.put("text", "World");
		assertEquals("Discord Runner", footerOf(RelayContract.plainPayload(GSON, data, DiscordStyle.EMBED, "", null)));
	}

	@Test
	public void plainPostFooterUsesTheSenderName()
	{
		Map<String, Object> data = new HashMap<>();
		data.put("title", "Hello");
		data.put("text", "World");
		data.put("sender", "Quest Route");
		assertEquals("Quest Route", footerOf(RelayContract.plainPayload(GSON, data, DiscordStyle.EMBED, "", null)));
	}

	@Test
	public void senderIsClippedAndBlankIsIgnored()
	{
		Map<String, Object> data = new HashMap<>();
		data.put("sender", "   ");
		assertEquals("", RelayContract.sender(data));
		StringBuilder long65 = new StringBuilder();
		for (int i = 0; i < 65; i++)
		{
			long65.append('x');
		}
		data.put("sender", long65.toString());
		assertEquals(RelayContract.SENDER_MAX, RelayContract.sender(data).length());
	}

	@Test
	public void structuredEventCarriesTheSenderName()
	{
		Map<String, Object> event = new HashMap<>();
		event.put("type", GroupEvent.Type.CLOG.name());
		event.put("at", 1L);
		event.put("member", "Alex");
		event.put("text", "Draconic visage");
		Map<String, Object> data = new HashMap<>();
		data.put("event", event);
		assertEquals("", RelayContract.event(data).sender);
		data.put("sender", "Quest Route");
		GroupEvent e = RelayContract.event(data);
		assertEquals("Quest Route", e.sender);
		assertEquals("Quest Route", e.toBuilder().build().sender);
	}

	@Test
	public void noPlayerFacingStringUnderSrcMainNamesGim() throws IOException
	{
		List<String> hits = new ArrayList<>();
		try (Stream<Path> walk = Files.walk(MAIN))
		{
			for (Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList()))
			{
				String name = file.getFileName().toString();
				if (name.equals(EXEMPT))
				{
					continue;
				}
				String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
				if (name.endsWith(".java"))
				{
					Matcher m = LITERAL.matcher(text);
					while (m.find())
					{
						check(MAIN.relativize(file).toString(), m.group(), hits);
					}
				}
				else
				{
					// Resource files: the lines a player can read, not the '#' notes for maintainers.
					for (String line : text.split("\n"))
					{
						if (!line.startsWith("#"))
						{
							check(MAIN.relativize(file).toString(), line, hits);
						}
					}
				}
			}
		}
		assertTrue("Player-facing text names GIM:\n  " + String.join("\n  ", hits), hits.isEmpty());
	}

	private static void check(String where, String text, List<String> hits)
	{
		if (text.contains("GIM") || text.toLowerCase(Locale.ROOT).contains("group ironman"))
		{
			hits.add(where + ": " + text.trim().replace('\n', ' '));
		}
	}

	private static String footerOf(String json)
	{
		JsonObject o = GSON.fromJson(json, JsonObject.class);
		return o.getAsJsonArray("embeds").get(0).getAsJsonObject().getAsJsonObject("footer").get("text")
			.getAsString();
	}
}
