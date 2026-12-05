package yibo.multilinecb.client.gui;

import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Mirrors NBT Autocomplete's suggestion decorations into the multiline editor.
 * NBTAC is an optional runtime dependency, so every access goes through reflection.
 */
final class NbtacCompat {
    static final Meta EMPTY = new Meta();

    private static final @Nullable Field dataMap;
    private static final @Nullable Field hasCustom;
    private static final @Nullable Field subtext;
    private static final @Nullable Field priority;
    private static final @Nullable Class<?> config;

    static {
        Field dataMapField;
        Field hasCustomField;
        Field subtextField;
        Field priorityField;
        Class<?> configClass = null;
        try {
            Class<?> manager = Class.forName("net.mt1006.nbtac.autocomplete.SuggestionManager");
            dataMapField = manager.getField("dataMap");
            hasCustomField = manager.getField("hasCustomSuggestions");
            Class<?> data = Class.forName("net.mt1006.nbtac.autocomplete.suggestions.CustomSuggestion$Data");
            subtextField = data.getField("subtext");
            priorityField = data.getField("priority");
            configClass = Class.forName("net.mt1006.nbtac.config.ModConfig");
        } catch (Throwable ignored) {
            dataMapField = null;
            hasCustomField = null;
            subtextField = null;
            priorityField = null;
        }
        dataMap = dataMapField;
        hasCustom = hasCustomField;
        subtext = subtextField;
        priority = priorityField;
        config = configClass;
    }

    private NbtacCompat() {
    }

    static boolean active() {
        return config != null && dataMap != null && subtext != null && priority != null;
    }

    /** Copies NBTAC's per-suggestion metadata before another editor line can clear it. */
    static Meta capture(final Suggestions suggestions) {
        if (!active()) {
            return EMPTY;
        }
        try {
            Meta meta = new Meta();
            Map<?, ?> source = (Map<?, ?>) dataMap.get(null);
            if (source != null) {
                for (Suggestion suggestion : suggestions.getList()) {
                    Object data = source.get(suggestion);
                    if (data != null) {
                        meta.data.put(suggestion, data);
                    }
                }
            }
            meta.custom = (hasCustom != null && hasCustom.getBoolean(null)) || !meta.data.isEmpty();
            return meta;
        } catch (Throwable ignored) {
            return EMPTY;
        }
    }

    static @Nullable String subtext(final Meta meta, final Suggestion suggestion) {
        if (!active()) {
            return null;
        }
        Object data = meta.data.get(suggestion);
        if (data == null) {
            return null;
        }
        try {
            return (String) subtext.get(data);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean allHaveSubtext(final Meta meta, final List<Suggestion> suggestions) {
        if (!active() || !meta.custom || !option("showTagHints", false)) {
            return false;
        }
        for (Suggestion suggestion : suggestions) {
            if (subtext(meta, suggestion) == null) {
                return false;
            }
        }
        return !suggestions.isEmpty();
    }

    /** Applies NBTAC's priority ordering, matching its SuggestionsListMixin. */
    static List<Suggestion> sort(final Meta meta, final List<Suggestion> input) {
        if (!active() || !meta.custom || !option("customSorting", false)) {
            return input;
        }

        boolean recommendedFirst = option("recommendedAtTheTop", true);
        String placing = enumOption("placingOfIrrelevant", "NORMAL");
        boolean irrelevantToBottom = !"NORMAL".equals(placing);
        boolean hideIrrelevant = "HIDDEN".equals(placing);

        int highest = 0;
        if (!recommendedFirst) {
            for (Object data : meta.data.values()) {
                int value = priority(data);
                if (value > highest && value < 100) {
                    highest = value;
                }
            }
        }
        final int highestNotRecommended = highest;

        List<Suggestion> result = new ArrayList<>();
        for (Suggestion suggestion : input) {
            if (priority(meta, suggestion) < 0 && hideIrrelevant) {
                continue;
            }
            result.add(suggestion);
        }
        result.sort(Comparator.comparingInt(
            (Suggestion suggestion) -> -order(meta, suggestion, recommendedFirst, irrelevantToBottom, highestNotRecommended)));
        return result;
    }

    static int adjustColor(final Meta meta, final Suggestion suggestion, final int color) {
        if (!active() || !meta.custom || !option("grayOutIrrelevant", false)) {
            return color;
        }
        if (priority(meta, suggestion) >= 0) {
            return color;
        }
        return switch (color) {
            case 0xFFAAAAAA -> 0xFF555555;
            case 0xFFFFFF00 -> 0xFF888800;
            default -> color;
        };
    }

    private static int order(
        final Meta meta, final Suggestion suggestion, final boolean recommendedFirst,
        final boolean irrelevantToBottom, final int highestNotRecommended
    ) {
        Object data = meta.data.get(suggestion);
        if (data == null) {
            return 9999;
        }
        int value = priority(data);
        if (value >= 100) {
            return recommendedFirst ? value : highestNotRecommended;
        }
        if (value >= 0) {
            return value;
        }
        return irrelevantToBottom ? value : 0;
    }

    private static int priority(final Meta meta, final Suggestion suggestion) {
        Object data = meta.data.get(suggestion);
        return data == null ? 9999 : priority(data);
    }

    private static int priority(final Object data) {
        try {
            return priority.getInt(data);
        } catch (Throwable ignored) {
            return 9999;
        }
    }

    private static boolean option(final String name, final boolean fallback) {
        if (config == null) {
            return fallback;
        }
        try {
            Object field = config.getField(name).get(null);
            return (Boolean) field.getClass().getField("val").get(field);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static String enumOption(final String name, final String fallback) {
        if (config == null) {
            return fallback;
        }
        try {
            Object field = config.getField(name).get(null);
            Object value = field.getClass().getField("val").get(field);
            return value == null ? fallback : ((Enum<?>) value).name();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    static final class Meta {
        private final Map<Suggestion, Object> data = new IdentityHashMap<>();
        private boolean custom;
    }
}
