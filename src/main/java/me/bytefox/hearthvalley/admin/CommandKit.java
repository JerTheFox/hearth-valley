package me.bytefox.hearthvalley.admin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import me.bytefox.hearthvalley.colony.Colonies;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * What the commands have in common: how a colonist, a colony and a player are named, and how a reply is sent. A command is
 * about one {@link #colony}; its colonists are named by id, full or first name.
 */
public final class CommandKit {
    /** The game sends no text over 64 KB and disconnects the player instead. A letter takes up to three bytes. */
    static final int LONGEST = 20_000;

    /** What a command does about a player. */
    @FunctionalInterface
    interface ForPlayer {
        int run(CommandContext<CommandSourceStack> context, ServerPlayer player) throws CommandSyntaxException;
    }

    private CommandKit() {
    }

    /** The colonies to look in: where the player stands first, then every colony they belong to. */
    public static List<IColony> colonies(ServerPlayer player) {
        IColony here = Colonies.at(player);
        List<IColony> theirs = Colonies.all().stream().filter(colony -> colony != here
                && Colonies.role(player, colony) != Colonies.Role.OTHER).toList();
        return here == null ? theirs : Stream.concat(Stream.of(here), theirs.stream()).toList();
    }

    /** The colony the player stands in, or else their first; a command error if there is none. */
    public static IColony colony(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        List<IColony> colonies = colonies(context.getSource().getPlayerOrException());
        if (colonies.isEmpty()) {
            throw error("You belong to no colony");
        }
        return colonies.getFirst();
    }

    /** The colony's name; with another of the same name to choose from, its number and dimension too. */
    static String name(CommandContext<CommandSourceStack> context, IColony colony) throws CommandSyntaxException {
        return name(colonies(context.getSource().getPlayerOrException()), colony);
    }

    private static String name(List<IColony> colonies, IColony colony) {
        boolean namesake = colonies.stream().anyMatch(other -> other != colony && other.getName().equals(colony.getName()));
        return namesake ? colony.getName() + " (" + colony.getID() + ", " + colony.getDimension().location().getPath() + ")" : colony.getName();
    }

    /** The player's colonies but for the first, by name; "" if there are none. */
    static String others(List<IColony> colonies) {
        return colonies.stream().skip(1).map(colony -> name(colonies, colony)).collect(Collectors.joining(", "));
    }

    /** The colony's people this can mean: whoever has the id, or else everyone of that full or first name. */
    public static List<ICitizenData> matching(IColony colony, String who) {
        String wanted = who.strip().toLowerCase(Locale.ROOT);
        List<ICitizenData> citizens = colony.getCitizenManager().getCitizens();
        List<ICitizenData> numbered = citizens.stream().filter(citizen -> Integer.toString(citizen.getId()).equals(wanted)).toList();
        return !numbered.isEmpty() ? numbered : citizens.stream().filter(citizen -> {
            String name = citizen.getName().toLowerCase(Locale.ROOT);
            return name.equals(wanted) || name.startsWith(wanted + " ");
        }).toList();
    }

    /** The word that names a colonist. */
    public static RequiredArgumentBuilder<CommandSourceStack, String> who() {
        return who("colonist");
    }

    public static RequiredArgumentBuilder<CommandSourceStack, String> who(String argument) {
        return Commands.argument(argument, StringArgumentType.string()).suggests((context, builder) -> {
            ServerPlayer player = context.getSource().getPlayer();
            if (player != null) {
                colonies(player).stream().limit(1).forEach(colony -> {
                    Map<String, Long> names = colony.getCitizenManager().getCitizens().stream()
                            .collect(Collectors.groupingBy(ICitizenData::getName, Collectors.counting()));
                    colony.getCitizenManager().getCitizens().forEach(citizen -> {
                        builder.suggest(Integer.toString(citizen.getId()), Component.literal(citizen.getName()));
                        if (names.get(citizen.getName()) == 1) {
                            builder.suggest(StringArgumentType.escapeIfRequired(citizen.getName()));
                        }
                    });
                });
            }
            return builder.buildFuture();
        });
    }

    /** The colonist named in the command; a command error if the colony has nobody of the name, or several. */
    public static ICitizenData citizen(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        return citizen(context, "colonist");
    }

    public static ICitizenData citizen(CommandContext<CommandSourceStack> context, String argument) throws CommandSyntaxException {
        String who = StringArgumentType.getString(context, argument);
        IColony colony = colony(context);
        List<ICitizenData> found = matching(colony, who);
        if (found.isEmpty()) {
            String others = others(colonies(context.getSource().getPlayerOrException()));
            throw error("No colonist \"" + who + "\" in " + name(context, colony)
                    + (others.isEmpty() ? "" : ". For the people of " + others + " stand in that colony"));
        }
        if (found.size() > 1) {
            throw error("\"" + who + "\" could be any of these in " + name(context, colony) + ", use the id: "
                    + found.stream().map(citizen -> citizen.getId() + " " + citizen.getName()).collect(Collectors.joining(", ")));
        }
        return found.getFirst();
    }

    /** An argument the way it was typed, "" if it wasn't. */
    static String typed(CommandContext<CommandSourceStack> context, String argument) {
        return context.getNodes().stream().filter(node -> node.getNode().getName().equals(argument)).findFirst()
                .map(node -> node.getRange().get(context.getInput())).orElse("");
    }

    /** A word out of those there are. */
    public static RequiredArgumentBuilder<CommandSourceStack, String> word(String argument, Supplier<? extends Iterable<String>> words) {
        return Commands.argument(argument, StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(words.get(), builder));
    }

    /** The command is about the one who types it, or about the player in the game named after it. */
    static <T extends ArgumentBuilder<CommandSourceStack, T>> T forPlayer(T command, ForPlayer does) {
        return command.executes(context -> does.run(context, context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> does.run(context, EntityArgument.getPlayer(context, "player"))));
    }

    static CommandSyntaxException error(String text) {
        return new SimpleCommandExceptionType(Component.literal(text)).create();
    }

    /** An answer for the one who typed the command alone: to a look at something, or when nothing changed. */
    public static int reply(CommandContext<CommandSourceStack> context, String format, Object... args) {
        return send(context, String.format(Locale.ROOT, format, args), false);
    }

    /** What the command changed: the other operators and the server's log hear of it too, as of the game's own commands. */
    public static int announce(CommandContext<CommandSourceStack> context, String format, Object... args) {
        return send(context, String.format(Locale.ROOT, format, args), true);
    }

    private static int send(CommandContext<CommandSourceStack> context, String text, boolean announced) {
        String told = fitting(where(context) + text);
        context.getSource().sendSuccess(() -> Component.literal(told), announced);
        return 1;
    }

    /** Before a reply about a colonist, whose colony it is, if there are several it could be. */
    private static String where(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null || typed(context, "colonist").isEmpty()) {
            return "";
        }
        List<IColony> colonies = colonies(player);
        return colonies.size() < 2 ? "" : name(colonies, colonies.getFirst()) + ": ";
    }

    /** The same, beginning with the player's name if they are not the one who typed the command. */
    static int reply(CommandContext<CommandSourceStack> context, ServerPlayer about, String format, Object... args) {
        return send(context, about(context, about) + String.format(Locale.ROOT, format, args), false);
    }

    static int announce(CommandContext<CommandSourceStack> context, ServerPlayer about, String format, Object... args) {
        return send(context, about(context, about) + String.format(Locale.ROOT, format, args), true);
    }

    private static String about(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        return player == context.getSource().getEntity() ? "" : player.getGameProfile().getName() + ": ";
    }

    /** As many whole lines as a message can carry. */
    static String fitting(String text) {
        if (text.length() <= LONGEST) {
            return text;
        }
        int end = text.lastIndexOf('\n', LONGEST);
        return end < 0 ? text.substring(0, LONGEST) + "..."
                : text.substring(0, end) + "\n and " + text.substring(end + 1).lines().count() + " more lines";
    }
}
