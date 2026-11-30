package yibo.multilinecb.client.gui;

import org.jspecify.annotations.Nullable;

/**
 * A single logical command line exposed to {@link LineCommandSuggestions}.
 * Implemented by {@link MultilineCommandEdit} so that command completion can
 * work on one line of a multi-line editor without knowing about the surrounding text.
 */
public interface CommandInput {
	String getValue();

	int getCursorPosition();

	int getScreenX(int charIndex);

	int getViewportLeft();

	int getInnerWidth();

	void setSuggestion(@Nullable String suggestion);

	boolean isBordered();

	void setValue(String value);

	void setCursorPosition(int pos);

	void setHighlightPos(int pos);

	boolean isFocused();
}
