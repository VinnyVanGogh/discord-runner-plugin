package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * Plugin Hub rules that a reviewer has rejected a plugin for, checked on every
 * {@code ./gradlew build} so they fail here instead of in review.
 *
 * <p>Each rule names where it came from. Comments and string literals are
 * stripped first, so a javadoc saying "never use java.io.File" does not fail
 * the build and teach everyone to ignore it.
 */
public class HubRulesTest
{
	private static final Path MAIN = Paths.get("src", "main", "java");

	private static final class Rule
	{
		final Pattern pattern;
		final String why;

		Rule(String regex, String why)
		{
			this.pattern = Pattern.compile(regex);
			this.why = why;
		}
	}

	private static final List<Rule> RULES = List.of(
		// plugin-hub #20149: "New plugins are required to use the Filepath API".
		new Rule("\\bjava\\.io\\.File\\b(?![A-Za-z0-9_])",
			"java.io.File: use the Filepath API (@PluginDescriptor internalName + the plugin's data directory)"),
		new Rule("\\bnew\\s+File\\s*\\(",
			"new File(...): use the Filepath API, never a hand-built path"),
		new Rule("\\bRUNELITE_DIR\\b",
			"RuneLite.RUNELITE_DIR: use the Filepath API's plugin directory"),
		// Plugins run from inside a jar; getResource returns a jar: URL that
		// breaks on the Hub even when it works from ./gradlew run.
		new Rule("\\.getResource\\s*\\(",
			"getResource(...): use getResourceAsStream, even to check that a resource exists"),
		new Rule("\\bClass\\.forName\\b|\\bgetDeclared(Method|Field|Constructor)s?\\b|\\bjava\\.lang\\.reflect\\b",
			"reflection: an automatic rejection. Talk to other plugins through PluginMessage"),
		new Rule("\\bProcessBuilder\\b|Runtime\\.getRuntime\\(\\)\\.exec",
			"subprocess: an automatic rejection"),
		new Rule("\\bURLClassLoader\\b|\\bdefineClass\\b",
			"dynamic class loading: an automatic rejection")
	);

	@Test
	public void mainSourcesFollowHubRules() throws IOException
	{
		List<String> violations = new ArrayList<>();
		for (Path file : javaFiles())
		{
			String code = stripCommentsAndStrings(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
			for (Rule rule : RULES)
			{
				Matcher m = rule.pattern.matcher(code);
				while (m.find())
				{
					violations.add(file + ":" + lineOf(code, m.start()) + "  " + rule.why);
				}
			}
		}
		assertTrue("Plugin Hub rule violations:\n  " + String.join("\n  ", violations), violations.isEmpty());
	}

	/** The checker has to fire on what it is meant to catch, or its silence means nothing. */
	@Test
	public void rulesCatchWhatTheyClaim()
	{
		String[] bad = {
			"import java.io.File;",
			"Path p = new File(x).toPath();",
			"Path p = RuneLite.RUNELITE_DIR.toPath();",
			"URL u = getClass().getResource(\"/a.png\");",
			"Class.forName(\"x\");",
			"new ProcessBuilder(\"ls\");",
		};
		for (String line : bad)
		{
			String code = stripCommentsAndStrings(line);
			assertTrue("no rule caught: " + line, RULES.stream().anyMatch(r -> r.pattern.matcher(code).find()));
		}
		String[] good = {
			"import java.io.FileInputStream;",
			"InputStream in = getClass().getResourceAsStream(\"/a.png\");",
			"// never use java.io.File or getResource(",
			"String s = \"new File(\";",
		};
		for (String line : good)
		{
			String code = stripCommentsAndStrings(line);
			assertTrue("false positive: " + line, RULES.stream().noneMatch(r -> r.pattern.matcher(code).find()));
		}
	}

	private static List<Path> javaFiles() throws IOException
	{
		if (!Files.isDirectory(MAIN))
		{
			return List.of();
		}
		try (Stream<Path> walk = Files.walk(MAIN))
		{
			return walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
		}
	}

	private static int lineOf(String code, int offset)
	{
		int line = 1;
		for (int i = 0; i < offset; i++)
		{
			if (code.charAt(i) == '\n')
			{
				line++;
			}
		}
		return line;
	}

	/**
	 * Replaces comments and the contents of string and char literals with
	 * spaces, keeping newlines so reported line numbers stay right.
	 */
	static String stripCommentsAndStrings(String src)
	{
		StringBuilder out = new StringBuilder(src.length());
		int i = 0;
		while (i < src.length())
		{
			int end = commentOrLiteralEnd(src, i);
			if (end < 0)
			{
				out.append(src.charAt(i));
				i++;
			}
			else
			{
				blank(src, i, end, out);
				i = end;
			}
		}
		return out.toString();
	}

	/** Where the comment or literal starting at {@code i} ends, or -1 when none starts there. */
	private static int commentOrLiteralEnd(String src, int i)
	{
		if (src.startsWith("//", i))
		{
			int end = src.indexOf('\n', i);
			return end < 0 ? src.length() : end;
		}
		if (src.startsWith("/*", i))
		{
			int end = src.indexOf("*/", i + 2);
			return end < 0 ? src.length() : end + 2;
		}
		char c = src.charAt(i);
		return c == '"' || c == '\'' ? literalEnd(src, i, c) : -1;
	}

	private static int literalEnd(String src, int start, char quote)
	{
		int i = start + 1;
		while (i < src.length() && src.charAt(i) != quote && src.charAt(i) != '\n')
		{
			i += src.charAt(i) == '\\' ? 2 : 1;
		}
		return Math.min(i + 1, src.length());
	}

	private static void blank(String src, int from, int to, StringBuilder out)
	{
		for (int i = from; i < to; i++)
		{
			out.append(src.charAt(i) == '\n' ? '\n' : ' ');
		}
	}
}
