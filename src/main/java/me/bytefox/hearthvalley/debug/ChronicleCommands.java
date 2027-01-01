package me.bytefox.hearthvalley.debug;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.KnownPast;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.chronicle.Words;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.parts.Parts;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /hvdebug chronicle [<year> <season>]}: what the village's chronicle has of a season, with its numbers;
 * {@code past <colonist>} and {@code former [<number>]}: what a colonist's past, or a dead one's, shows the player;
 * {@code chronicler [<colonist>]}: who writes it, or from now on;
 * {@code restored}: what the chronicle of an old village has from before it, and how many days it left out;
 * {@code add <kind> <colonist> [<colonist>]}: an entry as if that had happened today.
 */
final class ChronicleCommands {
    private ChronicleCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> make(Parts parts) {
        VillageChronicle chronicle = parts.chronicles.chronicle;
        var add = Commands.literal("add");
        // What there may be only one of, what is counted from the others, or a chronicler who isn't one, isn't made up.
        Set<Kind> own = EnumSet.of(Kind.SEASON, Kind.FOUNDED, Kind.OLD_VILLAGE, Kind.PEOPLE, Kind.HANDED, Kind.SUCCESSOR);
        Arrays.stream(Kind.values()).filter(kind -> !own.contains(kind)).forEach(kind ->
                add.then(Commands.literal(kind.id()).then(CommandKit.who().executes(context -> add(context, chronicle, kind, false))
                        .then(CommandKit.who("other").executes(context -> add(context, chronicle, kind, true))))));
        return Commands.literal("chronicle").executes(context -> {
            IColony colony = CommandKit.colony(context);
            CalendarDate today = chronicle.date(ColonyKey.of(colony)).orElse(new CalendarDate(0, parts.feasts.calendar.table().seasonDays()));
            return season(context, chronicle, colony, today.year(), today.season());
        }).then(Commands.argument("year", IntegerArgumentType.integer(1)).then(Commands.argument("season", IntegerArgumentType.integer(1, 4))
                .executes(context -> season(context, chronicle, CommandKit.colony(context), IntegerArgumentType.getInteger(context, "year"),
                        IntegerArgumentType.getInteger(context, "season") - 1))))
                .then(Commands.literal("past").then(CommandKit.who().executes(context ->
                        past(context, chronicle, CommandKit.colony(context), chronicle.person(CommandKit.citizen(context))))))
                .then(Commands.literal("former").executes(context -> {
                    List<Person> dead = chronicle.dead(ColonyKey.of(CommandKit.colony(context)));
                    return CommandKit.reply(context, "Former colonists: %s", dead.isEmpty() ? "none"
                            : dead.stream().map(one -> "\n " + one.number() + " " + one.name() + ", died " + one.death())
                                    .collect(Collectors.joining()));
                }).then(Commands.argument("number", IntegerArgumentType.integer(1)).executes(context -> {
                    IColony colony = CommandKit.colony(context);
                    Person person = chronicle.person(ColonyKey.of(colony), IntegerArgumentType.getInteger(context, "number")).orElse(null);
                    return person == null ? CommandKit.reply(context, "The chronicle knows nobody of this number") : past(context, chronicle, colony, person);
                })))
                .then(Commands.literal("chronicler").executes(context -> CommandKit.reply(context, "The chronicler: %s",
                                chronicle.chronicler(ColonyKey.of(CommandKit.colony(context))).map(one -> one.name() + ", number " + one.number()).orElse("nobody")))
                        .then(CommandKit.who().executes(context -> hand(context, chronicle))))
                .then(Commands.literal("restored").executes(context -> restored(context, parts)))
                .then(add);
    }

    private static int restored(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        VillageChronicle chronicle = parts.chronicles.chronicle;
        ColonyKey key = ColonyKey.of(CommandKit.colony(context));
        Entry introduction = chronicle.introduction(key).orElse(null);
        if (introduction == null) {
            return CommandKit.reply(context, "Nothing to restore: the village isn't older than its chronicle");
        }
        KnownPast past = parts.feasts.calendar.knownPast(key);
        List<Entry> restored = chronicle.restored(key);
        return CommandKit.reply(context, "Restored on %s: %d. The calendar has %d guessed days and %d dead without a day, which are left out.%s\n %s",
                introduction.date(), restored.size(), past.guessed().size(), past.dead().stream().filter(one -> one.day() < 0).count(),
                restored.stream().map(entry -> "\n " + line(chronicle, key, entry)).collect(Collectors.joining()), line(chronicle, key, introduction));
    }

