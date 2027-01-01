package me.bytefox.hearthvalley.admin;

import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.parts.ChroniclePart;
import me.bytefox.hearthvalley.parts.Parts;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** The village's chronicle, as the mayor's book has it, and who writes it. What is written can't be changed. */
public final class ChronicleCommands {
    private ChronicleCommands() {
    }

    static List<LiteralArgumentBuilder<CommandSourceStack>> all(Parts parts) {
        ChroniclePart part = parts.chronicles;
        return List.of(
                Commands.literal("chronicle").executes(context -> year(context, parts, 0))
                        .then(Commands.argument("year", IntegerArgumentType.integer(1))
                                .executes(context -> year(context, parts, IntegerArgumentType.getInteger(context, "year"))))
                        .then(Commands.literal("past").then(CommandKit.who().executes(context -> past(context, part)))),
                Commands.literal("chronicler").executes(context -> chronicler(context, part))
                        .then(CommandKit.who().executes(context -> hand(context, part))));
    }

    /** @param asked 0 for the year it is */
    private static int year(CommandContext<CommandSourceStack> context, Parts parts, int asked) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        ColonyKey key = ColonyKey.of(colony);
        String name = CommandKit.name(context, colony);
        CalendarDate today = parts.feasts.calendar.date(key).orElse(null);
        if (today == null) {
            return CommandKit.reply(context, "%s: no chronicle yet, the colony's calendar hasn't begun", name);
        }
        ChroniclePages.Year year = parts.chronicles.pages.year(key, asked);
        if (year == null) {
            ChroniclePages.Year now = parts.chronicles.pages.year(key, 0);
            return CommandKit.reply(context, "%s: nothing of year %d, the chronicle has years %d to %d", name, asked, now.first(), now.last());
        }
        StringBuilder out = new StringBuilder(name).append(", the chronicle of year ").append(year.year())
                .append(year.begins() == null || year.begins().year() < year.year() ? "" : ", begun on " + date(year.begins())).append(':');
        for (int season = 0; season < year.seasons().size(); season++) {
            season(out, CalendarDate.SEASONS[season], year.seasons().get(season));
        }
        return CommandKit.reply(context, "%s", out);
    }

    private static void season(StringBuilder out, String name, ChroniclePages.Season season) {
        if (season.state() == ChroniclePages.State.AHEAD) {
            return;
        }
        out.append("\n ").append(name);
        if (season.state() == ChroniclePages.State.BEFORE) {
            out.append(": before the chronicle");
            return;
        }
        Numbers numbers = season.numbers();
        out.append(season.state() == ChroniclePages.State.NOW ? ", not over yet" : "").append(": arrived ").append(numbers.arrived())
                .append(", born ").append(numbers.born()).append(", grown up ").append(numbers.grownUp()).append(", died ").append(numbers.died())
                .append(", returned ").append(numbers.returned());
        season.lines().forEach(line -> out.append("\n  ").append(name).append(' ').append(line.date().day()).append(": ").append(told(line)));
        if (season.left() > 0) {
            out.append("\n  and ").append(season.left()).append(" more there was no room for");
        }
        if (!season.end().isEmpty()) {
            out.append("\n  at its end: ").append(together(season.end()));
        }
    }

    /** Without what is between them and any mayor, whoever asks. */
    private static int past(CommandContext<CommandSourceStack> context, ChroniclePart part) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        List<ChroniclePages.Line> lines = part.pages.past(ColonyKey.of(citizen.getColony()), part.chronicle.person(citizen), null).lines();
        StringBuilder out = new StringBuilder(citizen.getName()).append("'s past:").append(lines.isEmpty() ? " nothing yet" : "");
        lines.forEach(line -> out.append("\n ").append(date(line.date())).append(": ").append(told(line)));
        return CommandKit.reply(context, "%s", out);
    }

    private static int chronicler(CommandContext<CommandSourceStack> context, ChroniclePart part) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        return CommandKit.reply(context, "%s: %s", CommandKit.name(context, colony), part.chronicle.chronicler(ColonyKey.of(colony)).map(Person::name)
                .map(name -> name + " writes the chronicle").orElse("nobody writes the chronicle until there is a grown-up"));
    }

    private static int hand(CommandContext<CommandSourceStack> context, ChroniclePart part) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        ICitizenData citizen = CommandKit.citizen(context);
        String name = citizen.getName();
        return switch (part.chronicle.hand(colony, citizen)) {
            case DONE -> CommandKit.announce(context, "%s writes the chronicle now", name);
            case ALREADY -> CommandKit.reply(context, "%s writes the chronicle already", name);
            case CHILD -> CommandKit.reply(context, "%s is a child, and only a grown-up can write the chronicle", name);
            case NOT_HERE, NOT_ALLOWED -> CommandKit.reply(context, "%s doesn't live in %s any more", name, CommandKit.name(context, colony));
        };
    }

    /** What happened, then the chronicler's words for it. */
    private static String told(ChroniclePages.Line line) {
        return line.fact().getString() + (line.words().isEmpty() ? "" : ". " + together(line.words()));
    }

    private static String together(List<Component> words) {
        return String.join(" ", words.stream().map(Component::getString).toList());
    }

    private static String date(MayorBook.Date date) {
        return CalendarDate.SEASONS[date.season()] + " " + date.day() + ", year " + date.year();
    }
}
