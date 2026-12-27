package me.bytefox.hearthvalley;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.level.saveddata.SavedData;

/** Every file the mod saves with a world, found among its classes: nobody has to remember to add a new one to a list. */
public final class SavedFiles {
    private SavedFiles() {
    }

    /** Each has a {@code NAME} and a {@code factory()}. */
    public static List<Class<?>> classes() throws Exception {
        Path root = Path.of(HearthValley.class.getResource("HearthValley.class").toURI()).getParent();
        List<Class<?>> found = new ArrayList<>();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(one -> one.toString().endsWith("Data.class")).sorted().toList()) {
                String name = root.relativize(file).toString().replace('\\', '.').replace('/', '.').replaceAll("\\.class$", "");
                Class<?> type = Class.forName(SavedFiles.class.getPackageName() + "." + name, false, SavedFiles.class.getClassLoader());
                if (SavedData.class.isAssignableFrom(type)) {
                    found.add(type);
                }
            }
        }
        return found;
    }

    public static List<String> names() throws Exception {
        List<String> names = new ArrayList<>();
        for (Class<?> type : classes()) {
            names.add((String) type.getField("NAME").get(null));
        }
        return names;
    }
}
