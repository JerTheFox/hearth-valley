package me.bytefox.hearthvalley;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import org.junit.platform.launcher.LauncherSessionListener;

/**
 * Gives each test process its own game folder. Gradle runs them all in one, and the loader rewrites its config at every start:
 * a process that reads the file while another writes it doesn't start at all.
 */
public final class OwnGameFolder implements LauncherSessionListener {
    private static final String ARGS = "fml.junit.argsfile";
    /** Held until the process ends, so that nobody else takes the folder. */
    private static FileLock lock;

    /** JUnit makes all listeners before it calls any, so the game, started by another one, always sees the new folder. */
    public OwnGameFolder() throws IOException {
        if (lock != null) return;
        Path folder = null;
        for (int i = 1; lock == null; i++) {
            folder = Files.createDirectories(Path.of("process-" + i));
            FileChannel channel = FileChannel.open(folder.resolve("taken"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            lock = channel.tryLock();
            if (lock == null) channel.close();
        }
        var args = new ArrayList<>(Files.readAllLines(Path.of(System.getProperty(ARGS))));
        args.set(args.indexOf("--gameDir") + 1, folder.toString());
        System.setProperty(ARGS, Files.write(folder.resolve("args.txt"), args).toString());
    }
}
