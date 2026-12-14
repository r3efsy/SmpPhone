package dev.marsphone.ui;

import java.util.function.Consumer;

/**
 * An app's request for the phone's text box this frame: where it goes, its hint and what Enter does.
 * key identifies the field; when it changes, the box is cleared (so a search doesn't leak into a chat).
 */
public record InputSpec(String key, int x, int y, int w, String hint, int maxLength, int textColor, Consumer<String> onSubmit) {}
