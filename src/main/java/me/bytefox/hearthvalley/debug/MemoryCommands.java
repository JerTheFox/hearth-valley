package me.bytefox.hearthvalley.debug;

import java.util.Arrays;

import com.minecolonies.api.colony.ICitizenData;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.memory.HelpMemory;
import me.bytefox.hearthvalley.requests.RequestKind;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** {@code /hvdebug memory <colonist> <kind> <count>}: what a colonist remembers of the player's help, set by hand. */
final class MemoryCommands {
    private MemoryCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> make(HelpMemory memory) {
        var who = CommandKit.who();
        Arrays.stream(RequestKind.values()).forEach(kind -> who.then(Commands.literal(kind.id())
                .then(Commands.argument("count", IntegerArgumentType.integer(0, HelpMemory.MOST)).executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    var player = context.getSource().getPlayerOrException().getUUID();
                    memory.set(citizen, player, kind, IntegerArgumentType.getInteger(context, "count"));
                    return CommandKit.reply(context, "%s", memory.describe(citizen, player));
                }))));
        return Commands.literal("memory").then(who);
    }
}
