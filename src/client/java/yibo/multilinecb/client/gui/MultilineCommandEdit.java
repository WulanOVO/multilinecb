package yibo.multilinecb.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;

import java.util.ArrayList;
import java.util.Arrays;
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
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringUtil;
import net.minecraft.util.Util;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

//? if >=26.4 {
import net.minecraft.client.gui.GuiPipeline;
//?} else {
/*import net.minecraft.client.renderer.RenderPipelines;
*///?}

/**
 * Command block input area where every physical line is an independent command.
 * Syntax highlighting and completion are provided by one {@link LineCommandSuggestions}
 * instance per line; only the line holding the caret shows its completion popup.
 */
public class MultilineCommandEdit extends AbstractTextAreaWidget {
    private static final int LINE_HEIGHT = 9;
    private static final AbstractScrollArea.ScrollbarSettings SCROLLBAR_SETTINGS = AbstractScrollArea.defaultSettings(
        LINE_HEIGHT);
    private static final int CURSOR_COLOR = -3092272;
    private static final int TEXT_COLOR = -2039584;
    private static final int MAX_LENGTH = 32500;

    private final Font font;
    private final Screen screen;
    private final History history;
    private boolean suppressHistory = true;
    private final List<String> lines = new ArrayList<>();
    private final List<LineEntry> entries = new ArrayList<>();
    private final List<ContinuationGroup> groups = new ArrayList<>();
    private int[] groupOfLine = new int[0];
    private int cursorLine;
    private int cursorCol;
    private int horizontalScroll;
    private boolean draggingScrollbar;
    private int selectLine = -1;
    private int selectCol;
    private long focusedTime = Util.getMillis();

    private record SelectionRange(int firstLine, int firstCol, int lastLine, int lastCol) {
    }

    /** Text snapshots shared with the screen so resizing does not discard undo history. */
    public static final class History {
        private static final int LIMIT = 100;

        public record Snapshot(String text, int line, int col) {
        }

        private final List<Snapshot> snapshots = new ArrayList<>();
        private int index;

        public History(final String text, final int line, final int col) {
            this.snapshots.add(new Snapshot(text, line, col));
        }

        public Snapshot current() {
            return this.snapshots.get(this.index);
        }

        public boolean isPristine() {
            return this.snapshots.size() == 1 && this.index == 0;
        }

        public void replaceCurrent(final Snapshot snapshot) {
            if (this.isPristine()) {
                this.snapshots.set(0, snapshot);
            }
        }

        public void commit(final Snapshot snapshot) {
            if (snapshot.text().equals(this.current().text())) {
                return;
            }
            while (this.snapshots.size() - 1 > this.index) {
                this.snapshots.removeLast();
            }
            this.snapshots.add(snapshot);
            if (this.snapshots.size() > LIMIT) {
                this.snapshots.removeFirst();
            }
            this.index = this.snapshots.size() - 1;
        }

        public @Nullable Snapshot undo() {
            return this.index > 0 ? this.snapshots.get(--this.index) : null;
        }

        public @Nullable Snapshot redo() {
            return this.index + 1 < this.snapshots.size() ? this.snapshots.get(++this.index) : null;
        }
    }

