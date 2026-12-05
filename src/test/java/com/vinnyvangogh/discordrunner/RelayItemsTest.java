package com.vinnyvangogh.discordrunner;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** Item names and prices as senders give them: bounded, and a blank name never erases a known one. */
public class RelayItemsTest
{
	@Test
	public void anyNumberOfIdsStaysBounded()
	{
		RelayItems items = new RelayItems();
		for (int id = 0; id < RelayItems.MAX_ITEMS * 3; id++)
		{
			items.learn(id, "Item " + id, id);
		}
		assertEquals("the oldest went", "item 0", items.name(0));
		int last = RelayItems.MAX_ITEMS * 3 - 1;
		assertEquals("Item " + last, items.name(last));
		assertEquals(last, items.price(last));
	}

	@Test
	public void aBlankNameKeepsTheKnownOneAndANegativePriceIsZero()
	{
		RelayItems items = new RelayItems();
		items.learn(4151, "Abyssal whip", 1_500_000);
		items.learn(4151, "  ", -5);
		assertEquals("Abyssal whip", items.name(4151));
		assertEquals(0, items.price(4151));
		assertEquals("item 7", items.name(7));
		assertEquals(0, items.price(7));
	}
}
