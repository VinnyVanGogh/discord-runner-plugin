package com.vinnyvangogh.discordrunner;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.function.Consumer;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import net.runelite.client.callback.ClientThread;

/**
 * The one place this plugin talks to anything outside the machine.
 *
 * <p><b>Read this before adding a second request.</b> Every outbound request a
 * hub plugin makes has to survive a reviewer reading it cold, and the thing
 * that makes one defensible is a narrow, stated gate: what is sent, to whom,
 * what triggers it, and which toggle turns it off. A request that fires on a
 * timer, or for every player in view, or that carries anything identifying, is
 * a different conversation and probably a rejection. Keep the gate in
 * {@code CLAUDE.md} truthful as this file changes.
 *
 * <p>Three mechanical rules, all from {@code AGENTS.md}:
 * <ul>
 * <li>{@link OkHttpClient} is injected, never constructed. Same for
 *     {@link Gson}. Declaring okhttp or gson in {@code build.gradle} is a
 *     rejection — they arrive transitively from runelite-client.
 * <li>Never call {@code execute()} on the client thread. {@code enqueue()}
 *     puts the request on okhttp's pool, which is the only correct place for
 *     it.
 * <li>The callback runs on an okhttp thread. Touching {@code Client} from
 *     there is a race; hop back with {@link ClientThread#invoke}.
 * </ul>
 */
@Slf4j
class DiscordRunnerClient
{
	private final OkHttpClient httpClient;
	private final Gson gson;
	private final ClientThread clientThread;

	@Inject
	DiscordRunnerClient(OkHttpClient httpClient, Gson gson, ClientThread clientThread)
	{
		this.httpClient = httpClient;
		this.gson = gson;
		this.clientThread = clientThread;
	}

	/**
	 * Fetches one record and hands it back on the client thread.
	 *
	 * @param onResult called on the client thread with the parsed result, or
	 *     with null when the request failed. Called exactly once.
	 */
	void fetch(HttpUrl url, Consumer<DiscordRunnerResponse> onResult)
	{
		final Request request = new Request.Builder().url(url).build();

		httpClient.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				// debug, not warn: a failed lookup is a normal outcome on a
				// flaky connection and this must not fill a user's log.
				log.debug("request to {} failed", url.host(), e);
				clientThread.invoke(() -> onResult.accept(null));
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				DiscordRunnerResponse parsed = null;
				try (ResponseBody body = response.body())
				{
					if (response.isSuccessful() && body != null)
					{
						parsed = gson.fromJson(body.charStream(), DiscordRunnerResponse.class);
					}
					else
					{
						log.debug("request to {} returned {}", url.host(), response.code());
					}
				}
				catch (Exception e)
				{
					log.debug("could not parse response from {}", url.host(), e);
				}

				final DiscordRunnerResponse result = parsed;
				clientThread.invoke(() -> onResult.accept(result));
			}
		});
	}
}
