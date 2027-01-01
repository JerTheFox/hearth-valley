package me.bytefox.hearthvalley.admin;

import java.util.List;
import java.util.stream.Stream;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /hearthvalley}: for those who run a server or put a modpack together, to look at the colony's social life, set
 * it by hand and mend what is stuck. Permission level 2 and up: creative in single player with cheats, an operator on a
 * server. Replies are in English. A new command gets its line in {@link Help}.
 */
@EventBusSubscriber(modid = HearthValley.MODID)
public final class AdminCommands {
    public static final String NAME = "hearthvalley";

    private AdminCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher(), Systems.of(HearthValley.running()));
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Systems systems) {
        dispatcher.register(root(NAME, systems).executes(Help::show).then(Commands.literal("help").executes(Help::show)));
    }

    /** The commands under this name, but for the help. */
    public static LiteralArgumentBuilder<CommandSourceStack> root(String name, Systems systems) {
        var root = Commands.literal(name).requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));
        var parts = systems.parts();
        Stream.of(ColonistCommands.all(systems), VillageCommands.all(parts), CalendarCommands.all(parts), ChronicleCommands.all(parts),
                List.of(RequestCommands.make(parts.requests)), PlayerCommands.all(parts)).flatMap(List::stream).forEach(root::then);
        return root.then(Commands.literal("reload").executes(context -> {
            systems.reload().run();
            return CommandKit.announce(context, "Content files read again from config/hearthvalley/content");
        }));
    }
}
