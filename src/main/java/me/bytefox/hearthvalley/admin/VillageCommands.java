package me.bytefox.hearthvalley.admin;

import java.util.List;

import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** The village as a whole, as the book and the colonists see it. */
public final class VillageCommands {
    private VillageCommands() {
    }

    static List<LiteralArgumentBuilder<CommandSourceStack>> all(Parts parts) {
        return List.of(
                Commands.literal("village").executes(context -> village(context, parts)),
                Commands.literal("cohesion").executes(context -> cohesion(context, parts)),
                Commands.literal("mood").executes(context -> mood(context, parts)),
                Commands.literal("lonely").executes(context -> lonely(context, parts)),
                Commands.literal("needs").executes(context -> needs(context, parts)),
                Commands.literal("feed").executes(context -> feed(context, parts)));
    }

    private static int village(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        var page = parts.books.village.report(colony, context.getSource().getPlayerOrException().getUUID());
        StringBuilder out = new StringBuilder(CommandKit.name(context, colony)).append(", village pages: cohesion ").append(page.cohesion())
                .append(" trend ").append(page.trend()).append(", needs you:");
        page.needed().stream().filter(need -> !need.hidden()).forEach(need -> out.append("\n ").append(need.id()));
        out.append("\n yesterday ").append(page.yesterday().size()).append(", today ").append(page.today().size())
                .append(", lonely ").append(page.lonelyCount()).append(", quarrels ").append(page.quarrelCount())
                .append(", pairs of friends ").append(page.friendPairs());
        return CommandKit.reply(context, "%s", out);
    }

    private static int cohesion(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        Cohesion.Score score = parts.village.cohesion.score(colony);
        var points = score.points();
        var requests = score.requests();
        return CommandKit.reply(context, "%s, cohesion %d (%s), %d grown-ups: %.0f to start with\n %+.1f: fondness of the mayors %d\n %+.1f: %d talks in four weeks"
                        + "\n %+.1f: %d pairs of friends\n %+.1f: %d requests done of %d that ended in four weeks\n %+.1f: %d left without an answer"
                        + "\n %+.1f: %d failed\n %+.1f: %d with a grudge\n counting for nothing: %d quarrels, %d lonely",
                CommandKit.name(context, colony), score.value(), score.band(), score.grownUps(), points.base(), points.fondness(), score.fondness(),
                points.talks(), score.talks(), points.friends(), score.friends(), points.done(), requests.done(), requests.all(),
                points.ignored(), requests.ignored(), points.failed(), requests.failed(), points.grudges(), score.grudges(),
                score.quarrels(), score.lonely());
    }

    public static int mood(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        var moods = parts.village.moods;
        StringBuilder out = new StringBuilder(CommandKit.name(context, colony)).append(", mood ").append(moods.leading(colony).mood().id()).append(':');
        moods.describe(colony).forEach(stir -> out.append("\n ").append(stir));
        return CommandKit.reply(context, "%s", out);
    }

    private static int lonely(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        StringBuilder out = new StringBuilder(CommandKit.name(context, colony)).append(", lonely:");
        parts.village.loneliness.lonely(colony).forEach(citizen -> out.append("\n ").append(citizen.getName()));
        return CommandKit.reply(context, "%s", out);
    }

    private static int needs(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        var cards = parts.care.needs.cards(colony, context.getSource().getPlayerOrException().getUUID());
        StringBuilder out = new StringBuilder(cards.size() + " needs in " + CommandKit.name(context, colony));
        cards.forEach(card -> out.append("\n ").append(card.need().id()).append(" waits ").append(card.need().days())
                .append(" (").append(card.speaker()).append("): ").append(card.words().getString()));
        return CommandKit.reply(context, "%s", out);
    }

    /** The last week, newest first. */
    private static int feed(CommandContext<CommandSourceStack> context, Parts parts) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        StringBuilder out = new StringBuilder(CommandKit.name(context, colony)).append(", feed of the last 7 days:");
        parts.village.feed.recent(ColonyKey.of(colony), 7).forEach(entry -> out.append("\n day ").append(entry.day()).append(' ')
                .append(entry.kind()).append(' ').append(entry.names()));
        return CommandKit.reply(context, "%s", out);
    }
}
