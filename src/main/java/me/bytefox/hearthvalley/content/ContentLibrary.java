package me.bytefox.hearthvalley.content;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import me.bytefox.hearthvalley.HearthValley;

/**
 * Tables a server may tune, in {@code config/hearthvalley/content/}: laid out from the mod on first start. A file nobody
 * edited follows the mod when it updates: a copy of the default each file was written from is kept in
 * {@code content/.defaults/}.
 */
public final class ContentLibrary {
    private final Path directory;
    private final List<String> names;
    private final Function<String, String> bundled;
    private final List<Runnable> reloaded = new CopyOnWriteArrayList<>();
    private volatile Map<String, String> texts = Map.of();
    /** The server's own files that couldn't be read. */
    private final Set<String> unread = ConcurrentHashMap.newKeySet();

    public ContentLibrary(Path configDirectory, List<String> names, Function<String, String> bundled) {
        this.directory = configDirectory.resolve(HearthValley.MODID).resolve("content");
        this.names = List.copyOf(names);
        this.bundled = bundled;
    }

    public ContentLibrary(Path configDirectory, List<String> names) {
        this(configDirectory, names, ContentLibrary::bundled);
    }

    /** Runs after every reload, to hand the files to whatever reads them. */
    public void onReload(Runnable listener) {
        reloaded.add(listener);
    }

    public void reload() {
        Map<String, String> loaded = new HashMap<>();
        for (String name : names) {
            loaded.put(name, sync(name));
        }
        texts = Map.copyOf(loaded);
        reloaded.forEach(Runnable::run);
    }

    /** A file's text: the server's copy, or the mod's own if it couldn't be read. */
    public String text(String name) {
        String text = texts.get(name);
        return text != null ? text : bundled.apply(name);
    }

    /** Whether the server's copy couldn't be read, and {@link #text} is the mod's own. */
    public boolean unread(String name) {
        return unread.contains(name);
    }

    private String sync(String name) {
        Path file = directory.resolve(name);
        Path original = directory.resolve(".defaults").resolve(name);
        String mine = bundled.apply(name);
        unread.remove(name);
        try {
            Files.createDirectories(original.getParent());
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) {
                Files.writeString(file, mine, StandardCharsets.UTF_8);
                Files.writeString(original, mine, StandardCharsets.UTF_8);
            } else if (!Files.exists(original)) {
                if (mine.equals(Files.readString(file, StandardCharsets.UTF_8))) {
                    Files.writeString(original, mine, StandardCharsets.UTF_8);
                }
            } else if (!mine.equals(Files.readString(original, StandardCharsets.UTF_8))) {
                if (Files.readString(file, StandardCharsets.UTF_8).equals(Files.readString(original, StandardCharsets.UTF_8))) {
                    Files.writeString(file, mine, StandardCharsets.UTF_8);
                    Files.writeString(original, mine, StandardCharsets.UTF_8);
                } else {
                    HearthValley.LOGGER.warn("{} was edited, so the mod's newer default was not applied. "
                            + "Delete the file to get the new default.", file);
                }
            }
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            HearthValley.LOGGER.warn("Could not read {}, using the default: {}", file, e.toString());
            unread.add(name);
            return mine;
        }
    }

    /** A content file bundled in the mod under {@code /defaults/content/}. */
    public static String bundled(String name) {
        try (InputStream in = ContentLibrary.class.getResourceAsStream("/defaults/content/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing bundled file /defaults/content/" + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
