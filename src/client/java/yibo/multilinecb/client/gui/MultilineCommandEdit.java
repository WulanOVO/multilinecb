package yibo.multilinecb.client.gui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractTextAreaWidget;
import net.minecraft.client.gui.components.TextCursorUtils;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Command block input area where every physical line is an independent command.
 * Syntax highlighting and completion are provided by one {@link LineCommandSuggestions}
 * instance per line; only the line holding the caret shows its completion popup.
 */
public class MultilineCommandEdit extends AbstractTextAreaWidget {
	private static final int LINE_HEIGHT = 9;
	private static final AbstractScrollArea.ScrollbarSettings SCROLLBAR_SETTINGS = AbstractScrollArea.defaultSettings(LINE_HEIGHT);
	private static final int CURSOR_COLOR = -3092272;
	private static final int TEXT_COLOR = -2039584;
	private static final int MAX_LENGTH = 32500;

	private final Font font;
	private final Screen screen;
	private final List<String> lines = new ArrayList<>();
	private final List<LineEntry> entries = new ArrayList<>();
	private int cursorLine;
	private int cursorCol;
	private int horizontalScroll;
	private boolean draggingScrollbar;
	private int selectLine = -1;
	private int selectCol;
	private long focusedTime = Util.getMillis();

	private record SelectionRange(int firstLine, int firstCol, int lastLine, int lastCol) {
	}

	public MultilineCommandEdit(final Minecraft minecraft, final Screen screen, final Font font, final int x, final int y, final int width, final int height) {
		super(x, y, width, height, Component.translatable("advMode.command"), SCROLLBAR_SETTINGS, true, true);
		this.font = font;
		this.screen = screen;
		this.lines.add("");
		this.rebuildEntries();
		this.updateAll();
	}

	public String getValue() {
		int end = this.lines.size();
		while (end > 1 && this.lines.get(end - 1).isEmpty()) {
			end--;
		}
		return String.join("\n", this.lines.subList(0, end));
	}

	public void setValue(final String value) {
		String text = value == null ? "" : value;
		if (text.length() > MAX_LENGTH) {
			text = text.substring(0, MAX_LENGTH);
		}

		this.lines.clear();
		for (String line : text.split("\n", -1)) {
			this.lines.add(line);
		}

		this.cursorLine = this.lines.size() - 1;
		this.cursorCol = this.lines.get(this.cursorLine).length();
		this.clearSelection();
		this.rebuildEntries();
		this.updateAll();
	}

	/** The suggestions engine of the line the caret currently sits on. */
	public LineCommandSuggestions activeSuggestions() {
		return this.entries.get(this.cursorLine).suggestions;
	}

	public boolean handleSuggestionKey(final KeyEvent event) {
		return this.activeSuggestions().keyPressed(event);
	}

	public boolean handleSuggestionClick(final MouseButtonEvent event) {
		return this.activeSuggestions().mouseClicked(event);
	}

	public boolean handleSuggestionScroll(final double scroll) {
		return this.activeSuggestions().mouseScrolled(scroll);
	}

	/** Keeps the completion popup anchored to the caret line and horizontal scroll. */
	public void refreshSuggestionPosition() {
		if (!this.lineVisible(this.cursorLine)) {
			this.activeSuggestions().hide();
			return;
		}
		int caretY = this.getInnerTop() + this.cursorLine * LINE_HEIGHT;
		this.activeSuggestions().setSuggestionY(
			(int)(caretY - this.scrollAmount() + LINE_HEIGHT + 2)
		);
		this.activeSuggestions().refreshSuggestionX();
	}

	private boolean lineVisible(final int line) {
		int top = this.getInnerTop() + line * LINE_HEIGHT - (int)this.scrollAmount();
		return top + LINE_HEIGHT > this.getY() && top < this.getY() + this.height;
	}

	/** Refreshes parsing, completions and caret visibility. Called after every text/caret change. */
	public void updateAll() {
		while (this.entries.size() < this.lines.size()) {
			this.entries.add(new LineEntry(this.entries.size()));
		}

		while (this.entries.size() > this.lines.size()) {
			this.entries.remove(this.entries.size() - 1);
		}

		for (int i = 0; i < this.entries.size(); i++) {
			LineEntry entry = this.entries.get(i);
			entry.suggestions.updateCommandInfo();
			// The completion suffix belongs only at the end of its line.
			if (i != this.cursorLine || this.cursorCol != this.lines.get(i).length()) {
				entry.suggestion = null;
				if (i != this.cursorLine) {
					entry.suggestions.hide();
				}
			}
		}

		this.refreshSuggestionPosition();
		this.scrollCaretIntoView();
	}

