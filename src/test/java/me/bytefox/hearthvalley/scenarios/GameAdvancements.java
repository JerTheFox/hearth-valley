package me.bytefox.hearthvalley.scenarios;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.advancements.Achievement;
import me.bytefox.hearthvalley.advancements.GameAwards;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.GameRules;

/**
 * The game's own advancements on the {@link Stage}: the mod's files read by the game, each player's progress kept by it in
 * a file of their own. What the server would tell everyone in the chat is written down.
 */
final class GameAdvancements {
    ServerAdvancementManager manager = manager();
    /** The advancements the chat told of, as {@code name id}. */
    final List<String> told = new ArrayList<>();
    final GameRules rules = new GameRules();
    private final Stage stage;
    private final Path folder;
    private final PlayerList list = mock(PlayerList.class);
    private final Map<UUID, PlayerAdvancements> kept = new HashMap<>();

    GameAdvancements(Stage stage, Path folder) throws ReflectiveOperationException {
        this.stage = stage;
        this.folder = folder;
        when(stage.server().getAdvancements()).thenReturn(manager);
        when(stage.level().getGameRules()).thenReturn(rules);
        doAnswer(invocation -> {
            var words = (TranslatableContents) invocation.<Component>getArgument(0).getContents();
            var title = java.util.regex.Pattern.compile("advancements\\.hearthvalley\\.(\\w+)\\.title").matcher(words.getArgs()[1].toString());
            return told.add(((Component) words.getArgs()[0]).getString() + (title.find() ? " " + title.group(1) : ""));
        }).when(list).broadcastSystemMessage(any(), anyBoolean());
        stage.awards = new GameAwards();
        joins(stage.player);
    }

    /** The files as the game reads them. */
    static ServerAdvancementManager manager(Achievement... gone) {
        try {
            Map<ResourceLocation, JsonElement> files = new HashMap<>();
            for (Achievement achievement : Achievement.values()) {
                if (List.of(gone).contains(achievement)) {
                    continue;
                }
                try (var in = GameAdvancements.class.getResourceAsStream("/data/hearthvalley/advancement/" + achievement.id() + ".json")) {
                    files.put(achievement.location(), JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
                }
            }
            var manager = new ServerAdvancementManager(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
            var apply = ServerAdvancementManager.class.getDeclaredMethod("apply", Map.class, ResourceManager.class, ProfilerFiller.class);
            apply.setAccessible(true);
            apply.invoke(manager, files, null, null);
            return manager;
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The player comes into the game: their progress is read from their file. */
    void joins(ServerPlayer player) {
        var progress = new PlayerAdvancements(DataFixers.getDataFixer(), list, manager, folder.resolve(player.getUUID() + ".json"), player);
        kept.put(player.getUUID(), progress);
        when(player.getAdvancements()).thenReturn(progress);
    }

    /** The player leaves, or the server stops: the game writes the file. */
    void leaves(ServerPlayer player) {
        kept.get(player.getUUID()).save();
    }

    /** The server stops and starts again with the player in it. */
    void restart(ServerPlayer player) {
        leaves(player);
        stage.achievements.clear();
        joins(player);
    }

    /** The server starts again with a data pack that takes these away. */
    void restartWithout(ServerPlayer player, Achievement... gone) {
        manager = manager(gone);
        when(stage.server().getAdvancements()).thenReturn(manager);
        restart(player);
    }

    /** Another player in the game. */
    ServerPlayer another(String name) throws ReflectiveOperationException {
        ServerPlayer other = mock(ServerPlayer.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        UUID id = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        when(other.getUUID()).thenReturn(id);
        when(other.getGameProfile()).thenReturn(new GameProfile(id, name));
        when(other.getDisplayName()).thenReturn(Component.literal(name));
        var level = stage.level();
        when(other.level()).thenReturn(level);
        when(other.serverLevel()).thenReturn(level);
        Stage.set(other, "server", stage.server());
        joins(other);
        stage.others.add(other);
        return other;
    }

    /** Which the player has, in the order of the list. */
    List<Achievement> of(ServerPlayer player) {
        return java.util.Arrays.stream(Achievement.values()).filter(one -> stage.awards.has(player, one)).toList();
    }

    /** What the player has of one that counts. */
    List<String> toward(ServerPlayer player, Achievement achievement) {
        return achievement.criteria().stream().filter(one -> stage.awards.has(player, new Achievement.Step(achievement, one))).toList();
    }

    AdvancementHolder holder(Achievement achievement) {
        return manager.get(achievement.location());
    }
}
