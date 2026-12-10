package dev.smpphone.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.smpphone.SmpPhone;
import dev.smpphone.network.Payloads;
import dev.smpphone.network.Payloads.CallState;
import dev.smpphone.network.Payloads.FaceFeed;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Everything the phone remembers: chats, contacts, recent calls and the current call. Saved per server. */
public final class PhoneState {
	private static final PhoneState INSTANCE = new PhoneState();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static PhoneState get() {
		return INSTANCE;
	}

	public static final class Msg {
		public boolean mine;
		public String text;
		public long time;

		Msg() {}

		Msg(boolean mine, String text, long time) {
			this.mine = mine;
			this.text = text;
			this.time = time;
		}
	}

	public static final class Convo {
		public String id;
		public String name;
		public List<Msg> msgs = new ArrayList<>();
		public int unread;
		public long last;

		Convo() {}

		Convo(UUID id, String name) {
			this.id = id.toString();
			this.name = name;
		}

		public UUID uuid() {
			return UUID.fromString(id);
		}
	}

	public static final class Contact {
		public String name;
		public long since;
		public int ringtone;
		public boolean favorite;
	}

	public static final int RECENT_OUT = 0, RECENT_IN = 1, RECENT_MISSED = 2;

	public static final class Recent {
		public String id;
		public String name;
		public int kind;
		public boolean video;
		public long time;

		Recent() {}

		Recent(UUID id, String name, int kind, boolean video, long time) {
			this.id = id.toString();
			this.name = name;
			this.kind = kind;
			this.video = video;
			this.time = time;
		}

		public UUID uuid() {
			return UUID.fromString(id);
		}
	}

	private static final class SaveData {
		Map<String, Convo> convos = new HashMap<>();
		Map<String, Contact> contacts = new HashMap<>();
		List<Recent> recents = new ArrayList<>();
	}

	private SaveData data = new SaveData();
	private Path file;
	private boolean dirty;

	// Current call (not saved)
	public UUID callId;
	public String callName = "";
	public int callState = Payloads.STATE_ENDED;
	public boolean callVideo, callVoice, callMinimized, cameraOn = true;
	public String callInfo = "";
	public long connectedAt, endedAt;
	private boolean wasIncoming, wasConnected;
	public FaceFeed feed;

	// latest live FaceTime frame from the other person
	public int[] video;
	public int videoW, videoH;
	public long videoAt;

	public boolean hasLiveVideo() {
		return video != null && System.currentTimeMillis() - videoAt < 2500;
	}

	// Banner shown on the HUD when the phone is put away
	public UUID bannerId;
	public String bannerTitle, bannerText;
	public long bannerAt;

	// Small toast shown inside the phone
	public String toast;
	public long toastAt;

	private PhoneState() {}

	/* ---------- saving ---------- */

