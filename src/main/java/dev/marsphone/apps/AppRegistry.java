package dev.marsphone.apps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All apps, in home screen order. The first four also sit in the dock. */
public final class AppRegistry {
	private static final Map<String, PhoneApp> APPS = new LinkedHashMap<>();

	private AppRegistry() {}

	public static void registerDefaults() {
		register(new MessagesApp());
		register(new CameraApp());
		register(new PhotosApp());
		register(new ContactsApp());
		register(new SettingsApp());
	}

	public static void register(PhoneApp app) {
		APPS.put(app.id(), app);
	}

	public static PhoneApp get(String id) {
		return APPS.get(id);
	}

	public static List<PhoneApp> all() {
		return Collections.unmodifiableList(new ArrayList<>(APPS.values()));
	}
}
