package com.vinnyvangogh.discordrunner;

/**
 * How a Discord post looks: always a rich embed. There is no plain-text style any more; the type stays so the post
 * builders keep their signatures, and a stored or sent "PLAIN" is read as {@link #EMBED}, never an error.
 * Public, like every setting type: RuneLite reads settings through a proxy that cannot see a package-private type.
 */
public enum DiscordStyle
{
	EMBED("Rich embed");

	private final String label;

	DiscordStyle(String label)
	{
		this.label = label;
	}

	/** Any name, a removed "PLAIN" included, as the one style there is. */
	static DiscordStyle of(String name)
	{
		return EMBED;
	}

	@Override
	public String toString()
	{
		return label;
	}
}