    /** Physical lines joined by trailing backslashes, parsed as the single command the data pack will run. */
    private record ContinuationGroup(
        int first, int last, String text, int[] logicalStart, int[] trimmedLeading,
        int[] trimmedTrailing, @Nullable ParseResults<?> parse,
        boolean comment
    ) {
        private int logicalPosition(final int relativeLine, final int col, final int lineLength) {
            int start = this.logicalStart[relativeLine];
            int end =
                relativeLine + 1 < this.logicalStart.length ? this.logicalStart[relativeLine + 1] : this.text.length();
            int from = this.trimmedLeading[relativeLine];
            int to = Math.max(from, lineLength - this.trimmedTrailing[relativeLine]);
            return Math.clamp(start + Math.clamp(col - from, 0, to - from), start, end);
        }

        /** Returns {@code {relative line, column}} for a position in the joined command. */
        private int[] physicalPosition(final int logicalIndex) {
            int index = Math.clamp(logicalIndex, 0, this.text.length());
            for (int i = 0; i < this.logicalStart.length; i++) {
                int end = i + 1 < this.logicalStart.length ? this.logicalStart[i + 1] : this.text.length();
                if (index < end || i == this.logicalStart.length - 1) {
                    return new int[]{i, this.trimmedLeading[i] + index - this.logicalStart[i]};
                }
            }
            return new int[]{0, 0};
        }

        /** True when a continuation boundary cuts through the command word under the caret. */
        private boolean splitsToken(final int relativeLine, final int logicalCursor) {
            int floor = this.logicalStart[relativeLine];
            int start = logicalCursor;
            while (start > floor && !Character.isWhitespace(this.text.charAt(start - 1))) {
                start--;
            }
            int end = logicalCursor;
            while (end < this.text.length() && !Character.isWhitespace(this.text.charAt(end))) {
                end++;
            }
            for (int i = relativeLine + 1; i < this.logicalStart.length; i++) {
                int boundary = this.logicalStart[i];
                if (boundary <= start || boundary >= end || boundary == 0 || boundary == this.text.length()) {
                    continue;
                }
                if (!Character.isWhitespace(this.text.charAt(boundary - 1)) && !Character.isWhitespace(
                    this.text.charAt(boundary))) {
                    return true;
                }
            }
            return false;
        }
    }

    public MultilineCommandEdit(
        final Screen screen, final Font font,
        final int x, final int y, final int width, final int height,
        final History history
    ) {
        super(x, y, width, height, Component.translatable("advMode.command"), SCROLLBAR_SETTINGS, true, true);
        this.font = font;
        this.screen = screen;
        this.history = history;
        this.lines.add("");
        this.rebuildEntries();
        this.updateAll();
        this.suppressHistory = false;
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
        this.lines.addAll(Arrays.asList(text.split("\n", -1)));

        this.cursorLine = this.lines.size() - 1;
        this.cursorCol = this.lines.get(this.cursorLine).length();
        this.clearSelection();
        this.rebuildEntries();
        this.suppressHistory = true;
        try {
            this.updateAll();
        } finally {
            this.suppressHistory = false;
        }
        this.history.replaceCurrent(new History.Snapshot(this.getValue(), this.cursorLine, this.cursorCol));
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
        int caretTop = (int) (this.getInnerTop() + this.cursorLine * LINE_HEIGHT - this.scrollAmount());
        int caretBottom = caretTop + LINE_HEIGHT;
        LineCommandSuggestions active = this.activeSuggestions();
        int popupHeight = active.getPopupHeight();
        if (popupHeight == 0) {
            popupHeight = active.getUsageHeight();
        }
        boolean flip = caretBottom + 1 + popupHeight > this.screen.height - 4;
        if (flip && caretTop - 1 - popupHeight < 4) {
            flip = false;
        }
        active.setFlipped(flip);
        active.setCaretBounds(caretTop, caretBottom);
        active.refreshSuggestionX();
    }

    private boolean lineVisible(final int line) {
        int top = this.getInnerTop() + line * LINE_HEIGHT - (int) this.scrollAmount();
        return top + LINE_HEIGHT > this.getY() && top < this.getY() + this.height;
    }

