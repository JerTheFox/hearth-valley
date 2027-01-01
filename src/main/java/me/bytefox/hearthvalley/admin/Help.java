package me.bytefox.hearthvalley.admin;

import java.util.List;

import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** What {@code /hearthvalley help} shows: every command there is and what it does. */
public final class Help {
    /**
     * A command after {@code /hearthvalley}.
     *
     * @param words as it is typed: {@code <needed>}, {@code [may be left out]}, {@code one|other}
     * @param does  what it does
     */
    public record Line(String words, String does) {
    }

    public static final List<Line> LINES = List.of(
            new Line("help", "this list"),
            new Line("colonists", "everyone in the colony: id, character, friendship with you"),
            new Line("character <colonist> [character]", "shows or changes a character"),
            new Line("friendship <colonist> [value] [player]", "shows or sets friendship with a player, -100 to 100"),
            new Line("bond <colonist> <other> [value]", "shows or sets how two colonists get along, -100 to 100"),
            new Line("bonds <colonist>", "how they get along with everyone they know"),
            new Line("tastes <colonist>", "what they like and dislike, and what you know of it"),
            new Line("tastes <colonist> learn [player]", "the player learns everything they like"),
            new Line("gifts reset <colonist> [player]", "this week's gifts from the player start over"),
            new Line("title", "who holds a title and for how long"),
            new Line("title give|take <colonist> <title>", "gives a title or takes it away"),
            new Line("memory <colonist> [player]", "which requests done by the player they remember"),
            new Line("grief <colonist>", "whom they mourn and for how long"),
            new Line("village", "the numbers on the book's Village page"),
            new Line("cohesion", "cohesion and what it is made of"),
            new Line("mood", "the village's mood and what stirred it"),
            new Line("lonely", "who is lonely"),
            new Line("needs", "who needs the mayor and why"),
            new Line("feed", "the news of the last 7 days"),
            new Line("calendar", "the colony's date, today's holiday and the next ones"),
            new Line("calendar set <season> <day>", "changes the date"),
            new Line("holiday <holiday>", "makes today that holiday"),
            new Line("birthday <colonist>", "when their birthday is"),
            new Line("birthday <colonist> today", "moves their birthday to today"),
            new Line("festival", "how today's holiday is going"),
            new Line("festival reset", "starts today's holiday over"),
            new Line("festival candle [name]", "a candle for the Night of Remembrance, for the dead colonist of that name"),
            new Line("festival box [name]", "a box for the Gift Exchange, for the colonist of that name"),
            new Line("chronicle [year]", "the village's chronicle of a year, this one unless you say otherwise"),
            new Line("chronicle past <colonist>", "what has happened to them, but for what is between them and a player"),
            new Line("chronicler", "who writes the chronicle"),
            new Line("chronicler <colonist>", "hands the chronicle over to them"),
            new Line("request", "the colony's requests: the open ones and the last five that are over"),
            new Line("request give <colonist> <kind> [difficulty]", "they ask for help now, easy unless you say otherwise"),
            new Line("request done <colonist>", "counts a request somebody took as done, they can come for the reward and keep the things they got for it"),
            new Line("request close <colonist>", "ends their request without blame; whoever took it keeps the things they got for it"),
            new Line("book [player]", "hands over a mayor's book of your colony"),
            new Line("advancements [player]", "the mod's advancements and how far the player is"),
            new Line("advancements give|take <advancement> [player]", "gives an advancement or takes it back"),
            new Line("reload", "reads config/hearthvalley/content again"));

    private Help() {
    }

    static int show(CommandContext<CommandSourceStack> context) {
        MutableComponent text = Component.literal("/" + AdminCommands.NAME + " and one of these. Without [player] it is about you. "
                + "The colony is the one you stand in, or else your own. Colonists are looked for in that colony only. "
                + "In the server console or a command block: execute as <player> run " + AdminCommands.NAME + " ...");
        LINES.forEach(line -> text.append("\n ").append(Component.literal(line.words()).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" " + line.does()).withStyle(ChatFormatting.GRAY)));
        context.getSource().sendSuccess(() -> text, false);
        return 1;
    }
}
