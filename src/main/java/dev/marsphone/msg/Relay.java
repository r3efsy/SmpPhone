package dev.marsphone.msg;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.config.MarsConfig;
import net.minecraft.client.Minecraft;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Connection to the Mars Phone relay server (relay/index.js, e.g. hosted on Wispbyte).
 * Works across servers, in singleplayer and in the menus' background: messages, photos, calls and call voice.
 *
 *  - Your account is verified with Mojang (session "join" with a one-time id from the relay), exactly how
 *    real servers do it, so nobody can impersonate you. Your access token is only ever sent to Mojang.
 *  - If the relay can't be reached the phone shows "No Service": messages wait in an outbox
 *    (saved to config/marsphone/outbox.json) and go out as soon as it's back; FaceTime is disabled.
 *  - Reconnects automatically (5 s, backing off to 30 s).
 */
public final class Relay {
	public enum Status { OFF, CONNECTING, ONLINE, NO_SERVICE, NOT_VERIFIED }

	private static final Gson GSON = new Gson();

	private record Pending(String to, String body) {}

	private static volatile Status status = Status.OFF;
	private static volatile String statusDetail = "";
	private static volatile Socket socket;
	private static volatile OutputStream out;
	private static final List<Pending> OUTBOX = Collections.synchronizedList(new ArrayList<>());
	private static final Set<UUID> ONLINE = ConcurrentHashMap.newKeySet();
	private static Thread thread;
	private static volatile boolean stop;

	private Relay() {}

	/** A relay address is set in Settings: the phone uses the relay for everything. */
	public static boolean enabled() {
		return !MarsConfig.get().relayAddress.isBlank();
	}

	public static boolean connected() {
		return status == Status.ONLINE;
	}

	public static Status status() {
		return enabled() ? status : Status.OFF;
	}

	public static String statusDetail() {
		return statusDetail;
	}

	/** Another Mars Phone user is connected to the relay right now (any server). */
	public static boolean isOnline(UUID id) {
		return id != null && ONLINE.contains(id);
	}

	public static int queued() {
		return OUTBOX.size();
	}

	/* =========================== lifecycle =========================== */

	public static synchronized void start() {
		loadOutbox();
		if (thread != null && thread.isAlive()) return;
		stop = false;
		thread = new Thread(Relay::run, "Mars Phone relay");
		thread.setDaemon(true);
		thread.start();
	}

	/** Address changed in Settings: drop the connection so the loop reconnects to the new one. */
	public static void restart() {
		closeSocket();
		start();
	}

	private static void run() {
		sleep(3000); // let the game finish starting
		long backoff = 5000;
		while (!stop) {
			if (!enabled()) {
				status = Status.OFF;
				sleep(2000);
				continue;
			}
			try {
				connectOnce();
				backoff = 5000;
			} catch (Throwable t) {
				if (status != Status.NOT_VERIFIED) {
					status = Status.NO_SERVICE;
					statusDetail = t.getMessage() == null ? t.toString() : t.getMessage();
				}
			} finally {
				closeSocket();
				ONLINE.clear();
			}
			if (stop) break;
			sleep(status == Status.NOT_VERIFIED ? 60000 : backoff);
			backoff = Math.min(30000, backoff * 2);
		}
	}