    /** Refreshes parsing, completions and caret visibility. Called after every text/caret change. */
    public void updateAll() {
        if (!this.suppressHistory) {
            String text = this.getValue();
            if (!text.equals(this.history.current().text())) {
                this.history.commit(new History.Snapshot(text, this.cursorLine, this.cursorCol));
            }
        }
        this.rebuildGroups();
        while (this.entries.size() < this.lines.size()) {
            this.entries.add(new LineEntry(this.entries.size()));
        }

        while (this.entries.size() > this.lines.size()) {
            this.entries.removeLast();
        }

        for (int i = 0; i < this.entries.size(); i++) {
            LineEntry entry = this.entries.get(i);
            entry.group = this.groups.get(this.groupOfLine[i]);
            int relative = i - entry.group.first;
            int col = i == this.cursorLine ? this.cursorCol : this.lines.get(i).length();
            int logicalCursor = entry.group.logicalPosition(relative, col, this.lines.get(i).length());
            entry.suggestions.setComment(entry.group.comment);
            if (entry.group.comment) {
                entry.suggestion = null;
            }
            entry.suggestions.setAllowSuggestions(!entry.group.comment && (
                entry.group.first == entry.group.last || !entry.group.splitsToken(relative, logicalCursor)
            ));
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

    private void rebuildGroups() {
        this.groups.clear();
        this.groupOfLine = new int[this.lines.size()];
        int line = 0;
        while (line < this.lines.size()) {
            int first = line;
            StringBuilder command = new StringBuilder();
            List<Integer> starts = new ArrayList<>();
            List<Integer> leading = new ArrayList<>();
            List<Integer> trailing = new ArrayList<>();
            while (line < this.lines.size()) {
                String text = this.lines.get(line);
                int lead = leadingSpaces(text);
                int end = text.length() - trailingSpaces(text);
                if (end < lead) {
                    lead = 0;
                    end = 0;
                }
                String trimmed = text.substring(lead, end);
                boolean continues = trimmed.endsWith("\\") && line + 1 < this.lines.size();
                starts.add(command.length());
                leading.add(lead);
                trailing.add(text.length() - end + (continues ? 1 : 0));
                command.append(trimmed, 0, trimmed.length() - (continues ? 1 : 0));
                line++;
                if (!continues) {
                    break;
                }
            }

            int last = line - 1;
            boolean comment = !command.isEmpty() && command.charAt(0) == '#';
            ParseResults<?> parse = null;
            if (!comment && last > first && Minecraft.getInstance().player != null) {
                try {
                    //? if >=26.4 {
                    parse = Minecraft.getInstance().player.connection.commandSuggestions().parse(
                        new StringReader(command.toString()),
                        Minecraft.getInstance().player.connection.getSuggestionsProvider()
                    ).parseResults();
                    //?} else {
                    /*parse = Minecraft.getInstance().player.connection.getCommands().parse(
                        new StringReader(command.toString()),
                        Minecraft.getInstance().player.connection.getSuggestionsProvider()
                    );
                    *///?}
                } catch (RuntimeException _) {
                }
            }

            ContinuationGroup group = new ContinuationGroup(
                first, last, command.toString(), toIntArray(starts), toIntArray(leading), toIntArray(trailing), parse,
                comment
            );
            int groupIndex = this.groups.size();
            this.groups.add(group);
            for (int i = first; i <= last; i++) {
                this.groupOfLine[i] = groupIndex;
            }
        }
    }

    private static int[] toIntArray(final List<Integer> values) {
        int[] result = new int[values.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.get(i);
        }
        return result;
    }

    private static int leadingSpaces(final String text) {
        int count = 0;
        while (count < text.length() && text.charAt(count) <= ' ') {
            count++;
        }
        return count;
    }

    private static int trailingSpaces(final String text) {
        int count = 0;
        while (count < text.length() && text.charAt(text.length() - 1 - count) <= ' ') {
            count++;
        }
        return count;
    }

    /** Writes a completion back into the group, anchoring the edit to the caret's physical line. */
    private void applyLogicalValue(final ContinuationGroup group, final String value) {
        int count = group.last - group.first + 1;
        int oldLength = group.text.length();
        int delta = value.length() - oldLength;
        int relative = this.cursorLine - group.first;
        int lineLength = this.lines.get(this.cursorLine).length();
        int logicalCursor = group.logicalPosition(relative, this.cursorCol, lineLength);
        if (relative < count - 1) {
            int limit = Math.max(group.trimmedLeading[relative], lineLength - group.trimmedTrailing[relative]);
            if (this.cursorCol > limit) {
                relative++;
            }
        }
        int anchor = group.logicalStart[relative];
        for (int i = 0; i < count; i++) {
            int start = group.logicalStart[i];
            int end = i + 1 < count ? group.logicalStart[i + 1] : oldLength;
            int newStart = Math.clamp(start + (start > anchor ? delta : 0), 0, value.length());
            boolean shiftEnd = end > anchor || (i == count - 1 && logicalCursor == oldLength);
            int newEnd = Math.clamp(end + (shiftEnd ? delta : 0), newStart, value.length());
            String line = this.lines.get(group.first + i);
            String leading = line.substring(0, Math.min(group.trimmedLeading[i], line.length()));
            this.lines.set(group.first + i, leading + value.substring(newStart, newEnd) + (i < count - 1 ? "\\" : ""));
        }
        this.clearSelection();
        this.updateAll();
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
        int caretCol = Math.clamp(this.cursorCol, 0, this.lines.get(this.cursorLine).length());
        int caretOffset = this.font.width(this.lines.get(this.cursorLine).substring(0, caretCol));
        if (caretCol > 0 && caretCol == this.lines.get(this.cursorLine).length()) {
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

    private boolean suggestionVisible(final LineEntry entry) {
        ContinuationGroup group = entry.group;
        if (group == null || group.first == group.last) {
            return this.cursorCol == this.lines.get(this.cursorLine).length();
        }
        int cursor = group.logicalPosition(
            this.cursorLine - group.first, this.cursorCol, this.lines.get(this.cursorLine).length());
        return cursor >= group.text.length();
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
        this.horizontalScroll = Math.clamp(scroll, 0, this.maxHorizontalScroll());
        if (!this.entries.isEmpty()) {
            this.activeSuggestions().refreshSuggestionX();
        }
    }

    private int textLeft() {
        return this.getInnerLeft() - this.horizontalScroll;
    }

    private int horizontalThumbWidth() {
        return Math.clamp(
            (int) ((float) (this.width * this.width) / this.contentWidth()),
            SCROLLBAR_SETTINGS.scrollbarMinHeight(),
            Math.max(this.width - 8, SCROLLBAR_SETTINGS.scrollbarMinHeight())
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
        int startLine = Math.clamp(this.selectLine, 0, this.lines.size() - 1);
        int endLine = Math.clamp(this.cursorLine, 0, this.lines.size() - 1);
        int startCol = Math.clamp(this.selectCol, 0, this.lines.get(startLine).length());
        int endCol = Math.clamp(this.cursorCol, 0, this.lines.get(endLine).length());
        boolean forward = startLine < endLine || (startLine == endLine && startCol <= endCol);
        return forward
            ? new SelectionRange(startLine, startCol, endLine, endCol)
            : new SelectionRange(endLine, endCol, startLine, startCol);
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
        int available = MAX_LENGTH - this.getValue().length() + this.selectedText().length();
        if (available <= 0) {
            return;
        }
        if (available < text.length()) {
            int cut = available;
            if (Character.isHighSurrogate(text.charAt(cut - 1))) {
                cut--;
            }
            if (cut == 0) {
                return;
            }
            text = text.substring(0, cut);
        }
        this.deleteSelection();
        String[] parts = text.split("\n", -1);
        for (int i = 0; i < parts.length; i++) {
            String line = this.lines.get(this.cursorLine);
            this.lines.set(
                this.cursorLine, line.substring(0, this.cursorCol) + parts[i] + line.substring(this.cursorCol));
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
        this.clearSelection();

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
        this.clearSelection();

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

        int target = Math.clamp(this.cursorLine + delta, 0, this.lines.size() - 1);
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
    public boolean keyPressed(final @NonNull KeyEvent event) {
        if (this.handleHistoryKey(event)) {
            return true;
        }
        int key = event.input();
        if (event.isConfirmation()) {
            this.insertText("\n");
            return true;
        }

        switch (key) {
            case InputConstants.KEY_BACKSPACE:
                this.backspace();
                break;
            case InputConstants.KEY_DELETE:
                this.deleteForward();
                break;
            case InputConstants.KEY_HOME:
                this.cursorCol = 0;
                this.clearSelection();
                break;
            case InputConstants.KEY_END:
                this.cursorCol = this.lines.get(this.cursorLine).length();
                this.clearSelection();
                break;
            case InputConstants.KEY_RIGHT:
                this.moveHorizontal(1, event.hasShiftDown());
                break;
            case InputConstants.KEY_LEFT:
                this.moveHorizontal(-1, event.hasShiftDown());
                break;
            case InputConstants.KEY_DOWN:
                this.moveVertical(1, event.hasShiftDown());
                break;
            case InputConstants.KEY_UP:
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

    private boolean handleHistoryKey(final KeyEvent event) {
        int key = event.input();
        if (!event.hasControlDownWithQuirk() || event.hasAltDown()) {
            return false;
        }
        if (key == InputConstants.KEY_Z && !event.hasShiftDown()) {
            return this.restoreSnapshot(this.history.undo());
        }
        if (key == InputConstants.KEY_Y || (key == InputConstants.KEY_Z && event.hasShiftDown())) {
            return this.restoreSnapshot(this.history.redo());
        }
        return false;
    }

    private boolean restoreSnapshot(final History.Snapshot snapshot) {
        if (snapshot == null) {
            return true;
        }
        this.suppressHistory = true;
        try {
            this.setValue(snapshot.text());
        } finally {
            this.suppressHistory = false;
        }
        this.cursorLine = Math.clamp(snapshot.line(), 0, this.lines.size() - 1);
        this.cursorCol = Math.clamp(snapshot.col(), 0, this.lines.get(this.cursorLine).length());
        this.clearSelection();
        this.activeSuggestions().hide();
        this.updateAll();
        return true;
    }

    @Override
    public boolean charTyped(final @NonNull CharacterEvent event) {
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
            this.setHorizontalScroll(this.horizontalScroll - (int) (scrollX * LINE_HEIGHT));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean updateScrolling(final MouseButtonEvent event) {
        this.draggingScrollbar = this.isValidClickButton(event.buttonInfo()) && this.isOverHorizontalScrollbar(
            event.x(), event.y());
        return super.updateScrolling(event) || this.draggingScrollbar;
    }

    @Override
    public void onClick(final @NonNull MouseButtonEvent event, final boolean doubleClick) {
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
    protected void onDrag(final @NonNull MouseButtonEvent event, final double dx, final double dy) {
        if (this.draggingScrollbar) {
            if (event.x() < this.getX()) {
                this.setHorizontalScroll(0);
            } else if (event.x() > this.getRight()) {
                this.setHorizontalScroll(this.maxHorizontalScroll());
            } else {
                double max = Math.max(1, this.maxHorizontalScroll());
                double dragScale = Math.max(1.0, max / (this.width - this.horizontalThumbWidth()));
                this.setHorizontalScroll((int) (this.horizontalScroll + dx * dragScale));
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
    public void onRelease(final @NonNull MouseButtonEvent event) {
        this.draggingScrollbar = false;
        super.onRelease(event);
    }

    private void seekCursorScreen(final double x, final double y) {
        double localX = x - this.getX() - this.innerPadding() + this.horizontalScroll;
        double localY = y - this.getY() - this.innerPadding() + this.scrollAmount();
        this.cursorLine = Math.clamp((int) (localY / LINE_HEIGHT), 0, this.lines.size() - 1);
        this.cursorCol = this.font.plainSubstrByWidth(this.lines.get(this.cursorLine), Math.max(0, (int) localX))
            .length();
    }

    @Override
    public void setFocused(final boolean focused) {
        super.setFocused(focused);
        if (focused) {
            this.focusedTime = Util.getMillis();
        }
        Minecraft.getInstance().onTextInputFocusChange(this, focused);
    }

    //? if >=26.3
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
        output.add(
            NarratedElementType.TITLE,
            Component.translatable("gui.narrate.editBox", this.getMessage(), this.getValue())
        );
    }

    // -------------------------------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------------------------------

    /** Drawn by the screen after every widget so the popup is never covered by other controls. */
    public void renderOverlay(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
        if (this.visible) {
            //? if >=26.4 {
            this.activeSuggestions().extractRenderState(graphics);
            //?} else {
            /*this.activeSuggestions().extractRenderState(graphics, mouseX, mouseY);
            *///?}
        }
    }

    //? if >=26.4 {
    @Override
    protected void extractContents(final @NonNull GuiGraphicsExtractor graphics) {
    //?} else {
    /*@Override
    protected void extractContents(
        final @NonNull GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
    *///?}
        int innerLeft = this.getInnerLeft();
        int drawTop = this.getInnerTop();
        int textLeft = this.textLeft();
        int innerWidth = this.innerWidth();
        boolean showCursor = this.isFocused() && TextCursorUtils.isCursorVisible(Util.getMillis() - this.focusedTime);

        String caretLineText = this.lines.get(this.cursorLine);
        int caretCol = Math.clamp(this.cursorCol, 0, caretLineText.length());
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
                String before = line.substring(0, caretCol);
                String after = line.substring(caretCol);
                FormattedCharSequence beforeFormatted = this.format(entry, before, 0);
                FormattedCharSequence afterFormatted = this.format(entry, after, caretCol);
                graphics.text(this.font, beforeFormatted, textLeft, y, TEXT_COLOR, true);
                int lineCursorX = textLeft + this.font.width(beforeFormatted);
                graphics.text(this.font, afterFormatted, lineCursorX, y, TEXT_COLOR, true);
                if (entry.suggestion != null && this.suggestionVisible(entry)) {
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
            int imeX = Math.clamp(caretX, innerLeft, innerLeft + innerWidth - 1);
            Minecraft.getInstance().textInputManager().setTextInputArea(
                imeX, caretY, imeX + 1, caretY + LINE_HEIGHT + 1);
        }
    }

    //? if >=26.4 {
    @Override
    protected void extractScrollbar(final @NonNull GuiGraphicsExtractor graphics) {
        super.extractScrollbar(graphics);
        int maxScroll = this.maxHorizontalScroll();
        if (maxScroll == 0) {
            return;
        }

        int barY = this.horizontalBarY();
        int barHeight = this.scrollbarWidth();
        int thumbWidth = this.horizontalThumbWidth();
        int thumbX = this.getX() + (int) (this.horizontalScroll * (this.width - thumbWidth) / (double) maxScroll);
        graphics.blitSprite(
            GuiPipeline.TEXTURED, SCROLLBAR_SETTINGS.backgroundSprite(), this.getX(), barY, this.width,
            barHeight
        );
        graphics.blitSprite(
            GuiPipeline.TEXTURED, SCROLLBAR_SETTINGS.scrollerSprite(), thumbX, barY, thumbWidth, barHeight);
        if (this.isOverHorizontalScrollbar(graphics.mouseX(), graphics.mouseY())) {
            graphics.requestCursor(this.draggingScrollbar ? CursorTypes.RESIZE_EW : CursorTypes.POINTING_HAND);
        }
    }
    //?} else {
    /*@Override
    protected void extractScrollbar(final @NonNull GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
        super.extractScrollbar(graphics, mouseX, mouseY);
        int maxScroll = this.maxHorizontalScroll();
        if (maxScroll == 0) {
            return;
        }

        int barY = this.horizontalBarY();
        int barHeight = this.scrollbarWidth();
        int thumbWidth = this.horizontalThumbWidth();
        int thumbX = this.getX() + (int) (this.horizontalScroll * (this.width - thumbWidth) / (double) maxScroll);
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED, SCROLLBAR_SETTINGS.backgroundSprite(), this.getX(), barY, this.width,
            barHeight
        );
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED, SCROLLBAR_SETTINGS.scrollerSprite(), thumbX, barY, thumbWidth, barHeight);
        if (this.isOverHorizontalScrollbar(mouseX, mouseY)) {
            graphics.requestCursor(this.draggingScrollbar ? CursorTypes.RESIZE_EW : CursorTypes.POINTING_HAND);
        }
    }
    *///?}

    private FormattedCharSequence format(final LineEntry entry, final String text, final int offset) {
        ContinuationGroup group = entry.group;
        if (group != null && group.comment) {
            return FormattedCharSequence.forward(text, LineCommandSuggestions.COMMENT_STYLE);
        }
        if (group == null || group.first == group.last || group.parse == null) {
            FormattedCharSequence formatted = entry.suggestions.formatChat(text, offset);
            return formatted == null ? FormattedCharSequence.forward(
                text, LineCommandSuggestions.LITERAL_STYLE) : formatted;
        }

        int local = entry.index - group.first;
        String line = this.lines.get(entry.index);
        int from = Math.max(offset, group.trimmedLeading[local]);
        int to = Math.min(offset + text.length(), line.length() - group.trimmedTrailing[local]);
        if (to < from) {
            return FormattedCharSequence.forward(text, LineCommandSuggestions.LITERAL_STYLE);
        }

        List<FormattedCharSequence> parts = new ArrayList<>();
        if (from > offset) {
            parts.add(
                FormattedCharSequence.forward(text.substring(0, from - offset), LineCommandSuggestions.LITERAL_STYLE));
        }
        if (to > from) {
            int parseOffset = group.logicalStart[local] + from - group.trimmedLeading[local];
            String middle = text.substring(from - offset, to - offset);
            parts.add(entry.suggestions.formatWithParse(group.parse, middle, 0, parseOffset));
        }
        if (to < offset + text.length()) {
            parts.add(FormattedCharSequence.forward(text.substring(to - offset), LineCommandSuggestions.LITERAL_STYLE));
        }
        return FormattedCharSequence.composite(parts);
    }

    // -------------------------------------------------------------------------------------------------
    // CommandInput implementation for one logical line
    // -------------------------------------------------------------------------------------------------

    private final class LineEntry implements CommandInput {
        private final int index;
        private final LineCommandSuggestions suggestions;
        private ContinuationGroup group;
        private @Nullable String suggestion;

        private LineEntry(final int index) {
            this.index = index;
            this.suggestions = new LineCommandSuggestions(
                Minecraft.getInstance(),
                screen,
                this,
                font,
                true,
                true,
                0,
                7,
                false,
                0xE61C1C1C
            );
            this.suggestions.setAllowSuggestions(true);
        }

        private boolean continued() {
            return this.group != null && this.group.first != this.group.last;
        }

        @Override
        public String getValue() {
            return this.continued() ? this.group.text : lines.get(this.index);
        }

        @Override
        public int getCursorPosition() {
            if (this.continued()) {
                return this.index == cursorLine
                    ? this.group.logicalPosition(
                    this.index - this.group.first, cursorCol, lines.get(this.index).length())
                    : this.group.text.length();
            }
            return this.index == cursorLine ? cursorCol : this.getValue().length();
        }

        @Override
        public int getScreenX(final int charIndex) {
            if (this.continued()) {
                int[] pos = this.group.physicalPosition(charIndex);
                String line = lines.get(this.group.first + pos[0]);
                int col = Math.clamp(pos[1], 0, line.length());
                return textLeft() + font.width(line.substring(0, col));
            }
            String line = this.getValue();
            int clamped = Math.clamp(charIndex, 0, line.length());
            return textLeft() + font.width(line.substring(0, clamped));
        }

        @Override
        public int getViewportLeft() {
            return getInnerLeft();
        }

        @Override
        public int getInnerWidth() {
            return width - totalInnerPadding();
        }

        @Override
        public void setSuggestion(final @Nullable String suggestion) {
            this.suggestion = suggestion;
            if (suggestion != null && this.index == cursorLine) {
                scrollCaretIntoView();
            }
        }

        @Override
        public boolean isBordered() {
            return true;
        }

        @Override
        public void setValue(final String value) {
            if (this.continued()) {
                applyLogicalValue(this.group, value);
                return;
            }
            lines.set(this.index, value);
            cursorLine = this.index;
            cursorCol = value.length();
            clearSelection();
            updateAll();
        }

        @Override
        public void setCursorPosition(final int position) {
            if (this.continued()) {
                int[] pos = this.group.physicalPosition(position);
                cursorLine = this.group.first + pos[0];
                cursorCol = Math.clamp(pos[1], 0, lines.get(cursorLine).length());
                clearSelection();
                updateAll();
                return;
            }
            cursorLine = this.index;
            cursorCol = Math.clamp(position, 0, this.getValue().length());
            clearSelection();
            updateAll();
        }

        @Override
        public void setHighlightPos(final int position) {
            if (this.continued()) {
                int[] pos = this.group.physicalPosition(position);
                cursorLine = this.group.first + pos[0];
                cursorCol = Math.clamp(pos[1], 0, lines.get(cursorLine).length());
                return;
            }
            cursorLine = this.index;
            cursorCol = Math.clamp(position, 0, this.getValue().length());
        }

        @Override
        public boolean isFocused() {
            return MultilineCommandEdit.this.isFocused();
        }
    }
}