	private void rebuildEntries() {
		this.entries.clear();
		for (int i = 0; i < this.lines.size(); i++) {
			this.entries.add(new LineEntry(i));
		}
	}

	private void scrollCaretIntoView() {
		double top = this.cursorLine * LINE_HEIGHT;
		int visible = Math.max(LINE_HEIGHT, this.height - this.totalInnerPadding());
		if (top < this.scrollAmount()) {
			this.setScrollAmount(top);
		} else if (top + LINE_HEIGHT > this.scrollAmount() + visible) {
			this.setScrollAmount(top + LINE_HEIGHT - visible);
		}

		int maxScroll = this.maxHorizontalScroll();
		if (maxScroll == 0) {
			this.horizontalScroll = 0;
			return;
		}
		int caretOffset = this.font.width(this.lines.get(this.cursorLine).substring(0, this.cursorCol));
		if (this.cursorCol == this.lines.get(this.cursorLine).length()) {
			caretOffset += this.suggestionWidth(this.cursorLine);
		}
		int innerWidth = this.innerWidth();
		if (caretOffset < this.horizontalScroll) {
			this.horizontalScroll = caretOffset;
		} else if (caretOffset + 6 > this.horizontalScroll + innerWidth) {
			this.horizontalScroll = caretOffset + 6 - innerWidth;
		}
		this.setHorizontalScroll(this.horizontalScroll);
	}

	private int suggestionWidth(final int line) {
		String suggestion = this.entries.get(line).suggestion;
		return suggestion == null ? 0 : this.font.width(suggestion);
	}

	private int innerWidth() {
		return Math.max(1, this.width - this.totalInnerPadding());
	}

	private int contentWidth() {
		int widest = 0;
		for (int i = 0; i < this.lines.size(); i++) {
			widest = Math.max(widest, this.font.width(this.lines.get(i)) + this.suggestionWidth(i));
		}
		return widest;
	}

	private int maxHorizontalScroll() {
		return Math.max(0, this.contentWidth() - this.innerWidth() + 6);
	}

	private void setHorizontalScroll(final int scroll) {
		this.horizontalScroll = Mth.clamp(scroll, 0, this.maxHorizontalScroll());
	}

	private int textLeft() {
		return this.getInnerLeft() - this.horizontalScroll;
	}

	private int horizontalThumbWidth() {
		return Mth.clamp(
			(int)((float)(this.width * this.width) / this.contentWidth()),
			SCROLLBAR_SETTINGS.scrollbarMinHeight(),
			this.width - 8
		);
	}

	private int horizontalBarY() {
		return this.getBottom();
	}

	private boolean isOverHorizontalScrollbar(final double x, final double y) {
		return this.maxHorizontalScroll() > 0
			&& x >= this.getX() && x < this.getRight()
			&& y >= this.horizontalBarY() && y < this.horizontalBarY() + this.scrollbarWidth();
	}

	// -------------------------------------------------------------------------------------------------
	// Text editing
	// -------------------------------------------------------------------------------------------------

	private boolean hasSelection() {
		return this.selectLine >= 0 && (this.selectLine != this.cursorLine || this.selectCol != this.cursorCol);
	}

	private void clearSelection() {
		this.selectLine = -1;
		this.selectCol = 0;
	}

	/** Normalizes a selection regardless of which end the caret is on. */
	private SelectionRange selectionRange() {
		boolean forward = this.selectLine < this.cursorLine
			|| (this.selectLine == this.cursorLine && this.selectCol <= this.cursorCol);
		return forward
			? new SelectionRange(this.selectLine, this.selectCol, this.cursorLine, this.cursorCol)
			: new SelectionRange(this.cursorLine, this.cursorCol, this.selectLine, this.selectCol);
	}

	private void deleteSelection() {
		if (!this.hasSelection()) {
			return;
		}

		SelectionRange range = this.selectionRange();
		int firstLine = range.firstLine();
		int firstCol = range.firstCol();
		int lastLine = range.lastLine();
		int lastCol = range.lastCol();

		if (firstLine == lastLine) {
			String line = this.lines.get(firstLine);
			this.lines.set(firstLine, line.substring(0, firstCol) + line.substring(lastCol));
		} else {
			String head = this.lines.get(firstLine).substring(0, firstCol);
			String tail = this.lines.get(lastLine).substring(lastCol);
			this.lines.subList(firstLine, lastLine + 1).clear();
			this.lines.add(firstLine, head + tail);
		}

		this.cursorLine = firstLine;
		this.cursorCol = firstCol;
		this.clearSelection();
	}

