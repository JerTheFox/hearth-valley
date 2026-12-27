package me.bytefox.hearthvalley.admin;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.minecolonies.api.colony.ICitizenData;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.gifts.GiftSet;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.parts.Parts;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

/** A colonist: who they are, how they get along with players and neighbors, what they like, hold and remember. */
public final class ColonistCommands {
    /** As far as friendship and bonds go, either way. */
    private static final int MOST = 100;

    private ColonistCommands() {
    }

    static List<LiteralArgumentBuilder<CommandSourceStack>> all(Systems systems) {
        Parts parts = systems.parts();
        return List.of(
                Commands.literal("colonists").executes(context -> colonists(context, parts)),
                character(systems),
                friendship(systems),
                bond(parts),
                Commands.literal("bonds").then(CommandKit.who().executes(context -> bonds(context, parts))),
                tastes(systems),
                Commands.literal("gifts").then(Commands.literal("reset").then(CommandKit.forPlayer(CommandKit.who(), (context, player) -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    systems.hands().resetWeek(citizen, player.getUUID());
                    return CommandKit.announce(context, player, "%s: this week's gifts start over", citizen.getName());
                }))),
                title(parts),
                Commands.literal("memory").then(CommandKit.forPlayer(CommandKit.who(), (context, player) ->
                        CommandKit.reply(context, player, "%s", parts.requests.memory.describe(CommandKit.citizen(context), player.getUUID())))),
                Commands.literal("grief").then(CommandKit.who().executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    var grief = parts.village.grief;
                    long days = grief.daysLeft(citizen);
                    return CommandKit.reply(context, "%s mourns %s", citizen.getName(), grief.deceased(citizen)
                            .map(dead -> dead + ", " + days + (days == 1 ? " day left" : " days left")).orElse("nobody"));
                })));
    }

    private static int colonists(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        var colony = CommandKit.colony(context);
        StringBuilder out = new StringBuilder(CommandKit.name(context, colony)).append(':');
        colony.getCitizenManager().getCitizens().forEach(citizen -> out.append("\n ").append(citizen.getId()).append(' ')
                .append(citizen.getName()).append(", ").append(parts.people.personalities.archetype(citizen).id())
                .append(", friendship ").append(parts.people.friendship.rapport(citizen, player.getUUID())));
        String others = CommandKit.others(CommandKit.colonies(player));
        return CommandKit.reply(context, "%s", others.isEmpty() ? out
                : out.append("\nOther colonies of yours: ").append(others).append(". Stand in one to see its people and use their ids"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> character(Systems systems) {
        var personalities = systems.parts().people.personalities;
        return Commands.literal("character").then(CommandKit.who().executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            return CommandKit.reply(context, "%s is %s", citizen.getName(), personalities.archetype(citizen).id());
        }).then(CommandKit.word("character", systems.characters()).executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            String character = StringArgumentType.getString(context, "character");
            if (!systems.characters().get().contains(character)) {
                throw CommandKit.error("No character \"" + character + "\"");
            }
            systems.hands().setCharacter(citizen, character);
            return CommandKit.announce(context, "%s is now %s", citizen.getName(), personalities.archetype(citizen).id());
        })));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> friendship(Systems systems) {
        // The value goes in first and takes any number: out of bounds it would be looked for among the players.
        var value = Commands.argument("value", IntegerArgumentType.integer()).executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            String typed = CommandKit.typed(context, "value");
            ServerPlayer named = context.getSource().getServer().getPlayerList().getPlayerByName(typed);
            if (named == null) {
                return befriend(context, systems, player);
            }
            int number = IntegerArgumentType.getInteger(context, "value");
            if (Math.abs(number) > MOST) {
                return CommandKit.reply(context, named, "%s", rapport(systems, CommandKit.citizen(context), named));
            }
            String command = "/" + AdminCommands.NAME + " friendship " + CommandKit.typed(context, "colonist") + " ";
            throw CommandKit.error("There is a player called " + typed + ". To see their friendship:\n " + command + "@a[name=" + named.getGameProfile().getName()
                    + ",limit=1]\nTo set yours to " + number + ":\n " + command + number + " " + player.getGameProfile().getName());
        }).then(Commands.argument("player", EntityArgument.player())
                .executes(context -> befriend(context, systems, EntityArgument.getPlayer(context, "player"))));
        return Commands.literal("friendship").then(CommandKit.forPlayer(CommandKit.who().then(value),
                (context, player) -> CommandKit.reply(context, player, "%s", rapport(systems, CommandKit.citizen(context), player))));
    }

    private static int befriend(CommandContext<CommandSourceStack> context, Systems systems, ServerPlayer player) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        int value = IntegerArgumentType.getInteger(context, "value");
        if (Math.abs(value) > MOST) {
            throw CommandKit.error("Friendship goes from -" + MOST + " to " + MOST);
        }
        systems.hands().setRapport(citizen, player.getUUID(), value);
        return CommandKit.announce(context, player, "%s", rapport(systems, citizen, player));
    }

    private static String rapport(Systems systems, ICitizenData citizen, ServerPlayer player) {
        var friendship = systems.parts().people.friendship;
        return citizen.getName() + ": friendship " + friendship.rapport(citizen, player.getUUID()) + ", " + friendship.level(citizen, player.getUUID()).id();
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> value() {
        return Commands.argument("value", IntegerArgumentType.integer(-MOST, MOST));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> bond(Parts parts) {
        var bonds = parts.village.bonds;
        return Commands.literal("bond").then(CommandKit.who().then(CommandKit.who("other").executes(context -> {
            ICitizenData first = CommandKit.citizen(context);
            ICitizenData second = CommandKit.citizen(context, "other");
            return CommandKit.reply(context, "%s and %s: %s", first.getName(), second.getName(), bonds.rapport(first, second));
        }).then(value().executes(context -> {
            ICitizenData first = CommandKit.citizen(context);
            ICitizenData second = CommandKit.citizen(context, "other");
            bonds.nudge(first, second, IntegerArgumentType.getInteger(context, "value") - bonds.rapport(first, second));
            return CommandKit.announce(context, "%s and %s: now %s", first.getName(), second.getName(), bonds.rapport(first, second));
        }))));
    }

    private static int bonds(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        StringBuilder out = new StringBuilder(citizen.getName()).append(" gets along with:");
        parts.village.bonds.relationsOf(citizen).forEach((id, rapport) -> {
            ICitizenData other = citizen.getColony().getCitizenManager().getCivilian(id);
            String dead = parts.people.afterlife.dead(ColonyKey.of(citizen.getColony()), id).map(name -> name + ", who died").orElse(null);
            // Below zero are the dead whose number somebody else has now, and the tavern's guests too.
            String name = other != null && (id > 0 || dead == null) ? other.getName() : dead != null ? dead : "somebody who is gone, #" + id;
            out.append("\n ").append(name).append(": ").append(rapport);
        });
        return CommandKit.reply(context, "%s", out);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tastes(Systems systems) {
        return Commands.literal("tastes").then(CommandKit.who().executes(context -> tastes(context, systems.parts()))
                .then(CommandKit.forPlayer(Commands.literal("learn"), (context, player) -> learn(context, systems, player))));
    }

    /** The player knows all the colonist would tell them. */
    public static int learn(CommandContext<CommandSourceStack> context, Systems systems, ServerPlayer player) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        int all = systems.hands().learnAll(citizen, player.getUUID());
        return CommandKit.announce(context, player, "All %s of %s's tastes learned", all, citizen.getName());
    }

    private static int tastes(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        ServerPlayer player = context.getSource().getPlayerOrException();
        var gifts = parts.people.gifts;
        Map<String, Taste> known = gifts.known(citizen, player.getUUID());
        GiftSet set = gifts.set(citizen);
        StringBuilder out = new StringBuilder(citizen.getName()).append("'s set, ").append(set.size()).append(" (* known):");
        for (Taste taste : Taste.values()) {
            out.append("\n ").append(taste.name().toLowerCase(Locale.ROOT)).append(':');
            set.of(taste).forEach(id -> out.append(' ').append(id.replace("minecraft:", "")).append(known.containsKey(id) ? "*" : ""));
        }
        out.append("\nBrought, not in the set (a fair guess will do, the rest means nothing): ").append(gifts.missed(citizen, player.getUUID()));
        out.append("\nWould tell, in this order:");
        gifts.likes(citizen).forEach(told -> out.append(' ').append(BuiltInRegistries.ITEM.getKey(told.item().getItem()).toString()
                .replace("minecraft:", "")));
        long wait = gifts.nextDislikeIn(citizen, player.getUUID());
        out.append("\nNext thing they can't stand, to a friend: ").append(wait == 0 ? "when asked, once nothing they like is left to tell"
                : "in " + wait + " days");
        return CommandKit.reply(context, "%s", out);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> title(Parts parts) {
        var honors = parts.feasts.honors;
        return Commands.literal("title").executes(context -> {
            var colony = CommandKit.colony(context);
            List<String> titles = honors.state(colony);
            return CommandKit.reply(context, "%s, titles: %s", CommandKit.name(context, colony), titles.isEmpty() ? "none" : "\n " + String.join("\n ", titles));
        }).then(Commands.literal("give").then(CommandKit.who().then(titles().executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            String title = StringArgumentType.getString(context, "title");
            Integer days = HolidayActivities.TITLES.get(title);
            if (days == null) {
                return CommandKit.reply(context, "Titles: %s", HolidayActivities.TITLES.keySet());
            }
            return honors.giveNow(citizen, title, days) ? CommandKit.announce(context, "%s has the title %s now", citizen.getName(), title)
                    : CommandKit.reply(context, "No title for %s: the calendar hasn't begun or holidays are off", citizen.getName());
        })))).then(Commands.literal("take").then(CommandKit.who().then(titles().executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            String title = StringArgumentType.getString(context, "title");
            return honors.takeNow(citizen, title) ? CommandKit.announce(context, "%s has the title %s no more", citizen.getName(), title)
                    : CommandKit.reply(context, "%s has no title %s", citizen.getName(), title);
        }))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> titles() {
        return CommandKit.word("title", HolidayActivities.TITLES::keySet);
    }
}