	public void load(String serverKey) {
		save();
		String safe = serverKey.replaceAll("[^a-zA-Z0-9._-]", "_");
		file = FabricLoader.getInstance().getConfigDir().resolve("smpphone").resolve(safe + ".json");
		data = new SaveData();
		if (Files.exists(file)) {
			try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				SaveData loaded = GSON.fromJson(r, SaveData.class);
				if (loaded != null) {
					if (loaded.convos != null) data.convos = loaded.convos;
					if (loaded.contacts != null) data.contacts = loaded.contacts;
					if (loaded.recents != null) data.recents = loaded.recents;
				}
			} catch (Exception e) {
				SmpPhone.LOG.warn("Couldn't read phone data from {}", file, e);
			}
		}
	}

	public void markDirty() {
		dirty = true;
	}

	public void save() {
		if (!dirty || file == null) return;
		dirty = false;
		try {
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(data, w);
			}
		} catch (Exception e) {
			SmpPhone.LOG.warn("Couldn't save phone data to {}", file, e);
		}
	}

	public void onDisconnect() {
		save();
		file = null;
		data = new SaveData();
		callId = null;
		callState = Payloads.STATE_ENDED;
		feed = null;
		bannerTitle = null;
		toast = null;
	}

	/* ---------- contacts ---------- */

	/** Remembers someone the first time you see them online. */
	public Contact contact(UUID id, String name) {
		Contact c = data.contacts.get(id.toString());
		if (c == null) {
			c = new Contact();
			c.name = name;
			c.since = System.currentTimeMillis();
			data.contacts.put(id.toString(), c);
			dirty = true;
		} else if (name != null && !name.isEmpty() && !name.equals(c.name)) {
			c.name = name;
			dirty = true;
		}
		return c;
	}

	public Map<String, Contact> contacts() {
		return data.contacts;
	}

	/* ---------- messages ---------- */

	public Convo convo(UUID id, String name) {
		Convo c = data.convos.computeIfAbsent(id.toString(), k -> new Convo(id, name));
		if (name != null && !name.isEmpty()) c.name = name;
		return c;
	}

	public Convo existingConvo(UUID id) {
		return id == null ? null : data.convos.get(id.toString());
	}

	public void addMessage(UUID id, String name, String text, boolean mine) {
		Convo c = convo(id, name);
		contact(id, name);
		long now = System.currentTimeMillis();
		c.msgs.add(new Msg(mine, text, now));
		while (c.msgs.size() > 200) c.msgs.remove(0);
		c.last = now;
		if (!mine) c.unread++;
		dirty = true;
	}

	public void markRead(Convo c) {
		if (c.unread != 0) {
			c.unread = 0;
			dirty = true;
		}
	}

	public List<Convo> sortedConvos() {
		List<Convo> list = new ArrayList<>(data.convos.values());
		list.removeIf(c -> c.msgs.isEmpty());
		list.sort(Comparator.comparingLong((Convo c) -> c.last).reversed());
		return list;
	}

	public int totalUnread() {
		int n = 0;
		for (Convo c : data.convos.values()) n += c.unread;
		return n;
	}

	public List<Recent> recents() {
		return data.recents;
	}

	public int missedCalls() {
		int n = 0;
		for (Recent r : data.recents) if (r.kind == RECENT_MISSED && System.currentTimeMillis() - r.time < 600_000) n++;
		return n;
	}

	/* ---------- calls ---------- */

	public boolean inCall() {
		return callState != Payloads.STATE_ENDED;
	}

	/** True while a call is going on, and for a moment after it ends so "Call ended" shows. */
	public boolean callVisible() {
		return inCall() || (callId != null && System.currentTimeMillis() - endedAt < 1800);
	}

	public void beginOutgoing(UUID id, String name, boolean video) {
		callId = id;
		callName = name;
		callState = Payloads.STATE_OUTGOING;
		callVideo = video;
		callVoice = false;
		callInfo = "";
		callMinimized = false;
		cameraOn = true;
		wasIncoming = false;
		wasConnected = false;
		feed = null;
	}

	public void onCallState(CallState p) {
		int prev = callState;
		boolean sameCall = p.partner().equals(callId);
		if (!sameCall && p.state() == Payloads.STATE_ENDED && inCall()) return; // stale packet

		callId = p.partner();
		if (!p.partnerName().isEmpty() || !sameCall) callName = p.partnerName();
		callVideo = p.video();
		callInfo = p.info();
		long now = System.currentTimeMillis();

		switch (p.state()) {
			case Payloads.STATE_INCOMING -> {
				wasIncoming = true;
				wasConnected = false;
				callMinimized = false;
				cameraOn = true;
				callVoice = p.voice();
			}
			case Payloads.STATE_OUTGOING -> {
				wasIncoming = false;
				wasConnected = false;
				callVoice = p.voice();
			}
			case Payloads.STATE_CONNECTED -> {
				if (prev != Payloads.STATE_CONNECTED) connectedAt = now;
				wasConnected = true;
				callVoice = p.voice();
			}
			case Payloads.STATE_ENDED -> {
				endedAt = now;
				feed = null;
				video = null;
				if (prev != Payloads.STATE_ENDED) {
					int kind = wasIncoming ? (wasConnected ? RECENT_IN : RECENT_MISSED) : RECENT_OUT;
					data.recents.add(0, new Recent(callId, callName, kind, callVideo, now));
					while (data.recents.size() > 50) data.recents.remove(data.recents.size() - 1);
					dirty = true;
					if (kind == RECENT_MISSED) banner(callId, callName, callVideo ? "Missed FaceTime" : "Missed call");
				}
			}
			default -> { }
		}
		callState = p.state();
		if (!callName.isEmpty()) contact(callId, callName);
	}

	public void banner(UUID id, String title, String text) {
		bannerId = id;
		bannerTitle = title;
		bannerText = text;
		bannerAt = System.currentTimeMillis();
	}

	public void toast(String text) {
		toast = text;
		toastAt = System.currentTimeMillis();
	}

	public String callTimer() {
		long s = Math.max(0, (System.currentTimeMillis() - connectedAt) / 1000);
		return String.format("%02d:%02d", s / 60, s % 60);
	}
}