    private static int hand(CommandContext<CommandSourceStack> context, VillageChronicle chronicle) throws CommandSyntaxException {
        ICitizenData to = CommandKit.citizen(context);
        return CommandKit.reply(context, switch (chronicle.hand(CommandKit.colony(context), to)) {
            case DONE -> "%s writes the chronicle now";
            case ALREADY -> "%s writes it already";
            case CHILD -> "%s is a child";
            case NOT_HERE, NOT_ALLOWED -> "%s can't";
        }, to.getName());
    }

    private static int season(CommandContext<CommandSourceStack> context, VillageChronicle chronicle, IColony colony, int year, int season) {
        ColonyKey key = ColonyKey.of(colony);
        VillageChronicle.Season told = chronicle.season(key, year, season);
        VillageChronicle.Numbers numbers = told.numbers();
        return CommandKit.reply(context, "%s, year %d, season %d%s: arrived %d, born %d, grown up %d, died %d, returned %d. %s%s%s", colony.getName(), year,
                season + 1, told.whole() ? "" : " (the chronicle begins " + chronicle.begins(key).map(day -> day.getKey().toString()).orElse("later") + ")",
                numbers.arrived(), numbers.born(), numbers.grownUp(), numbers.died(), numbers.returned(),
                told.ends().isEmpty() ? "Not over yet" : told.ends().stream().map(end -> "Over" + words(chronicle, key, end)).collect(Collectors.joining("; ")),
                told.entries().stream().map(entry -> "\n " + line(chronicle, key, entry)).collect(Collectors.joining()),
                told.left() == 0 ? "" : "\n and " + told.left() + " more there was no room for");
    }

    private static int past(CommandContext<CommandSourceStack> context, VillageChronicle chronicle, IColony colony, Person person)
            throws CommandSyntaxException {
        ColonyKey key = ColonyKey.of(colony);
        UUID viewer = context.getSource().getPlayerOrException().getUUID();
        List<VillageChronicle.Past> past = chronicle.past(key, person.number(), viewer);
        return CommandKit.reply(context, "%s, number %d in the chronicle%s: %s", person.name(), person.number(),
                person.dead() ? ", died " + person.death() : "", past.isEmpty() ? "nothing yet"
                        : past.stream().map(one -> "\n " + line(chronicle, key, one.entry()) + (one.village() ? " [the village's too]" : ""))
                                .collect(Collectors.joining()));
    }

    private static int add(CommandContext<CommandSourceStack> context, VillageChronicle chronicle, Kind kind, boolean two) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        List<Integer> people = new ArrayList<>(List.of(chronicle.person(CommandKit.citizen(context)).number()));
        if (two) {
            people.add(chronicle.person(CommandKit.citizen(context, "other")).number());
        }
        boolean added = chronicle.write(colony, kind, people, context.getSource().getPlayerOrException().getUUID(), 0);
        return CommandKit.reply(context, added ? "Written down: %s" : "The chronicle has it already: %s", kind.id());
    }

    private static String line(VillageChronicle chronicle, ColonyKey colony, Entry entry) {
        return entry.date() + ": " + entry.kind().id() + (entry.number() == 0 ? "" : " " + entry.number())
                + (entry.people().isEmpty() ? "" : " " + entry.people().stream().map(number -> chronicle.person(colony, number).map(Person::name).orElse("?"))
                        .collect(Collectors.joining(", "))) + words(chronicle, colony, entry);
    }

    /** Which lines they are, who wrote them, and what they say in English. */
    private static String words(VillageChronicle chronicle, ColonyKey colony, Entry entry) {
        if (entry.words() == null) {
            return entry.kind().written() && !entry.restored() ? " (no words yet)" : "";
        }
        List<Component> text = chronicle.text(colony, entry);
        return " (" + chronicle.person(colony, entry.words().author()).map(Person::name).orElse("?") + line(entry.words()) + line(entry.ago()) + ")"
                + text.stream().map(one -> " " + one.getString()).collect(Collectors.joining());
    }

    private static String line(Words words) {
        return words == null || words.occasion().isEmpty() ? "" : ", " + words.occasion() + "." + words.voice() + "." + words.variant();
    }
}
