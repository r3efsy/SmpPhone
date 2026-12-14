package dev.marsphone.ui;

import dev.marsphone.apps.MessagesApp;
import dev.marsphone.config.MarsConfig;
import dev.marsphone.core.PhoneController;
import dev.marsphone.core.PhoneView;
import dev.marsphone.msg.MessageStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Banners (top of the phone + the dark HUD notification in the top-left of the game), toasts, and the
 * history shown in Notification Center (tap the clock in the status bar).
 */
public final class Notifications {
	public record Banner(UUID from, String title, String text, long at) {}

	public static final long BANNER_MS = 4500, TOAST_MS = 2200;

	private static Banner banner;
	private static final List<Banner> HISTORY = new ArrayList<>();
	private static String toast;
	private static long toastAt;

	private Notifications() {}

	public static Banner banner() {
		if (banner != null && System.currentTimeMillis() - banner.at() > BANNER_MS) banner = null;
		return banner;
	}

	public static void dismissBanner() {
		banner = null;
	}

	public static List<Banner> history() {
		return HISTORY;
	}

	public static void clearHistory() {
		HISTORY.clear();
	}

	public static String toast() {
		if (toast != null && System.currentTimeMillis() - toastAt > TOAST_MS) toast = null;
		return toast;
	}

	public static long toastAge() {
		return System.currentTimeMillis() - toastAt;
	}

	public static void toast(String text) {
		toast = text;
		toastAt = System.currentTimeMillis();
	}

	public static void post(UUID from, String title, String text, Holder<SoundEvent> sound) {
		Banner b = new Banner(from, title, text, System.currentTimeMillis());
		HISTORY.add(0, b);
		while (HISTORY.size() > 40) HISTORY.remove(HISTORY.size() - 1);
		if (MarsConfig.get().banners) banner = b;
		if (sound != null) play(sound, 1.8f);
	}

	/** New message: if you're reading that chat in focus, it's read right away; otherwise a banner. */
	public static void onIncoming(UUID from, String name, MessageStore.Msg m) {
		boolean reading = PhoneController.view() == PhoneView.FOCUS && MessagesApp.isReading(from);
		if (reading) {
			MessagesApp.markRead(from, name);
			play(SoundEvents.NOTE_BLOCK_HAT, 1.6f);
			return;
		}
		post(from, name, m.gif != null ? "GIF" : m.photo != null ? "📷 Photo" : m.text, SoundEvents.NOTE_BLOCK_PLING);
	}

	public static void play(Holder<SoundEvent> sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
	}

	public static void click() {
		play(SoundEvents.UI_BUTTON_CLICK, 1.7f);
	}
}