	private static void connectOnce() throws Exception {
		Minecraft mc = Minecraft.getInstance();
		String[] hp = MarsConfig.get().relayAddress.strip().split(":");
		int port = hp.length > 1 ? Integer.parseInt(hp[1].strip()) : 25565;
		status = Status.CONNECTING;
		Socket s = new Socket();
		s.connect(new InetSocketAddress(hp[0].strip(), port), 8000);
		s.setTcpNoDelay(true);
		s.setSoTimeout(60000);
		socket = s;
		out = s.getOutputStream();
		BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8), 65536);

		JsonObject hello = new JsonObject();
		hello.addProperty("t", "hello");
		hello.addProperty("name", mc.getUser().getName());
		write(hello);

		long lastPing = System.currentTimeMillis();
		String line;
		while (!stop && (line = in.readLine()) != null) {
			JsonObject m = JsonParser.parseString(line).getAsJsonObject();
			switch (m.get("t").getAsString()) {
				case "challenge" -> {
					// prove our identity to Mojang for this one-time id (token goes only to Mojang)
					try {
						sessionService().joinServer(mc.getUser().getProfileId(), mc.getUser().getAccessToken(), m.get("id").getAsString());
					} catch (Throwable t) {
						status = Status.NOT_VERIFIED;
						statusDetail = "Your account couldn't be verified (offline/cracked accounts can't use the relay)";
						throw t;
					}
					JsonObject auth = new JsonObject();
					auth.addProperty("t", "auth");
					write(auth);
				}
				case "ok" -> {
					status = Status.ONLINE;
					statusDetail = "";
					flushOutbox();
					askOnline();
				}
				case "denied" -> {
					status = Status.NOT_VERIFIED;
					statusDetail = m.has("reason") ? m.get("reason").getAsString() : "Denied";
					return;
				}
				case "msg" -> {
					UUID from = UUID.fromString(m.get("from").getAsString());
					String name = m.get("name").getAsString();
					String body = m.get("body").getAsString();
					ONLINE.add(from);
					mc.execute(() -> Transport.receiveRelay(from, name, body));
				}
				case "online" -> {
					Set<UUID> now = new HashSet<>();
					for (var e : m.getAsJsonArray("ids")) {
						try {
							now.add(UUID.fromString(e.getAsString()));
						} catch (IllegalArgumentException ignored) {
						}
					}
					ONLINE.clear();
					ONLINE.addAll(now);
				}
				default -> {
				}
			}
			if (System.currentTimeMillis() - lastPing > 20000) {
				lastPing = System.currentTimeMillis();
				JsonObject ping = new JsonObject();
				ping.addProperty("t", "ping");
				write(ping);
				askOnline();
			}
		}
	}

	/** Finds Minecraft's session service without depending on which accessor this version uses. */
	private static MinecraftSessionService sessionService() throws Exception {
		Minecraft mc = Minecraft.getInstance();
		for (Method m : Minecraft.class.getMethods()) {
			if (m.getParameterCount() == 0 && MinecraftSessionService.class.isAssignableFrom(m.getReturnType())) {
				return (MinecraftSessionService) m.invoke(mc);
			}
		}
		for (Method m : Minecraft.class.getMethods()) {
			if (m.getParameterCount() != 0 || m.getReturnType().isPrimitive()) continue;
			for (Method inner : m.getReturnType().getMethods()) {
				if (inner.getParameterCount() == 0 && MinecraftSessionService.class.isAssignableFrom(inner.getReturnType())) {
					Object holder = m.invoke(mc);
					if (holder != null) return (MinecraftSessionService) inner.invoke(holder);
				}
			}
		}
		throw new IllegalStateException("No session service");
	}

	/* =========================== sending =========================== */

	private static synchronized void write(JsonObject o) throws Exception {
		OutputStream os = out;
		if (os == null) throw new IllegalStateException("not connected");
		os.write((GSON.toJson(o) + "\n").getBytes(StandardCharsets.UTF_8));
		os.flush();
	}

	/** Sends a phone packet to a player. Not connected: kept in the outbox until the relay is back. */
	public static void send(UUID to, String body) {
		if (!connected() || !trySend(to.toString(), body, false)) {
			OUTBOX.add(new Pending(to.toString(), body));
			saveOutbox();
		}
	}

	/** Live data (call audio, call status): dropped when not connected, never stored by the relay. */
	public static void sendLive(UUID to, String body) {
		if (connected()) trySend(to.toString(), body, true);
	}

	private static boolean trySend(String to, String body, boolean live) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "send");
		o.addProperty("to", to);
		o.addProperty("body", body);
		if (live) o.addProperty("live", true);
		try {
			write(o);
			return true;
		} catch (Exception e) {
			closeSocket();
			return false;
		}
	}

	private static void flushOutbox() {
		List<Pending> copy;
		synchronized (OUTBOX) {
			copy = new ArrayList<>(OUTBOX);
			OUTBOX.clear();
		}
		for (Pending p : copy) {
			if (!trySend(p.to(), p.body(), false)) {
				OUTBOX.add(p);
			}
		}
		saveOutbox();
	}

	private static void askOnline() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("t", "online");
			var ids = new com.google.gson.JsonArray();
			for (MessageStore.Contact c : MessageStore.contacts()) ids.add(c.id.toString());
			o.add("ids", ids);
			write(o);
		} catch (Exception ignored) {
		}
	}

	private static void closeSocket() {
		Socket s = socket;
		socket = null;
		out = null;
		if (s != null) {
			try {
				s.close();
			} catch (Exception ignored) {
			}
		}
		if (status == Status.ONLINE || status == Status.CONNECTING) status = Status.NO_SERVICE;
	}

	private static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException ignored) {
		}
	}

	/* =========================== outbox on disk =========================== */

	private static Path outboxFile() {
		return MarsConfig.dir().resolve("outbox.json");
	}

	private static void loadOutbox() {
		try {
			if (Files.exists(outboxFile())) {
				List<Pending> saved = GSON.fromJson(Files.readString(outboxFile()), new TypeToken<List<Pending>>() {}.getType());
				if (saved != null && OUTBOX.isEmpty()) OUTBOX.addAll(saved);
			}
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't read the outbox", e);
		}
	}

	private static void saveOutbox() {
		try {
			Files.createDirectories(MarsConfig.dir());
			List<Pending> copy;
			synchronized (OUTBOX) {
				copy = new ArrayList<>(OUTBOX);
			}
			Files.writeString(outboxFile(), GSON.toJson(copy));
		} catch (Exception ignored) {
		}
	}
}
