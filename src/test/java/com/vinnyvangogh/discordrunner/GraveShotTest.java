package com.vinnyvangogh.discordrunner;

import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The gravestone warning's picture (Board 2026-11-10: it showed where the player stood at the warning, not where
 * they died). The grave's frame is chosen when the warning is emitted, then freed once the grave is no longer out.
 */
public class GraveShotTest
{
	private static final byte[] DEATH_FRAME = {1, 2, 3};

	private GraveShot shot;

	@Before
	public void setUp()
	{
		shot = new GraveShot();
	}

	@Test
	public void screenshotsOffAttachesNothingWhateverTheSetting()
	{
		for (GraveScreenshot m : GraveScreenshot.values())
		{
			assertFalse(m.name(), shot.choose(m, false).picture);
		}
	}

	@Test
	public void aLateFrameFromAnOlderGraveIsDropped()
	{
		int first = shot.died();
		shot.ask(first);
		int second = shot.died();
		shot.keep(first, DEATH_FRAME);
		assertFalse("the old grave's frame is not kept for the new one", shot.holding());
		shot.keep(second, DEATH_FRAME);
		assertTrue(shot.holding());
	}

	@Test
	public void aFrameAfterTheGraveIsGoneIsDropped()
	{
		int grave = shot.died();
		shot.free();
		shot.keep(grave, DEATH_FRAME);
		assertFalse(shot.holding());
		assertFalse("no grave, nothing to ask for", shot.ask(0));
	}

	@Test
	public void theFrameIsAskedForOncePerGrave()
	{
		int grave = shot.died();
		assertTrue(shot.ask(grave));
		assertFalse("the death value's later moment does not replace the death's frame", shot.ask(grave));
		assertTrue(shot.ask(shot.died()));
	}
}
