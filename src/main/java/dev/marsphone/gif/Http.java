package dev.marsphone.gif;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small HTTP helper on the JDK's java.net.http client, with a size cap. Runs on its own background threads. */
public final class Http {
	public static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
		Thread t = new Thread(r, "Mars Phone network");
		t.setDaemon(true);
		return t;
	});
	private static final HttpClient CLIENT = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(8))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.executor(POOL)
		.build();

	private Http() {}

	public static byte[] get(String url, int maxBytes) throws IOException, InterruptedException {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(15))
			.header("User-Agent", "MarsPhone/1.0 (Minecraft mod)")
			.header("Accept", "image/gif,application/json;q=0.9,*/*;q=0.5")
			.GET().build();
		HttpResponse<InputStream> res = CLIENT.send(req, HttpResponse.BodyHandlers.ofInputStream());
		if (res.statusCode() / 100 != 2) {
			res.body().close();
			throw new IOException("HTTP " + res.statusCode());
		}
		try (InputStream in = res.body()) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[16384];
			int n;
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
				if (out.size() > maxBytes) throw new IOException("Too large");
			}
			return out.toByteArray();
		}
	}
}
