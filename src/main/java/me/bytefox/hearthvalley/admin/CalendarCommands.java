package me.bytefox.hearthvalley.admin;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.parts.Parts;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** The colony's calendar, its birthdays and holidays. */
public final class CalendarCommands {
    private static final List<String> SEASONS = List.of(CalendarDate.SEASONS);

    private CalendarCommands() {
    }

    static List<LiteralArgumentBuilder<CommandSourceStack>> all(Parts parts) {
        return List.of(calendar(parts), holiday(parts), birthday(parts), festival(parts));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> calendar(Parts parts) {
        return Commands.literal("calendar").executes(context -> calendar(context, parts))
                .then(Commands.literal("set").then(CommandKit.word("season", () -> SEASONS)
                        .then(Commands.argument("day", IntegerArgumentType.integer(1)).executes(context -> {
                            int season = SEASONS.indexOf(StringArgumentType.getString(context, "season"));
                            if (season < 0) {
                                return CommandKit.reply(context, "A season is spring, summer, autumn or winter");
                            }
                            parts.feasts.calendar.set(CommandKit.colony(context), season, IntegerArgumentType.getInteger(context, "day"));
                            return CommandKit.announce(context, "%s", date(context, parts));
                        }))));
    }

    public static int calendar(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        return CommandKit.reply(context, "%s", date(context, parts));
    }

    private static String date(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        ColonyKey key = ColonyKey.of(colony);
        var calendar = parts.feasts.calendar;
        String date = calendar.date(key).map(Object::toString).orElse("not begun");
        String today = calendar.today(key).isPresent() ? "today" : "not today (nobody in yet)";
        String holiday = calendar.holiday(key).map(Holiday::id).orElse("none");
        String ahead = calendar.upcoming(key, 24).stream().map(e -> e.getValue().id() + " in " + e.getKey()).collect(Collectors.joining(", "));
        return CommandKit.name(context, colony) + ": " + date + ", " + today + "; holiday " + holiday + "; members in the colony today "
                + calendar.ticksToday(key) / 20 + " s; ahead: " + (ahead.isEmpty() ? "nothing" : ahead);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> holiday(Parts parts) {
        return Commands.literal("holiday").then(CommandKit.word("holiday", () -> holidays(parts).stream().map(Holiday::id).toList())
                .executes(context -> {
                    String id = StringArgumentType.getString(context, "holiday");
                    var holiday = holidays(parts).stream().filter(one -> one.id().equals(id)).findFirst();
                    if (holiday.isEmpty()) {
                        return CommandKit.reply(context, "No holiday %s", id);
                    }
                    IColony colony = CommandKit.colony(context);
                    var calendar = parts.feasts.calendar;
                    calendar.set(colony, holiday.get().season(), holiday.get().day());
                    // The date is right, and still the colony may not keep it.
                    String why = calendar.holiday(ColonyKey.of(colony)).equals(holiday) ? "" : "No " + id + " today: "
                            + (holiday.get().needs().equals("death") ? "nobody has died in " + CommandKit.name(context, colony) + " yet"
                            : "it is held from year " + holiday.get().fromYear() + " on") + ".\n";
                    return CommandKit.announce(context, "%s", why + date(context, parts));
                }));
    }

    private static List<Holiday> holidays(Parts parts) {
        return parts.feasts.calendar.table().holidays();
    }

    private static LiteralArgumentBuilder<CommandSourceStack> birthday(Parts parts) {
        return Commands.literal("birthday").then(CommandKit.who().executes(context -> birthday(context, parts))
                .then(Commands.literal("today").executes(context -> {
                    ICitizenData citizen = CommandKit.citizen(context);
                    var calendar = parts.feasts.calendar;
                    ColonyKey colony = ColonyKey.of(citizen.getColony());
                    CalendarDate date = calendar.date(colony).orElse(null);
                    if (date == null) {
                        return CommandKit.reply(context, "No birthdays yet: the colony's calendar hasn't begun");
                    }
                    boolean changed = parts.feasts.birthdays.setToday(citizen);
                    String told = calendar.today(colony).isPresent() ? birthdayOf(context, parts)
                            : citizen.getName() + ": birthday " + new CalendarDate(date.day() + 1, date.seasonDays())
                            + ". That day hasn't begun in the colony yet: it does once an owner, officer or friend has been there for a minute";
                    return changed ? CommandKit.announce(context, "%s", told) : CommandKit.reply(context, "%s", told);
                })));
    }

    public static int birthday(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        return CommandKit.reply(context, "%s", birthdayOf(context, parts));
    }

    private static String birthdayOf(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        var player = context.getSource().getPlayerOrException().getUUID();
        var birthdays = parts.feasts.birthdays;
        return citizen.getName() + ": birthday " + birthdays.date(citizen).map(Object::toString).orElse("none yet") + ", today "
                + birthdays.today(citizen) + ", you know it " + birthdays.knows(citizen, player) + ", may wish " + birthdays.mayGreet(citizen, player);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> festival(Parts parts) {
        return Commands.literal("festival").executes(context -> festival(context, parts))
                .then(Commands.literal("reset").executes(context -> {
                    IColony colony = CommandKit.colony(context);
                    String name = CommandKit.name(context, colony);
                    return parts.feasts.calendar.resetFestival(colony) ? CommandKit.announce(context, "%s: today's holiday begins anew", name)
                            : CommandKit.reply(context, "%s: no holiday today", name);
                }))
                .then(Commands.literal("candle").executes(context -> candle(context, parts, ""))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(context -> candle(context, parts, StringArgumentType.getString(context, "name")))))
                .then(Commands.literal("box").executes(context -> box(context, parts, ""))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(context -> box(context, parts, StringArgumentType.getString(context, "name")))));
    }

    private static int festival(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        var player = context.getSource().getPlayerOrException().getUUID();
        var calendar = parts.feasts.calendar;
        StringBuilder out = new StringBuilder(CommandKit.name(context, colony)).append(": ").append(calendar.holiday(ColonyKey.of(colony))
                .map(holiday -> "today's holiday is " + holiday.id() + (calendar.festive() ? "" : ", but holidays are switched off in the server's settings"))
                .orElse("no holiday today"));
        Stream.concat(parts.feasts.activities.all().stream().flatMap(activity -> activity.told(colony, player).stream()),
                parts.feasts.activities.visits().told(colony).stream()).forEach(line -> out.append("\n ").append(line));
        return CommandKit.reply(context, "%s", out);
    }

    /** A candle for the last to go, or for the one of that name, from the Night of Remembrance that is on. */
    private static int candle(CommandContext<CommandSourceStack> context, Parts parts, String name) throws CommandSyntaxException {
        return parts.feasts.activities.remembrance().take(CommandKit.colony(context), context.getSource().getPlayerOrException(), name)
                ? CommandKit.announce(context, "The candle is yours")
                : CommandKit.reply(context, "Not tonight, no such name, or you have had your candle");
    }

    /** A box for the first one the day suggests, or for the one of that name, from the Gift Exchange that is on. */
    private static int box(CommandContext<CommandSourceStack> context, Parts parts, String name) throws CommandSyntaxException {
        return parts.feasts.activities.exchange().take(CommandKit.colony(context), context.getSource().getPlayerOrException(), name)
                ? CommandKit.announce(context, "The box is yours")
                : CommandKit.reply(context, "Not today, no grown-up of that name, or you have your box");
    }
}
