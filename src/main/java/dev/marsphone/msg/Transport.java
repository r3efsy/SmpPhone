package dev.marsphone.msg;

import com.mojang.authlib.GameProfile;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.gif.GifCache;
import dev.marsphone.msg.MessageStore.Contact;
import dev.marsphone.msg.MessageStore.Convo;
import dev.marsphone.msg.MessageStore.Msg;
import dev.marsphone.ui.Notifications;
import dev.marsphone.config.MarsConfig;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client-to-client messaging with NO server mod or plugin.
 *
 * Every phone packet travels as an ordinary private message: the client runs
 * "/msg <player> #mp1 <op> <id> <part>/<parts> <data>". The receiver's Mars Phone recognises the
 * "#mp1 " tag, hides the whisper from chat and handles it. Both sides hide their copies, so nobody sees
 * the raw lines. Players without the mod would see the raw line, which is why we only message contacts
 * who answered our "hello" (proving they run the mod).
 *
 * Who sent it comes from the server (the whisper's sender), so it can't be spoofed by message content.
 * Only the original author can edit or delete a message.
 *
 * Ops: H hello (are you running Mars Phone?), A ack (hello answer / delivery receipt), R read receipt,
 *      M text message, G GIF (data = https URL), P photo (JPEG packed by Codec), E edit, D delete,
 *      C/K/N/X/U FaceTime call offer / accept / decline / end / status (handled by CallManager).
 *
 * Commands are paced (config sendIntervalMs, default 1.1 s) to stay under vanilla/Paper chat spam limits,
 * long texts are split into parts, and messages to offline contacts wait until they come online.
 */
public final class Transport {
	public static final String TAG = "#mp1 ";
	/** Characters of payload per /msg: signed message arguments are capped at 256 chars, the header takes ~20. */
	private static final int CHUNK = 200;
	public static final int MAX_TEXT = 600;

	private record Out(UUID peer, String fallbackName, String payload, String trackId, int part, int parts) {}

	private static final Deque<Out> QUEUE = new ArrayDeque<>();
	private static final List<Out> WAITING_OFFLINE = new ArrayList<>();
	private static final Map<String, String[]> PARTS = new HashMap<>();
	private static long lastSend, lastBlindSend;
	private static int ticks;

	private Transport() {}

	public static void register() {
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signedMessage, sender, params, receptionTimestamp) ->
			allowChat(message, signedMessage, sender));
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> allowGame(message));
	}

	public static void reset() {
		QUEUE.clear();
		WAITING_OFFLINE.clear();
		PARTS.clear();
	}

	/* =========================== sending =========================== */

	/** Sends a text message. Returns the stored message. */
	public static Msg sendText(UUID peer, String name, String text) {
		text = clean(text);
		if (text.isEmpty()) return null;
		if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
		Convo c = MessageStore.convo(peer, name);
		Msg m = new Msg();
		m.id = MessageStore.newId();
		m.mine = true;
		m.text = text;
		MessageStore.add(c, m);
		enqueue(peer, name, "M", m.id, text, m.id);
		return m;
	}

	public static Msg sendGif(UUID peer, String name, String url) {
		if (!GifCache.isSendableUrl(url)) return null;
		Convo c = MessageStore.convo(peer, name);
		Msg m = new Msg();
		m.id = MessageStore.newId();
		m.mine = true;
		m.gif = url;
		MessageStore.add(c, m);
		enqueue(peer, name, "G", m.id, url, m.id);
		return m;
	}

	public static boolean edit(UUID peer, String name, Msg m, String newText) {
		newText = clean(newText);
		if (m == null || !m.mine || m.deleted || m.gif != null || newText.isEmpty()) return false;
		if (newText.length() > MAX_TEXT) newText = newText.substring(0, MAX_TEXT);
		if (newText.equals(m.text)) return true;
		m.text = newText;
		m.edited = true;
		MessageStore.markDirty();
		enqueue(peer, name, "E", m.id, newText, null);
		return true;
	}

	public static void delete(UUID peer, String name, Msg m) {
		if (m == null || !m.mine || m.deleted) return;
		m.deleted = true;
		m.text = "";
		m.gif = null;
		MessageStore.markDirty();
		enqueue(peer, name, "D", m.id, "", null);
	}

	/** Asks a player whether they run Mars Phone. They show up as a contact when they answer. */
	public static void hello(UUID peer, String name) {
		Contact c = MessageStore.addContact(peer, name);
		c.helloSentAt = System.currentTimeMillis();
		enqueue(peer, name, "H", "hello", "Mars Phone contact request", null);
	}

	/** Sends a photo: scaled to fit 160x214, JPEG ~3-5 KB, about 10-15 hidden commands. */
	public static Msg sendPhoto(UUID peer, String name, BufferedImage image) {
		try {
			boolean relay = Relay.enabled();
			BufferedImage small = dev.marsphone.camera.PhotoStore.scale(image, relay ? 900 : 214);
			BufferedImage rgb = new BufferedImage(small.getWidth(), small.getHeight(), BufferedImage.TYPE_INT_RGB);
			rgb.getGraphics().drawImage(small, 0, 0, null);
			byte[] jpeg = jpeg(rgb, relay ? 0.85f : 0.55f);
			Convo c = MessageStore.convo(peer, name);
			Msg m = new Msg();
			m.id = MessageStore.newId();
			m.mine = true;
			m.photo = savePhoto(m.id, jpeg).toString();
			m.progress = 0;
			MessageStore.add(c, m);
			enqueue(peer, name, "P", m.id, Codec.encode(jpeg), m.id);
			return m;
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't send photo", e);
			Notifications.toast("Couldn't send photo");
			return null;
		}
	}

	static byte[] jpeg(BufferedImage img, float quality) throws java.io.IOException {
		ImageWriter w = ImageIO.getImageWritersByFormatName("jpg").next();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
			w.setOutput(out);
			ImageWriteParam p = w.getDefaultWriteParam();
			p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			p.setCompressionQuality(quality);
			w.write(null, new IIOImage(img, null, null), p);
		} finally {
			w.dispose();
		}
		return bytes.toByteArray();
	}

	private static Path savePhoto(String id, byte[] jpeg) throws java.io.IOException {
		Path dir = MarsConfig.dir().resolve("chat_photos");
		Files.createDirectories(dir);
		Path f = dir.resolve(id + "_" + System.currentTimeMillis() + ".jpg");
		Files.write(f, jpeg);
		return f;
	}

	/** Tells them we read their messages up to (and including) id. */
	public static void read(UUID peer, String name, String id) {
		enqueue(peer, name, "R", id, "", null);
	}

	/** FaceTime signalling goes to the front of the queue so calls ring quickly. */
	public static void call(UUID peer, String name, String op, String callId, String data) {
		if (Relay.enabled()) {
			Relay.sendLive(peer, op + " " + callId + " 1/1 " + data); // calls are live: never stored for later
			return;
		}
		QUEUE.addFirst(new Out(peer, name, TAG + op + " " + callId + " 1/1 " + data, null, 1, 1));
	}

	private static void ack(UUID peer, String name, String id) {
		enqueue(peer, name, "A", id, "", null);
	}

	private static String clean(String s) {
		if (s == null) return "";
		// no newlines or section signs in commands; collapse whitespace like chat does
		return s.replace('\n', ' ').replace('\r', ' ').replace("§", "").strip();
	}

	private static void enqueue(UUID peer, String name, String op, String id, String data, String trackId) {
		if (Relay.enabled()) {
			// relay: one packet, any size, works across servers; kept in the outbox while there's no service
			Relay.send(peer, op + " " + id + " 1/1 " + data);
			if (trackId != null && Relay.connected()) {
				Msg m = MessageStore.find(MessageStore.existingConvo(peer), trackId);
				if (m != null) m.progress = 100;
				setStatus(peer, trackId, MessageStore.SENT);
			}
			return;
		}
		List<String> chunks = new ArrayList<>();
		if (data.isEmpty()) chunks.add("");
		for (int i = 0; i < data.length(); i += CHUNK) chunks.add(data.substring(i, Math.min(data.length(), i + CHUNK)));
		int n = chunks.size();
		for (int i = 0; i < n; i++) {
			String payload = TAG + op + " " + id + " " + (i + 1) + "/" + n + " " + chunks.get(i);
			// only the last part flips the message to "sent"
			QUEUE.add(new Out(peer, name, payload, trackId, i + 1, n));
		}
	}

	/** Called every client tick: sends at most one queued command per interval. */
	public static void tick(Minecraft mc) {
		ticks++;
		ClientPacketListener conn = mc.getConnection();
		if (conn == null || mc.player == null) return;
		// re-check offline contacts every 2 seconds
		if (ticks % 40 == 0 && !WAITING_OFFLINE.isEmpty()) {
			Iterator<Out> it = WAITING_OFFLINE.iterator();
			while (it.hasNext()) {
				Out o = it.next();
				if (conn.getPlayerInfo(o.peer()) != null) {
					QUEUE.add(o);
					it.remove();
				}
			}
		}
		long now = System.currentTimeMillis();
		if (QUEUE.isEmpty() || now - lastSend < MarsConfig.get().sendIntervalMs) return;
		Out o = QUEUE.poll();
		PlayerInfo info = conn.getPlayerInfo(o.peer());
		String name = info != null ? info.getProfile().name() : o.fallbackName();
		if (name == null || name.isBlank()) {
			WAITING_OFFLINE.add(o);
			return;
		}
		// not in the tab list: send by name anyway (servers with tab/vanish plugins or proxies hide players);
		// if they're really offline the server's "No player was found" reply is hidden below
		if (info == null) lastBlindSend = now;
		conn.sendCommand("msg " + name + " " + o.payload());
		lastSend = now;
		if (o.trackId() != null) {
			Msg m = MessageStore.find(MessageStore.existingConvo(o.peer()), o.trackId());
			if (m != null && m.photo != null) m.progress = o.part() * 100 / o.parts();
			if (o.part() == o.parts()) setStatus(o.peer(), o.trackId(), MessageStore.SENT);
		}
	}

	private static void setStatus(UUID peer, String id, int status) {
		Msg m = MessageStore.find(MessageStore.existingConvo(peer), id);
		if (m != null && m.mine && m.status < status) {
			m.status = status;
			MessageStore.markDirty();
		}
	}

	/** True if something to this peer hasn't gone out yet because they're offline. */
	public static boolean waitingFor(UUID peer) {
		if (Relay.enabled()) return !Relay.connected();
		for (Out o : WAITING_OFFLINE) if (o.peer().equals(peer)) return true;
		return false;
	}

	/* =========================== receiving =========================== */

	/** A phone packet that came through the relay (sender verified by Mojang). */
	public static void receiveRelay(UUID from, String name, String body) {
		receive(from, name, body);
	}

	/** Player chat (vanilla /msg arrives this way, with a verified sender). */
	private static boolean allowChat(Component message, PlayerChatMessage signed, GameProfile sender) {
		String content = signed != null ? signed.signedContent() : message.getString();
		String visible = message.getString();
		int at = content.indexOf(TAG);
		if (at < 0) {
			at = visible.indexOf(TAG);
			if (at < 0) return true; // not ours: show normally
			content = visible;
		}
		Minecraft mc = Minecraft.getInstance();
		if (sender != null && mc.player != null && !sender.id().equals(mc.player.getUUID())) {
			receive(sender.id(), sender.name(), content.substring(at + TAG.length()));
		}
		return false; // hide both the incoming whisper and our own outgoing echo
	}

	private static final Pattern ARROW_IN = Pattern.compile("([A-Za-z0-9_]{2,16})\\s*(?:->|→|»|>>|>)\\s*(?:me|you)\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern WHISPERS = Pattern.compile("([A-Za-z0-9_]{2,16}) whispers to you", Pattern.CASE_INSENSITIVE);
	private static final Pattern FROM = Pattern.compile("from ([A-Za-z0-9_]{2,16})", Pattern.CASE_INSENSITIVE);

	/**
	 * System messages: servers whose /msg is replaced by a plugin (Essentials etc.) send whispers as plain
	 * text, e.g. "[Steve -> me] #mp1 ...". We hide every line with the tag and work out the sender from the text.
	 */
	private static boolean allowGame(Component message) {
		String text = message.getString();
		int at = text.indexOf(TAG);
		if (at < 0) {
			// hide the server's error for a phone message sent to someone who turned out to be offline
			return !(System.currentTimeMillis() - lastBlindSend < 4000 && (text.contains("No player was found") || text.contains("not online")
				|| text.contains("Player not found") || text.contains("player is not online")));
		}
		String prefix = text.substring(0, at);
		String lower = prefix.toLowerCase(Locale.ROOT);
		boolean outgoing = lower.contains("you whisper") || lower.contains("me ->") || lower.contains("me →")
			|| lower.contains("you ->") || lower.startsWith("to ") || lower.contains("[to ");
		if (!outgoing) {
			String name = null;
			for (Pattern p : new Pattern[]{WHISPERS, ARROW_IN, FROM}) {
				Matcher m = p.matcher(prefix);
				if (m.find()) {
					name = m.group(1);
					break;
				}
			}
			PlayerInfo info = name == null ? findNameIn(prefix) : byName(name);
			Minecraft mc = Minecraft.getInstance();
			if (info != null && mc.player != null && !info.getProfile().id().equals(mc.player.getUUID())) {
				receive(info.getProfile().id(), info.getProfile().name(), text.substring(at + TAG.length()));
			}
		}
		return false;
	}

	private static PlayerInfo byName(String name) {
		ClientPacketListener conn = Minecraft.getInstance().getConnection();
		if (conn == null) return null;
		for (PlayerInfo p : conn.getOnlinePlayers()) {
			if (p.getProfile().name().equalsIgnoreCase(name)) return p;
		}
		return null;
	}

	/** Last resort: the longest online player name (other than mine) that appears before the tag. */
	private static PlayerInfo findNameIn(String prefix) {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener conn = mc.getConnection();
		if (conn == null || mc.player == null) return null;
		PlayerInfo best = null;
		for (PlayerInfo p : conn.getOnlinePlayers()) {
			String n = p.getProfile().name();
			if (p.getProfile().id().equals(mc.player.getUUID())) continue;
			if (prefix.contains(n) && (best == null || n.length() > best.getProfile().name().length())) best = p;
		}
		return best;
	}

	/** Parses "<op> <id> <i>/<n> <data>", reassembles parts, then handles the packet. */
	private static void receive(UUID from, String name, String body) {
		String[] f = body.split(" ", 4);
		if (f.length < 3) return;
		String op = f[0], id = f[1];
		String data = f.length == 4 ? f[3] : "";
		int slash = f[2].indexOf('/');
		int part, total;
		try {
			part = Integer.parseInt(f[2].substring(0, slash));
			total = Integer.parseInt(f[2].substring(slash + 1));
		} catch (Exception e) {
			return;
		}
		int maxParts = op.equals("P") ? 64 : 8;
		if (total < 1 || total > maxParts || part < 1 || part > total || id.length() > 16) return;
		if (total > 1) {
			String key = from + "|" + op + "|" + id;
			String[] parts = PARTS.computeIfAbsent(key, k -> new String[total]);
			if (parts.length != total) return;
			parts[part - 1] = data;
			for (String p : parts) if (p == null) return;
			PARTS.remove(key);
			data = String.join("", parts);
		}
		try {
			handle(from, name, op, id, data);
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Bad Mars Phone message from {}", name, e);
		}
	}

	private static void handle(UUID from, String name, String op, String id, String data) {
		Contact contact = MessageStore.contact(from);
		switch (op) {
			case "H" -> {
				// they have the mod: remember them and answer so they know we have it too
				Contact c = MessageStore.addContact(from, name);
				boolean isNew = !c.hasMod;
				c.hasMod = true;
				ack(from, name, "hello");
				if (isNew) Notifications.post(from, name, "Added you as a contact", null);
			}
			case "A" -> {
				if ("hello".equals(id)) {
					Contact c = MessageStore.addContact(from, name);
					if (!c.hasMod) Notifications.toast(name + " has Mars Phone");
					c.hasMod = true;
					c.helloSentAt = 0;
				} else {
					setStatus(from, id, MessageStore.DELIVERED);
				}
			}
			case "M", "G" -> {
				Convo c = MessageStore.convo(from, name);
				if (MessageStore.find(c, id) != null) return; // duplicate
				Msg m = new Msg();
				m.id = id;
				m.mine = false;
				if (op.equals("G")) {
					if (!GifCache.isSendableUrl(data)) return;
					m.gif = data;
				} else {
					m.text = data.length() > MAX_TEXT ? data.substring(0, MAX_TEXT) : data;
				}
				MessageStore.add(c, m);
				if (contact == null || !contact.hasMod) MessageStore.addContact(from, name).hasMod = true;
				ack(from, name, id);
				Notifications.onIncoming(from, name, m);
			}
			case "P" -> {
				Convo c = MessageStore.convo(from, name);
				if (MessageStore.find(c, id) != null) return;
				byte[] jpeg = Codec.decode(data);
				if (jpeg == null || jpeg.length > 600_000) return;
				try {
					if (ImageIO.read(new java.io.ByteArrayInputStream(jpeg)) == null) return; // must be a real image
					Msg m = new Msg();
					m.id = id;
					m.mine = false;
					m.photo = savePhoto(id, jpeg).toString();
					MessageStore.add(c, m);
					ack(from, name, id);
					Notifications.onIncoming(from, name, m);
				} catch (Exception e) {
					MarsPhoneClient.LOG.warn("Bad photo from {}", name, e);
				}
			}
			case "R" -> {
				Convo c = MessageStore.existingConvo(from);
				if (c == null) return;
				Msg upTo = MessageStore.find(c, id);
				if (upTo == null) return;
				long now = System.currentTimeMillis();
				for (Msg m : c.msgs) {
					if (m.mine && m.status < MessageStore.READ && m.time <= upTo.time + 1) {
						m.status = MessageStore.READ;
						m.readAt = now;
					}
				}
				MessageStore.markDirty();
			}
			case "W" -> CallAudio.receive(from, id, data);
			case "F" -> CallVideo.receive(from, id, data);
			case "C", "K", "N", "X", "U", "V" -> CallManager.onSignal(from, name, op, id, data);
			case "E" -> {
				Msg m = MessageStore.find(MessageStore.existingConvo(from), id);
				if (m != null && !m.mine && !m.deleted && m.gif == null) {
					m.text = data.length() > MAX_TEXT ? data.substring(0, MAX_TEXT) : data;
					m.edited = true;
					MessageStore.markDirty();
				}
			}
			case "D" -> {
				Msg m = MessageStore.find(MessageStore.existingConvo(from), id);
				if (m != null && !m.mine) {
					m.deleted = true;
					m.text = "";
					m.gif = null;
					MessageStore.markDirty();
				}
			}
			default -> {
			}
		}
	}
}
