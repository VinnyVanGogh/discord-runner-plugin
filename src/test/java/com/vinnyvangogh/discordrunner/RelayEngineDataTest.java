package com.vinnyvangogh.discordrunner;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.runelite.client.util.Filepath;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Plugin data files are read only from this plugin's own data directory, never from a pre-rename sibling folder.
 */
public class RelayEngineDataTest
{
	private static File tempBase()
	{
		File dir = new File("build/tmp");
		dir.mkdirs();
		return dir;
	}

	@Rule
	public final TemporaryFolder tmp = new TemporaryFolder(tempBase());

	@Test
	public void readDataIgnoresPreRenameSiblingFolder() throws Exception
	{
		File parent = tmp.newFolder("plugin-data");
		File oldDir = new File(parent, "discord-relay");
		File newDir = new File(parent, "discord-runner");
		oldDir.mkdirs();
		newDir.mkdirs();
		Files.write(new File(oldDir, RelayEngine.BOARD_FILE).toPath(),
			"w111\t999\t20000".getBytes(StandardCharsets.UTF_8));

		RelayEngine engine = new RelayEngine();
		engine.pluginDirectory = () -> Filepath.Unchecked.getRooted(parent.toPath()).joinSegment("discord-runner");

		assertNull("must not read outside the plugin's own directory", engine.readData(RelayEngine.BOARD_FILE));
	}

	@Test
	public void readDataReadsFromOwnPluginDirectory() throws Exception
	{
		File parent = tmp.newFolder("plugin-data");
		File newDir = new File(parent, "discord-runner");
		newDir.mkdirs();
		Files.write(new File(newDir, RelayEngine.BOARD_FILE).toPath(),
			"w111\t222\t20000".getBytes(StandardCharsets.UTF_8));

		RelayEngine engine = new RelayEngine();
		engine.pluginDirectory = () -> Filepath.Unchecked.getRooted(newDir.toPath());

		assertEquals("w111\t222\t20000", engine.readData(RelayEngine.BOARD_FILE));
	}
}
