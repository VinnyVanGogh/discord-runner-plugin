package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.awt.image.BufferedImage;
import org.junit.Test;

public class PluginIconTest
{
	@Test
	public void iconResourceLoads()
	{
		assertNotNull(DiscordRunnerPlugin.class.getResourceAsStream("icon.png"));
	}

	@Test
	public void sidebarIconIs16x16()
	{
		BufferedImage image = DiscordRunnerPlugin.icon();
		assertNotNull(image);
		assertEquals(16, image.getWidth());
		assertEquals(16, image.getHeight());
	}
}
