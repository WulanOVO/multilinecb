package yibo.multilinecb.registry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yibo.multilinecb.MultilineCommandBlock;

/**
 * In-memory cache of multi-line command contents, mirrored to a generated data pack.
 * Command blocks only ever store a function reference, so the world data stays vanilla-readable.
 */
public final class MultilineCommandRegistry {
    public static final String FUNCTION_PREFIX = "function __multilinecb__:";
    private static final String NAMESPACE = "__multilinecb__";
    private static final String OUTPUT_METADATA_PREFIX = "# __multilinecb__ output_passthrough: ";
    private static final Logger LOGGER = LoggerFactory.getLogger(MultilineCommandBlock.MOD_ID);

    private static final Map<String, String> CONTENT = new ConcurrentHashMap<>();
    private static final Set<String> PENDING_DELETION = ConcurrentHashMap.newKeySet();
    private static final Set<String> OUTPUT_PASSTHROUGH = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Boolean> ENHANCED_CALL = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private MultilineCommandRegistry() {
    }

    /** Trailing empty lines are layout, not commands. */
    private static String normalize(final String content) {
        String[] lines = content.split("\n", -1);
        int end = lines.length;
        while (end > 1 && lines[end - 1].isEmpty()) {
            end--;
        }
        return String.join("\n", Arrays.asList(lines).subList(0, end));
    }

    /** Whether the text still has multiple commands after trailing empty lines are removed. */
    public static boolean isMultiline(final String content) {
        String[] lines = content.split("\n", -1);
        int end = lines.length;
        while (end > 1 && lines[end - 1].isEmpty()) {
            end--;
        }
        return end > 1;
    }

    /** Unique id used by command blocks, shared by the editor and removal hooks. */
    public static String blockTargetId(final Level level, final BlockPos pos) {
        return level.dimension().identifier().toString().replace(':', '_')
               + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
    }

    /** Minecarts carry a UUID, so their function id is independent of the dimension. */
    public static String minecartTargetId(final UUID uuid) {
        return uuid.toString();
    }

    /** Stores the lines and returns the vanilla-readable function command for the block. */
    public static String register(final String kind, final String targetId, final String content) {
        String key = kind + "/" + targetId;
        CONTENT.put(key, normalize(content));
        PENDING_DELETION.remove(key);
        return FUNCTION_PREFIX + key;
    }

    /** Whether a function already exists for this target, used to distinguish create from update. */
    public static boolean contains(final String kind, final String targetId) {
        return CONTENT.containsKey(kind + "/" + targetId);
    }

    /** Returns the cached contents for a target, used to answer dedicated-server requests. */
    public static String content(final String kind, final String targetId) {
        return CONTENT.get(kind + "/" + targetId);
    }

    /** Hash of the cached content and output mode; -1 means no cached function. */
    public static long stateHash(final String kind, final String targetId) {
        String value = content(kind, targetId);
        return value == null ? -1L : stateHash(value, isOutputPassthrough(kind, targetId));
    }

    /** Hash used by the client to check whether its copy matches the server. */
    public static long stateHash(final String content, final boolean passthrough) {
        long hash = 0xCBF29CE484222325L;
        for (byte b : content.getBytes(StandardCharsets.UTF_8)) {
            hash = (hash ^ (b & 0xFFL)) * 0x100000001B3L;
        }
        if (passthrough) {
            hash = (hash ^ 0x9E3779B97F4A7C15L) * 0x100000001B3L;
        }
        return hash == -1L ? 0L : hash;
    }

    /** Drops a function when its command block or minecart is removed; the file goes on the next save. */
    public static void unregister(final String kind, final String targetId) {
        String key = kind + "/" + targetId;
        CONTENT.remove(key);
        OUTPUT_PASSTHROUGH.remove(key);
        PENDING_DELETION.add(key);
    }

    /** Resolves a stored block command back to the original multi-line text. */
    public static String resolve(final String command) {
        if (!command.startsWith(FUNCTION_PREFIX)) {
            return null;
        }
        return CONTENT.get(command.substring(FUNCTION_PREFIX.length()));
    }

    /** Resolves a function identifier during execution. */
    public static String resolveFunctionId(final String id) {
        String namespacePrefix = NAMESPACE + ":";
        if (!id.startsWith(namespacePrefix)) {
            return null;
        }
        return CONTENT.get(id.substring(namespacePrefix.length()));
    }

    /** Full function id when a stored command is one of our generated function calls. */
    public static String functionId(final String command) {
        String trimmed = command.trim();
        if (!trimmed.startsWith(FUNCTION_PREFIX)) {
            return null;
        }
        String key = trimmed.substring(FUNCTION_PREFIX.length());
        int slash = key.indexOf('/');
        if (slash <= 0 || slash == key.length() - 1 || key.chars().anyMatch(Character::isWhitespace)) {
            return null;
        }
        String kind = key.substring(0, slash);
        if (!kind.equals("block") && !kind.equals("minecart")) {
            return null;
        }
        return NAMESPACE + ":" + key;
    }

    /** Whether a generated function id still has contents in the current cache. */
    public static boolean hasFunction(final String id) {
        String namespacePrefix = NAMESPACE + ":";
        return id.startsWith(namespacePrefix) && CONTENT.containsKey(id.substring(namespacePrefix.length()));
    }

    /** Enables or disables chat output forwarding for one generated function. */
    public static void setOutputPassthrough(final String kind, final String targetId, final boolean enabled) {
        String key = kind + "/" + targetId;
        if (enabled) {
            OUTPUT_PASSTHROUGH.add(key);
        } else {
            OUTPUT_PASSTHROUGH.remove(key);
        }
    }

