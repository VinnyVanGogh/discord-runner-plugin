package com.vinnyvangogh.discordrunner;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Item names and prices as the senders gave them ({@code items[].name/price} in each event): Relay reads no item
 * cache of its own, so a post reads exactly as the sender's would have. Bounded, oldest out, since any plugin may
 * send any ids. Any thread.
 */
final class RelayItems implements ItemLookup
{
	static final int MAX_ITEMS = 2_000;

	private static final class Known
	{
		final String name;
		final long price;

		Known(String name, long price)
		{
			this.name = name;
			this.price = price;
		}
	}

	private final Map<Integer, Known> known = new LinkedHashMap<Integer, Known>(64, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, Known> eldest)
		{
			return size() > MAX_ITEMS;
		}
	};

	/** An item's name and price per item; a blank name keeps the one already known. */
	synchronized void learn(int id, String name, long price)
	{
		Known before = known.get(id);
		String n = name == null || name.trim().isEmpty() ? before == null ? "" : before.name : name.trim();
		known.put(id, new Known(n, Math.max(0, price)));
	}

	@Override
	public synchronized String name(int id)
	{
		Known k = known.get(id);
		return k == null || k.name.isEmpty() ? "item " + id : k.name;
	}

	@Override
	public synchronized long price(int id)
	{
		Known k = known.get(id);
		return k == null ? 0 : k.price;
	}
}
