package me.bytefox.hearthvalley.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import me.bytefox.hearthvalley.admin.AdminCommands;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.EventBusSubscriber;
import org.junit.jupiter.api.Test;

/** The public jar has no {@code debug} package, so the rest of the mod may not need it. */
class DebugApartTest {
    @Test
    void nothingElseNamesThePackage() throws IOException {
        Path code = Path.of(System.getProperty("hearthvalley.source"), "java");
        try (var files = Files.walk(code)) {
            List<String> naming = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !file.getParent().endsWith("debug"))
                    .filter(file -> read(file).contains("hearthvalley.debug"))
                    .map(Path::toString).toList();
            assertEquals(List.of(), naming);
        }
    }

    /** Those who run a server aren't debugging: neither the replies nor the code of their commands say so. */
    @Test
    void theAdminCommandsDontSpeakOfDebugging() throws IOException {
        Path admin = Path.of(System.getProperty("hearthvalley.source"), "java/me/bytefox/hearthvalley/admin");
        try (var files = Files.walk(admin)) {
            List<Path> code = files.filter(Files::isRegularFile).toList();
            assertTrue(code.size() > 5, code.toString());
            assertEquals(List.of(), code.stream().filter(file -> read(file).toLowerCase(Locale.ROOT).contains("debug")).toList());
        }
    }

    /** The game finds them by the annotation and hears them out on its bus; or the own build would lose its commands too. */
    @Test
    void theCommandsHookThemselvesUp() {
        IEventBus bus = BusBuilder.builder().build();
        for (Class<?> commands : List.of(AdminCommands.class, DebugCommands.class, HearthCommand.class)) {
            assertTrue(commands.isAnnotationPresent(EventBusSubscriber.class), commands.getName());
            bus.register(commands);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