    public static boolean isOutputPassthrough(final String kind, final String targetId) {
        return OUTPUT_PASSTHROUGH.contains(kind + "/" + targetId);
    }

    public static boolean isOutputPassthroughFunction(final String id) {
        String namespacePrefix = NAMESPACE + ":";
        return id.startsWith(namespacePrefix) && OUTPUT_PASSTHROUGH.contains(id.substring(namespacePrefix.length()));
    }

    /** Marks a function resolution belonging to the current command execution. */
    public static void markEnhancedFunction(final String id) {
        if (isOutputPassthroughFunction(id)) {
            ENHANCED_CALL.set(Boolean.TRUE);
        }
    }

    public static boolean enhancedCallActive() {
        return ENHANCED_CALL.get();
    }

    public static void clearEnhancedCall() {
        ENHANCED_CALL.set(Boolean.FALSE);
    }

    /** Whether any of the functions being executed has enhanced output enabled. */
    public static boolean hasEnhancedFunction(final Collection<?> functions) {
        for (Object function : functions) {
            if (function instanceof net.minecraft.commands.functions.CommandFunction<?> commandFunction
                && isOutputPassthroughFunction(commandFunction.id().toString())) {
                return true;
            }
        }
        return false;
    }

    /** Loads written functions into the cache when a world starts. */
    public static void loadFromPack(final Path datapackDir) {
        PENDING_DELETION.clear();
        OUTPUT_PASSTHROUGH.clear();
        Path functionRoot = datapackDir.resolve(NAMESPACE).resolve("data").resolve(NAMESPACE).resolve("function");
        if (!Files.isDirectory(functionRoot)) {
            return;
        }

        synchronized (CONTENT) {
            CONTENT.clear();
            for (String kind : new String[]{"block", "minecart"}) {
                Path kindDir = functionRoot.resolve(kind);
                if (!Files.isDirectory(kindDir)) {
                    continue;
                }
                try (Stream<Path> files = Files.list(kindDir)) {
                    for (Path file : files.filter(Files::isRegularFile).filter(
                        p -> p.getFileName().toString().endsWith(".mcfunction")).toList()) {
                        String fileName = file.getFileName().toString();
                        String id = fileName.substring(0, fileName.length() - ".mcfunction".length());
                        List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
                        boolean passthrough = false;
                        if (!lines.isEmpty() && lines.getFirst().startsWith(OUTPUT_METADATA_PREFIX)) {
                            passthrough = Boolean.parseBoolean(
                                lines.getFirst().substring(OUTPUT_METADATA_PREFIX.length()).trim());
                            lines.removeFirst();
                        }
                        CONTENT.put(kind + "/" + id, normalize(String.join("\n", lines)));
                        if (passthrough) {
                            OUTPUT_PASSTHROUGH.add(kind + "/" + id);
                        }
                    }
                } catch (IOException e) {
                    LOGGER.warn("Failed to load multiline command functions from {}", kindDir, e);
                }
            }
        }
    }

    /** Writes the cache into the world's __multilinecb__ data pack during a save. */
    public static void writeToPack(final Path datapackDir) {
        synchronized (CONTENT) {
            try {
                Path packRoot = datapackDir.resolve(NAMESPACE);
                Path functionRoot = packRoot.resolve("data").resolve(NAMESPACE).resolve("function");
                Files.createDirectories(functionRoot.resolve("block"));
                Files.createDirectories(functionRoot.resolve("minecart"));

                int packFormat = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA).major();
                String meta = "{\n"
                              + "  \"pack\": {\n"
                              + "    \"description\": \"Multiline Command Block Auto-Generated Data Pack\",\n"
                              + "    \"min_format\": " + packFormat + ",\n"
                              + "    \"max_format\": " + packFormat + "\n"
                              + "  }\n"
                              + "}\n";
                writeAtomic(packRoot.resolve("pack.mcmeta"), meta);

                for (Map.Entry<String, String> entry : CONTENT.entrySet()) {
                    int slash = entry.getKey().indexOf('/');
                    if (slash <= 0) {
                        continue;
                    }
                    String kind = entry.getKey().substring(0, slash);
                    String id = entry.getKey().substring(slash + 1);
                    if (id.isEmpty() || id.contains("/") || id.equals(".") || id.equals("..")) {
                        continue;
                    }
                    String metadata = OUTPUT_METADATA_PREFIX + OUTPUT_PASSTHROUGH.contains(entry.getKey());
                    writeAtomic(
                        functionRoot.resolve(kind).resolve(id + ".mcfunction"), metadata + "\n" + entry.getValue());
                }

                // Only files explicitly marked by unregister() are removed. A failed or
                // empty cache must never wipe the data pack on save.
                for (String key : PENDING_DELETION) {
                    int slash = key.indexOf('/');
                    if (slash <= 0) {
                        continue;
                    }
                    String kind = key.substring(0, slash);
                    String id = key.substring(slash + 1);
                    if (id.isEmpty() || id.contains("/") || id.equals(".") || id.equals("..")) {
                        continue;
                    }
                    Files.deleteIfExists(functionRoot.resolve(kind).resolve(id + ".mcfunction"));
                }
                PENDING_DELETION.clear();
            } catch (IOException e) {
                LOGGER.error("Failed to write the __multilinecb__ data pack", e);
            }
        }
    }

    private static void writeAtomic(final Path target, final String content) throws IOException {
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temporary, content, StandardCharsets.UTF_8);
        try {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
