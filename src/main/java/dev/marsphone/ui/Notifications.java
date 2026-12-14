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

import java.util.UUID;

/** Banners (new message) and toasts (short status pills), shown on the phone and on the HUD. */
public final class Notifications {
	public record Banner(UUID from, String title, String text, long at) {}

	public static final long BANNER_MS = 4500;
	public static final long TOAST_MS = 2200;

	private static Banner banner;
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
		if (MarsConfig.get().banners) banner = new Banner(from, title, text, System.currentTimeMillis());
		if (sound != null) play(sound, 1.8f);
	}

	/** A message arrived: if you're reading that chat, mark it read; otherwise show a banner. */
	public static void onIncoming(UUID from, String name, MessageStore.Msg m) {
		MessageStore.Convo c = MessageStore.existingConvo(from);
		boolean reading = PhoneController.view() == PhoneView.FOCUS && MessagesApp.isReading(from);
		if (reading && c != null) {
			c.unread = 0;
			play(SoundEvents.NOTE_BLOCK_HAT, 1.6f);
			return;
		}
		post(from, name, m.gif != null ? "GIF" : m.text, SoundEvents.NOTE_BLOCK_PLING);
	}

	public static void play(Holder<SoundEvent> sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
	}

	public static void click() {
		play(SoundEvents.UI_BUTTON_CLICK, 1.6f);
	}
}