	public void insertText(final String input) {
		if (input == null || input.isEmpty()) {
			if (this.hasSelection()) {
				this.deleteSelection();
				this.updateAll();
			}
			return;
		}

		String text = StringUtil.filterText(input, true);
		this.deleteSelection();
		String[] parts = text.split("\n", -1);
		for (int i = 0; i < parts.length; i++) {
			String line = this.lines.get(this.cursorLine);
			this.lines.set(this.cursorLine, line.substring(0, this.cursorCol) + parts[i] + line.substring(this.cursorCol));
			this.cursorCol += parts[i].length();
			if (i < parts.length - 1) {
				this.splitLine();
			}
		}

		this.updateAll();
	}

	private void splitLine() {
		String line = this.lines.get(this.cursorLine);
		String tail = line.substring(this.cursorCol);
		this.lines.set(this.cursorLine, line.substring(0, this.cursorCol));
		this.lines.add(this.cursorLine + 1, tail);
		this.cursorLine++;
		this.cursorCol = 0;
	}

	private void backspace() {
		if (this.hasSelection()) {
			this.deleteSelection();
			return;
		}

		if (this.cursorCol > 0) {
			String line = this.lines.get(this.cursorLine);
			this.lines.set(this.cursorLine, line.substring(0, this.cursorCol - 1) + line.substring(this.cursorCol));
			this.cursorCol--;
			return;
		}

		if (this.cursorLine > 0) {
			String previous = this.lines.get(this.cursorLine - 1);
			String current = this.lines.remove(this.cursorLine);
			this.cursorLine--;
			this.cursorCol = previous.length();
			this.lines.set(this.cursorLine, previous + current);
		}
	}

	private void deleteForward() {
		if (this.hasSelection()) {
			this.deleteSelection();
			return;
		}

		String line = this.lines.get(this.cursorLine);
		if (this.cursorCol < line.length()) {
			this.lines.set(this.cursorLine, line.substring(0, this.cursorCol) + line.substring(this.cursorCol + 1));
			return;
		}

		if (this.cursorLine < this.lines.size() - 1) {
			String next = this.lines.remove(this.cursorLine + 1);
			this.lines.set(this.cursorLine, line + next);
		}
	}

	private void moveHorizontal(final int delta, final boolean extendSelection) {
		if (extendSelection && !this.hasSelection()) {
			this.selectLine = this.cursorLine;
			this.selectCol = this.cursorCol;
		}

		if (delta > 0) {
			if (this.cursorCol < this.lines.get(this.cursorLine).length()) {
				this.cursorCol++;
			} else if (this.cursorLine < this.lines.size() - 1) {
				this.cursorLine++;
				this.cursorCol = 0;
			}
		} else {
			if (this.cursorCol > 0) {
				this.cursorCol--;
			} else if (this.cursorLine > 0) {
				this.cursorLine--;
				this.cursorCol = this.lines.get(this.cursorLine).length();
			}
		}

		if (!extendSelection) {
			this.clearSelection();
		}
	}

	private void moveVertical(final int delta, final boolean extendSelection) {
		if (extendSelection && !this.hasSelection()) {
			this.selectLine = this.cursorLine;
			this.selectCol = this.cursorCol;
		}

		int target = Mth.clamp(this.cursorLine + delta, 0, this.lines.size() - 1);
		this.cursorCol = Math.min(this.cursorCol, this.lines.get(target).length());
		this.cursorLine = target;
		if (!extendSelection) {
			this.clearSelection();
		}
	}

	private String selectedText() {
		if (!this.hasSelection()) {
			return "";
		}

		SelectionRange range = this.selectionRange();
		int firstLine = range.firstLine();
		int firstCol = range.firstCol();
		int lastLine = range.lastLine();
		int lastCol = range.lastCol();
		List<String> pieces = new ArrayList<>();
		for (int i = firstLine; i <= lastLine; i++) {
			String line = this.lines.get(i);
			int from = i == firstLine ? firstCol : 0;
			int to = i == lastLine ? lastCol : line.length();
			pieces.add(line.substring(from, to));
		}
		return String.join("\n", pieces);
	}

	// -------------------------------------------------------------------------------------------------
	// Widget events
	// -------------------------------------------------------------------------------------------------

