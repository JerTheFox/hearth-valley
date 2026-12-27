package me.bytefox.hearthvalley.admin;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.parts.RequestPart;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Progress;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/** The colony's requests: the list, a new one, and one that is stuck done or closed by hand. */
public final class RequestCommands {
    /** Why a request closed by a command was closed, beside the reasons of {@link me.bytefox.hearthvalley.requests.Ending}. */
    static final String CLOSED_BY_COMMAND = "command";
    /** With the last that are over all the lines stay under {@link CommandKit#LONGEST}. */
    private static final int OPEN_LENGTH = 12_000;
    private static final int LINE_LENGTH = 1_000;
    private static final int LAST_OVER = 5;

    private RequestCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> make(RequestPart part) {
        return Commands.literal("request").executes(context -> list(context, part))
                .then(Commands.literal("give").then(CommandKit.who().then(CommandKit.word("kind", RequestCommands::kinds)
                        .executes(context -> give(context, part, Difficulty.EASY))
                        .then(CommandKit.word("difficulty", RequestCommands::difficulties).executes(context -> give(context, part, difficulty(context)))))))
                .then(step("done", part, (player, request) -> part.requests.done(request)))
                .then(step("close", part, (player, request) -> part.requests.close(request, CLOSED_BY_COMMAND)));
    }

    private static List<String> kinds() {
        return Arrays.stream(RequestKind.values()).map(RequestKind::id).toList();
    }

    private static List<String> difficulties() {
        return Arrays.stream(Difficulty.values()).map(Difficulty::id).toList();
    }

    private static Difficulty difficulty(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String id = StringArgumentType.getString(context, "difficulty");
        return Stream.of(Difficulty.values()).filter(one -> one.id().equals(id)).findFirst()
                .orElseThrow(() -> CommandKit.error("No difficulty \"" + id + "\", there are " + difficulties()));
    }

    /** What is done to the colonist's open request, by its name. */
    public static LiteralArgumentBuilder<CommandSourceStack> step(String name, RequestPart part, BiConsumer<ServerPlayer, Request> does) {
        return Commands.literal(name).then(CommandKit.who().executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            Request request = part.requests.open(citizen).orElse(null);
            if (request == null) {
                return CommandKit.reply(context, "%s asks for nothing", citizen.getName());
            }
            RequestState before = request.state();
            does.accept(context.getSource().getPlayerOrException(), request);
            return request.state() == before ? CommandKit.reply(context, "Nothing changed: %s", describe(part, request))
                    : CommandKit.announce(context, "%s", describe(part, request));
        }));
    }

    private static int give(CommandContext<CommandSourceStack> context, RequestPart part, Difficulty difficulty) throws CommandSyntaxException {
        String kind = StringArgumentType.getString(context, "kind");
        if (!kinds().contains(kind)) {
            throw CommandKit.error("No kind \"" + kind + "\", there are " + kinds());
        }
        return give(context, part, kind, difficulty);
    }

    public static int give(CommandContext<CommandSourceStack> context, RequestPart part, String kind, Difficulty difficulty)
            throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        Errand errand = part.errands.get(kind);
        if (errand == null || !errand.possible(citizen, difficulty)) {
            return CommandKit.reply(context, "%s can't ask for that now", citizen.getName());
        }
        return asked(context, part, citizen, errand, difficulty);
    }

    public static int asked(CommandContext<CommandSourceStack> context, RequestPart part, ICitizenData citizen, Errand errand, Difficulty difficulty) {
        return part.requests.ask(citizen, errand, difficulty)
                .map(request -> CommandKit.announce(context, "%s", describe(part, request)))
                .orElseGet(() -> CommandKit.reply(context, "%s asks for something already", citizen.getName()));
    }

    public static int list(CommandContext<CommandSourceStack> context, RequestPart part) throws CommandSyntaxException {
        IColony colony = CommandKit.colony(context);
        return CommandKit.reply(context, "%s", list(part, CommandKit.name(context, colony), part.requests.in(ColonyKey.of(colony))));
    }

    /** The open ones and the last that are over, as many as fit a message; the rest is a number. */
    public static String list(RequestPart part, String colony, List<Request> requests) {
        if (requests.isEmpty()) {
            return colony + ": no requests";
        }
        List<Request> open = requests.stream().filter(request -> request.state().open()).toList();
        List<Request> over = requests.stream().filter(request -> !request.state().open()).sorted(Comparator.comparingLong(Request::endedOn)).toList();
        StringBuilder out = new StringBuilder(colony).append(": ").append(open.size()).append(" open, ").append(over.size()).append(" over");
        int shown = 0;
        while (shown < open.size() && out.length() < OPEN_LENGTH) {
            line(out, part, open.get(shown++));
        }
        more(out, open.size() - shown, "open");
        List<Request> last = over.subList(Math.max(0, over.size() - LAST_OVER), over.size());
        last.forEach(request -> line(out, part, request));
        more(out, over.size() - last.size(), "over");
        return out.toString();
    }

    private static void line(StringBuilder out, RequestPart part, Request request) {
        String line = describe(part, request);
        out.append("\n ").append(line.length() > LINE_LENGTH ? line.substring(0, LINE_LENGTH) + "..." : line);
    }

    private static void more(StringBuilder out, int count, String which) {
        if (count > 0) {
            out.append("\n and ").append(count).append(" more ").append(which);
        }
    }

    public static String describe(RequestPart part, Request request) {
        StringBuilder out = new StringBuilder(request.author()).append(": ").append(request.difficulty().id()).append(' ').append(request.kind())
                .append(", ").append(request.state().id().toLowerCase(Locale.ROOT));
        if (!request.ending().isEmpty()) {
            out.append(" (").append(request.ending()).append(')');
        }
        if (request.taker() != null) {
            out.append(", ").append(request.takerName());
        }
        if (request.state() == RequestState.TAKEN) {
            out.append(", ").append(part.requests.daysLeft(request)).append(" days left").append(request.ready() ? ", can be handed over" : "");
        }
        Progress progress = part.requests.errand(request) == null ? Progress.NONE
                : part.requests.errand(request).progress(request);
        progress.people().forEach(one -> out.append(", ").append(one.name()).append(one.done() ? " done" : one.tomorrow() ? " tomorrow" : " to see"));
        progress.goods().ifPresent(goods -> out.append(", ").append(goods.have()).append(" of ").append(goods.count()).append(' ').append(goods.item()));
        progress.kills().ifPresent(kills -> out.append(", ").append(kills.done()).append(" of ").append(kills.count()).append(" killed"));
        if (progress.allowed() > 0) {
            out.append(", ").append(progress.mistakes()).append(" mistakes of ").append(progress.allowed());
        }
        return out.append(", asked on day ").append(request.askedOn()).append(", ").append(request.data())
                .append(", reward: ").append(part.rewards.shown(request)).toString();
    }
}
