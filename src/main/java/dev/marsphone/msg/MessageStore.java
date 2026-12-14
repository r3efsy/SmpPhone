package dev.marsphone.msg;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.marsphone.MarsPhoneClient;
import dev.marsphone.config.MarsConfig;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Contacts and conversations, saved per server in config/marsphone/chats/<server>.json. */
public final class MessageStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MAX_PER_CONVO = 300;

	public static final int QUEUED = 0, SENT = 1, DELIVERED = 2, READ = 3;

	public static final class Contact {
		public UUID id;
		public String name;
		/** Confirmed: they answered our hello, or they messaged us with the mod. */
		public boolean hasMod;
		/** We sent a hello and are waiting for the answer. */
		public long helloSentAt;
		public long added = System.currentTimeMillis();
	}

	public static final class Msg {
		public String id;
		public boolean mine;
		public String text = "";
		/** Non-null for a GIF message: the GIF's https URL. */
		public String gif;
		/** Non-null for a photo message: path of the JPEG on disk. */
		public String photo;
		/** Photo upload progress 0..100 (mine, while sending). */
		public int progress = 100;
		/** When the other person read it (mine, status READ). */
		public long readAt;
		public long time = System.currentTimeMillis();
		public boolean edited;
		public boolean deleted;
		/** Only for my messages: QUEUED, SENT or DELIVERED. */
		public int status;
	}

	public static final class Convo {
		public UUID peer;
		public String name;
		public List<Msg> msgs = new ArrayList<>();
		public int unread;
		public long last;
		/** Last message id we told them we read (so we don't repeat read receipts). */
		public String readSent;
	}

	/** A FaceTime call in the Recents list. result: answered, missed, declined, cancelled, no answer. */
	public static final class Call {
		public UUID peer;
		public String name;
		public boolean incoming;
		public String result = "answered";
		public long time = System.currentTimeMillis();
		public int seconds;
	}

	private static final class Data {
		Map<String, Contact> contacts = new LinkedHashMap<>();
		Map<String, Convo> convos = new LinkedHashMap<>();
		List<Call> calls = new ArrayList<>();
	}

	private static Data data = new Data();
	private static Path file;
	private static boolean dirty;

	private MessageStore() {}

	public static void load(String serverKey) {
		String safe = serverKey.toLowerCase().replaceAll("[^a-z0-9._-]", "_");
		file = MarsConfig.dir().resolve("chats").resolve(safe + ".json");
		data = new Data();
		if (Files.exists(file)) {
			try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Data d = GSON.fromJson(r, Data.class);
				if (d != null) {
					if (d.contacts == null) d.contacts = new LinkedHashMap<>();
					if (d.convos == null) d.convos = new LinkedHashMap<>();
					if (d.calls == null) d.calls = new ArrayList<>();
					data = d;
				}
			} catch (Exception e) {
				MarsPhoneClient.LOG.warn("Couldn't read Mars Phone chats {}", file, e);
			}
		}
	}

	public static void markDirty() {
		dirty = true;
	}

	public static void saveIfDirty() {
		if (dirty) save();
	}

	public static void save() {
		if (file == null) return;
		dirty = false;
		try {
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(data, w);
			}
		} catch (Exception e) {
			MarsPhoneClient.LOG.warn("Couldn't save Mars Phone chats", e);
		}
	}

	/* ---------- contacts ---------- */

	public static List<Contact> contacts() {
		List<Contact> list = new ArrayList<>(data.contacts.values());
		list.sort(Comparator.comparing((Contact c) -> !c.hasMod).thenComparing(c -> c.name == null ? "" : c.name.toLowerCase()));
		return list;
	}

	public static Contact contact(UUID id) {
		return id == null ? null : data.contacts.get(id.toString());
	}

	public static Contact addContact(UUID id, String name) {
		Contact c = data.contacts.get(id.toString());
		if (c == null) {
			c = new Contact();
			c.id = id;
			data.contacts.put(id.toString(), c);
		}
		if (name != null && !name.isBlank()) {
			c.name = name;
			// a request added by name may have used a different UUID than the server's (offline-mode servers):
			// the real one wins, drop the unconfirmed duplicate
			String key = id.toString();
			data.contacts.values().removeIf(o -> !o.hasMod && !o.id.toString().equals(key) && name.equalsIgnoreCase(o.name));
		}
		markDirty();
		return c;
	}

	public static void removeContact(UUID id) {
		data.contacts.remove(id.toString());
		markDirty();
	}

	/* ---------- conversations ---------- */

	public static List<Convo> convos() {
		List<Convo> list = new ArrayList<>(data.convos.values());
		list.sort(Comparator.comparingLong((Convo c) -> c.last).reversed());
		return list;
	}

	public static Convo convo(UUID peer, String name) {
		Convo c = data.convos.get(peer.toString());
		if (c == null) {
			c = new Convo();
			c.peer = peer;
			c.name = name;
			c.last = System.currentTimeMillis();
			data.convos.put(peer.toString(), c);
		}
		if (name != null && !name.isBlank()) c.name = name;
		return c;
	}

	public static Convo existingConvo(UUID peer) {
		return peer == null ? null : data.convos.get(peer.toString());
	}

	public static Msg find(Convo c, String id) {
		if (c == null || id == null) return null;
		for (int i = c.msgs.size() - 1; i >= 0; i--) {
			if (id.equals(c.msgs.get(i).id)) return c.msgs.get(i);
		}
		return null;
	}

	public static void add(Convo c, Msg m) {
		c.msgs.add(m);
		c.last = m.time;
		if (!m.mine) c.unread++;
		while (c.msgs.size() > MAX_PER_CONVO) c.msgs.remove(0);
		markDirty();
	}

	public static int totalUnread() {
		int n = 0;
		for (Convo c : data.convos.values()) n += c.unread;
		return n;
	}

	public static List<Call> calls() {
		return data.calls;
	}

	public static void addCall(Call c) {
		data.calls.add(0, c);
		while (data.calls.size() > 60) data.calls.remove(data.calls.size() - 1);
		markDirty();
	}

	public static int missedCalls() {
		int n = 0;
		for (Call c : data.calls) if (c.incoming && "missed".equals(c.result) && c.time > lastCallsSeen) n++;
		return n;
	}

	public static long lastCallsSeen = System.currentTimeMillis();

	public static void clearAll() {
		data.convos.clear();
		markDirty();
	}

	public static String newId() {
		// 6 base36 chars: unique enough per conversation, short enough for the /msg budget
		long v = Math.abs(UUID.randomUUID().getLeastSignificantBits()) % 2176782336L;
		StringBuilder s = new StringBuilder(Long.toString(v, 36));
		while (s.length() < 6) s.insert(0, '0');
		return s.toString();
	}
}
