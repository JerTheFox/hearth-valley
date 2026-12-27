package me.bytefox.hearthvalley.admin;

import java.util.Arrays;
import java.util.List;

import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.advancements.Achievement;
import me.bytefox.hearthvalley.advancements.Achievements;
import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.parts.Parts;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/** What a player has of the mod: the mayor's book and the advancements. */
public final class PlayerCommands {
    private PlayerCommands() {
    }

    static List<LiteralArgumentBuilder<CommandSourceStack>> all(Parts parts) {
        Achievements achievements = parts.advancements.achievements;
        return List.of(CommandKit.forPlayer(Commands.literal("book"), PlayerCommands::book),
                CommandKit.forPlayer(Commands.literal("advancements"), (context, player) -> advancements(context, achievements, player))
                        .then(change("give", achievements, true)).then(change("take", achievements, false)));
    }

    /** A book of the colony the one who types stands in, or else of their own. */
    public static int book(CommandContext<CommandSourceStack> context, ServerPlayer player) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        MayorBookItem.handTo(player, colony);
        return CommandKit.announce(context, player, "a mayor's book of %s handed over", CommandKit.name(context, colony));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String word, Achievements achievements, boolean give) {
        return Commands.literal(word).then(CommandKit.forPlayer(
                CommandKit.word("advancement", () -> Arrays.stream(Achievement.values()).map(Achievement::id).toList()), (context, player) -> {
                    Achievement one = achievement(context);
                    return changed(context, player, one.id(), give, achievements.set(player, one, give));
                }));
    }

    /** The advancement named in the command. */
    public static Achievement achievement(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String id = StringArgumentType.getString(context, "advancement");
        return Arrays.stream(Achievement.values()).filter(one -> one.id().equals(id)).findFirst()
                .orElseThrow(() -> CommandKit.error("No advancement \"" + id + "\""));
    }

    public static int changed(CommandContext<CommandSourceStack> context, ServerPlayer player, String what, boolean give, boolean changed) {
        return changed ? CommandKit.announce(context, player, "%s: %s", what, give ? "given" : "taken")
                : CommandKit.reply(context, player, "%s: nothing to %s", what, give ? "give" : "take");
    }

    public static int advancements(CommandContext<CommandSourceStack> context, Achievements achievements, ServerPlayer player) {
        return CommandKit.reply(context, player, "%s\nOne taken back comes again on login if the world still shows the deed",
                String.join("\n", achievements.state(player)));
    }
}