	@Override
	public boolean keyPressed(final KeyEvent event) {
		int key = event.shortcutKey();
		if (event.isConfirmation()) {
			this.insertText("\n");
			return true;
		}

		switch (key) {
			case 8: // Backspace
				this.backspace();
				break;
			case 127: // Delete
				this.deleteForward();
				break;
			case 1073741898: // Home
				this.cursorCol = 0;
				this.clearSelection();
				break;
			case 1073741901: // End
				this.cursorCol = this.lines.get(this.cursorLine).length();
				this.clearSelection();
				break;
			case 1073741903: // Right
				this.moveHorizontal(1, event.hasShiftDown());
				break;
			case 1073741904: // Left
				this.moveHorizontal(-1, event.hasShiftDown());
				break;
			case 1073741905: // Down
				this.moveVertical(1, event.hasShiftDown());
				break;
			case 1073741906: // Up
				this.moveVertical(-1, event.hasShiftDown());
				break;
			default:
				if (event.isSelectAll()) {
					this.selectLine = 0;
					this.selectCol = 0;
					this.cursorLine = this.lines.size() - 1;
					this.cursorCol = this.lines.get(this.cursorLine).length();
					this.updateAll();
					return true;
				} else if (event.isCopy()) {
					Minecraft.getInstance().keyboardHandler.setClipboard(this.selectedText());
					return true;
				} else if (event.isCut()) {
					Minecraft.getInstance().keyboardHandler.setClipboard(this.selectedText());
					this.deleteSelection();
					this.updateAll();
					return true;
				} else if (event.isPaste()) {
					this.insertText(Minecraft.getInstance().keyboardHandler.getClipboard());
					return true;
				} else {
					return false;
				}
		}

		this.updateAll();
		return true;
	}

