package de.loothub.client.streamer;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Live-Zuschauer des eigenen Twitch-Kanals für die Info-Anzeige. Fragt höchstens jede Minute im Hintergrund nach
 * (Twitch: helix/streams). Ohne verbundenes Twitch-Konto gibt es keine Zeile.
 */
public final class LiveViewers {
	private static volatile String text = "";
	private static volatile long lastAsk;
	private static volatile boolean asking;

	private LiveViewers() {
	}

	/** "" = nicht verbunden (Zeile ausblenden), sonst z. B. "123" oder "Livestream offline". */
	public static String text() {
		if (!TwitchAuth.connected()) {
			return "";
		}
		long now = System.currentTimeMillis();
		if (!asking && now - lastAsk > 60_000L) {
			lastAsk = now;
			asking = true;
			Thread t = new Thread(LiveViewers::ask, "Loothub-LiveViewers");
			t.setDaemon(true);
			t.start();
		}
		return text;
	}

	private static void ask() {
		try {
			String token = TwitchAuth.token();
			String id = TwitchAuth.userId();
			if (token.isEmpty() || id.isEmpty()) {
				return;
			}
			HttpResponse<String> r = TwitchAuth.HTTP.send(HttpRequest.newBuilder(
							URI.create("https://api.twitch.tv/helix/streams?user_id=" + id))
					.timeout(Duration.ofSeconds(10))
					.header("Authorization", "Bearer " + token)
					.header("Client-Id", TwitchAuth.clientId())
					.GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (r.statusCode() != 200) {
				return;
			}
			JsonObject o = TwitchAuth.parse(r.body());
			JsonArray data = o == null ? null : o.getAsJsonArray("data");
			if (data == null || data.isEmpty()) {
				text = net.minecraft.network.chat.Component.translatable("loothub.info.offline").getString();
			} else {
				text = String.valueOf(data.get(0).getAsJsonObject().get("viewer_count").getAsInt());
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception ignored) {
			// beim nächsten Mal wieder
		} finally {
			asking = false;
		}
	}
}
