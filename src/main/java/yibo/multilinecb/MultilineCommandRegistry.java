package yibo.multilinecb;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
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

/**
 * In-memory cache of multi-line command contents, mirrored to a generated data pack.
 * Command blocks only ever store a function reference, so the world data stays vanilla-readable.
 */
public final class MultilineCommandRegistry {
	public static final String FUNCTION_PREFIX = "function __multilinecb__:";
	private static final String NAMESPACE = "__multilinecb__";
	private static final Logger LOGGER = LoggerFactory.getLogger(MultilineCommandBlock.MOD_ID);

	private static final Map<String, String> CONTENT = new ConcurrentHashMap<>();
	private static final Set<String> PENDING_DELETION = ConcurrentHashMap.newKeySet();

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

	/** Drops a function when its command block or minecart is removed; the file goes on the next save. */
	public static void unregister(final String kind, final String targetId) {
		String key = kind + "/" + targetId;
		CONTENT.remove(key);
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

	/** Loads written functions into the cache when a world starts. */
	public static void loadFromPack(final Path datapackDir) {
		PENDING_DELETION.clear();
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
					for (Path file : files.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().endsWith(".mcfunction")).toList()) {
						String fileName = file.getFileName().toString();
						String id = fileName.substring(0, fileName.length() - ".mcfunction".length());
						CONTENT.put(kind + "/" + id, normalize(String.join("\n", Files.readAllLines(file, StandardCharsets.UTF_8))));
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
					+ "    \"description\": \"Multiline Command Block\",\n"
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
					writeAtomic(functionRoot.resolve(kind).resolve(id + ".mcfunction"), entry.getValue());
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