	@Override
	public boolean charTyped(final CharacterEvent event) {
		if (this.visible && this.isFocused() && event.isAllowedChatCharacter()) {
			this.insertText(event.codepointAsString());
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(final double mouseX, final double mouseY, final double scrollX, final double scrollY) {
		if (!this.visible) {
			return false;
		}
		if (scrollX != 0) {
			this.setHorizontalScroll(this.horizontalScroll - (int)(scrollX * LINE_HEIGHT));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean updateScrolling(final MouseButtonEvent event) {
		this.draggingScrollbar = this.isValidClickButton(event.buttonInfo()) && this.isOverHorizontalScrollbar(event.x(), event.y());
		return super.updateScrolling(event) || this.draggingScrollbar;
	}

	@Override
	public void onClick(final MouseButtonEvent event, final boolean doubleClick) {
		if (this.draggingScrollbar) {
			return;
		}
		this.selectLine = -1;
		this.seekCursorScreen(event.x(), event.y());
		if (doubleClick) {
			String line = this.lines.get(this.cursorLine);
			int end = line.indexOf(' ', this.cursorCol);
			int start = this.cursorCol;
			while (start > 0 && line.charAt(start - 1) != ' ') {
				start--;
			}
			if (end < 0) {
				end = line.length();
			}
			this.selectLine = this.cursorLine;
			this.selectCol = start;
			this.cursorCol = end;
		}
		this.updateAll();
	}

	@Override
	protected void onDrag(final MouseButtonEvent event, final double dx, final double dy) {
		if (this.draggingScrollbar) {
			if (event.x() < this.getX()) {
				this.setHorizontalScroll(0);
			} else if (event.x() > this.getRight()) {
				this.setHorizontalScroll(this.maxHorizontalScroll());
			} else {
				double max = Math.max(1, this.maxHorizontalScroll());
				double dragScale = Math.max(1.0, max / (this.width - this.horizontalThumbWidth()));
				this.setHorizontalScroll((int)(this.horizontalScroll + dx * dragScale));
			}
			return;
		}
		if (this.selectLine < 0) {
			this.selectLine = this.cursorLine;
			this.selectCol = this.cursorCol;
		}
		this.seekCursorScreen(event.x(), event.y());
		this.updateAll();
	}

	@Override
	public void onRelease(final MouseButtonEvent event) {
		this.draggingScrollbar = false;
		super.onRelease(event);
	}

	private void seekCursorScreen(final double x, final double y) {
		double localX = x - this.getX() - this.innerPadding() + this.horizontalScroll;
		double localY = y - this.getY() - this.innerPadding() + this.scrollAmount();
		this.cursorLine = Mth.clamp((int)(localY / LINE_HEIGHT), 0, this.lines.size() - 1);
		this.cursorCol = this.font.plainSubstrByWidth(this.lines.get(this.cursorLine), Math.max(0, (int)localX)).length();
	}

	@Override
	public void setFocused(final boolean focused) {
		super.setFocused(focused);
		if (focused) {
			this.focusedTime = Util.getMillis();
		}
		Minecraft.getInstance().onTextInputFocusChange(this, focused);
	}

	@Override
	public boolean capturesInput() {
		return this.visible && this.isFocused();
	}

	@Override
	public boolean isMouseOver(final double mouseX, final double mouseY) {
		return super.isMouseOver(mouseX, mouseY) || this.isOverHorizontalScrollbar(mouseX, mouseY);
	}

	@Override
	protected int getInnerHeight() {
		return this.lines.size() * LINE_HEIGHT;
	}

	@Override
	public void updateWidgetNarration(final NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.editBox", this.getMessage(), this.getValue()));
	}

	// -------------------------------------------------------------------------------------------------
	// Rendering
	// -------------------------------------------------------------------------------------------------

	/** Drawn by the screen after every widget so the popup is never covered by other controls. */
	public void renderOverlay(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		if (this.visible) {
			this.activeSuggestions().extractRenderState(graphics, mouseX, mouseY);
		}
	}

	@Override
	protected void extractContents(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		int innerLeft = this.getInnerLeft();
		int drawTop = this.getInnerTop();
		int textLeft = this.textLeft();
		int innerWidth = this.innerWidth();
		boolean showCursor = this.isFocused() && TextCursorUtils.isCursorVisible(Util.getMillis() - this.focusedTime);

		String caretLineText = this.lines.get(this.cursorLine);
		int caretCol = Mth.clamp(this.cursorCol, 0, caretLineText.length());
		int caretX = textLeft + this.font.width(
			this.format(this.entries.get(this.cursorLine), caretLineText.substring(0, caretCol), 0)
		);
		int caretY = drawTop + this.cursorLine * LINE_HEIGHT;
		boolean caretVisible = this.lineVisible(this.cursorLine);

		if (this.hasSelection()) {
			SelectionRange range = this.selectionRange();
			int firstLine = range.firstLine();
			int firstCol = range.firstCol();
			int lastLine = range.lastLine();
			int lastCol = range.lastCol();
			for (int i = firstLine; i <= lastLine; i++) {
				int y = drawTop + i * LINE_HEIGHT;
				if (!this.lineVisible(i)) {
					continue;
				}
				String line = this.lines.get(i);
				int from = i == firstLine ? firstCol : 0;
				int to = i == lastLine ? lastCol : line.length();
				int x1 = textLeft + this.font.width(line.substring(0, from));
				int x2 = textLeft + this.font.width(line.substring(0, to));
				graphics.textHighlight(x1, y, x2, y + LINE_HEIGHT, true);
			}
		}

		for (int i = 0; i < this.lines.size(); i++) {
			int y = drawTop + i * LINE_HEIGHT;
			if (!this.lineVisible(i)) {
				continue;
			}

			LineEntry entry = this.entries.get(i);
			String line = this.lines.get(i);
			if (i == this.cursorLine) {
				String before = line.substring(0, this.cursorCol);
				String after = line.substring(this.cursorCol);
				FormattedCharSequence beforeFormatted = this.format(entry, before, 0);
				FormattedCharSequence afterFormatted = this.format(entry, after, this.cursorCol);
				graphics.text(this.font, beforeFormatted, textLeft, y, TEXT_COLOR, true);
				int lineCursorX = textLeft + this.font.width(beforeFormatted);
				graphics.text(this.font, afterFormatted, lineCursorX, y, TEXT_COLOR, true);
				if (this.cursorCol == line.length() && entry.suggestion != null) {
					graphics.text(this.font, entry.suggestion, lineCursorX, y, -8355712, true);
				}
			} else {
				graphics.text(this.font, this.format(entry, line, 0), textLeft, y, TEXT_COLOR, true);
			}
		}

		if (showCursor && caretVisible) {
			if (caretCol < caretLineText.length()) {
				TextCursorUtils.extractInsertCursor(graphics, caretX, caretY, CURSOR_COLOR, LINE_HEIGHT + 1);
			} else {
				TextCursorUtils.extractAppendCursor(graphics, this.font, caretX, caretY, CURSOR_COLOR, true);
			}
		}

		if (this.isHovered()) {
			graphics.requestCursor(CursorTypes.IBEAM);
		}

		if (this.capturesInput() && caretVisible) {
			int imeX = Mth.clamp(caretX, innerLeft, innerLeft + innerWidth - 1);
			Minecraft.getInstance().textInputManager().setTextInputArea(imeX, caretY, imeX + 1, caretY + LINE_HEIGHT + 1);
		}
	}

	@Override
	protected void extractScrollbar(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		super.extractScrollbar(graphics, mouseX, mouseY);
		int maxScroll = this.maxHorizontalScroll();
		if (maxScroll == 0) {
			return;
		}

		int barY = this.horizontalBarY();
		int barHeight = this.scrollbarWidth();
		int thumbWidth = this.horizontalThumbWidth();
		int thumbX = this.getX() + (int)(this.horizontalScroll * (this.width - thumbWidth) / (double)maxScroll);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLBAR_SETTINGS.backgroundSprite(), this.getX(), barY, this.width, barHeight);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLBAR_SETTINGS.scrollerSprite(), thumbX, barY, thumbWidth, barHeight);
		if (this.isOverHorizontalScrollbar(mouseX, mouseY)) {
			graphics.requestCursor(this.draggingScrollbar ? CursorTypes.RESIZE_EW : CursorTypes.POINTING_HAND);
		}
	}

	private FormattedCharSequence format(final LineEntry entry, final String text, final int offset) {
		FormattedCharSequence formatted = entry.suggestions.formatChat(text, offset);
		return formatted == null ? FormattedCharSequence.forward(text, net.minecraft.network.chat.Style.EMPTY) : formatted;
	}

	// -------------------------------------------------------------------------------------------------
	// CommandInput implementation for one logical line
	// -------------------------------------------------------------------------------------------------

	private final class LineEntry implements CommandInput {
		private final int index;
		private final LineCommandSuggestions suggestions;
		private @Nullable String suggestion;

		private LineEntry(final int index) {
			this.index = index;
			this.suggestions = new LineCommandSuggestions(
				Minecraft.getInstance(),
				MultilineCommandEdit.this.screen,
				this,
				MultilineCommandEdit.this.font,
				true,
				true,
				0,
				7,
				false,
				0xE61C1C1C
			);
			this.suggestions.setAllowSuggestions(true);
		}

		@Override
		public String getValue() {
			return MultilineCommandEdit.this.lines.get(this.index);
		}

		@Override
		public int getCursorPosition() {
			return this.index == MultilineCommandEdit.this.cursorLine ? MultilineCommandEdit.this.cursorCol : this.getValue().length();
		}

		@Override
		public int getScreenX(final int charIndex) {
			String line = this.getValue();
			int clamped = Mth.clamp(charIndex, 0, line.length());
			return MultilineCommandEdit.this.textLeft() + MultilineCommandEdit.this.font.width(line.substring(0, clamped));
		}

		@Override
		public int getViewportLeft() {
			return MultilineCommandEdit.this.getInnerLeft();
		}

		@Override
		public int getInnerWidth() {
			return MultilineCommandEdit.this.width - MultilineCommandEdit.this.totalInnerPadding();
		}

		@Override
		public void setSuggestion(final @Nullable String suggestion) {
			this.suggestion = suggestion;
			if (suggestion != null && this.index == MultilineCommandEdit.this.cursorLine) {
				MultilineCommandEdit.this.scrollCaretIntoView();
			}
		}

		@Override
		public boolean isBordered() {
			return true;
		}

		@Override
		public void setValue(final String value) {
			MultilineCommandEdit.this.lines.set(this.index, value);
			MultilineCommandEdit.this.cursorLine = this.index;
			MultilineCommandEdit.this.cursorCol = value.length();
			MultilineCommandEdit.this.clearSelection();
			MultilineCommandEdit.this.updateAll();
		}

		@Override
		public void setCursorPosition(final int pos) {
			MultilineCommandEdit.this.cursorLine = this.index;
			MultilineCommandEdit.this.cursorCol = Mth.clamp(pos, 0, this.getValue().length());
			MultilineCommandEdit.this.clearSelection();
			MultilineCommandEdit.this.updateAll();
		}

		@Override
		public void setHighlightPos(final int pos) {
			MultilineCommandEdit.this.cursorLine = this.index;
			MultilineCommandEdit.this.cursorCol = Mth.clamp(pos, 0, this.getValue().length());
		}

		@Override
		public boolean isFocused() {
			return MultilineCommandEdit.this.isFocused();
		}
	}
}
