package me.bytefox.hearthvalley.debug;

import com.minecolonies.api.colony.ICitizenData;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.admin.RequestCommands;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.parts.RequestPart;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.HuntErrand;
import me.bytefox.hearthvalley.requests.Meeting;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;

/** {@code /hvdebug request} beside {@link RequestCommands}: a request to practice on, and one taken through every state by hand. */
final class RequestSteps {
    private static final String PRACTICE = "practice";

    private RequestSteps() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> make(Parts parts) {
        RequestPart part = parts.requests;
        var practice = Commands.literal(PRACTICE).executes(context -> RequestCommands.give(context, part, PRACTICE, Difficulty.EASY));
        var reward = CommandKit.who().executes(context -> reward(context, part, Difficulty.EASY));
        for (Difficulty difficulty : Difficulty.values()) {
            practice.then(Commands.literal(difficulty.id()).executes(context -> RequestCommands.give(context, part, PRACTICE, difficulty)));
            reward.then(Commands.literal(difficulty.id()).executes(context -> reward(context, part, difficulty)));
        }
        return Commands.literal("request")
                .then(Commands.literal("give").then(CommandKit.who()
                        .executes(context -> RequestCommands.give(context, part, PRACTICE, Difficulty.EASY)).then(practice)))
                .then(Commands.literal("hunt").then(CommandKit.who().then(Commands.argument("target", StringArgumentType.greedyString())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(part.hunt.targets(), builder))
                        .executes(context -> hunt(context, part)))))
                .then(Commands.literal("kill").then(CommandKit.who().executes(context -> kill(context, part, 1))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1))
                                .executes(context -> kill(context, part, IntegerArgumentType.getInteger(context, "count"))))))
                .then(Commands.literal("reward").then(reward))
                .then(RequestCommands.step("take", part, (player, request) -> part.talk.answer(player, request.id(), Answer.TAKE)))
                .then(RequestCommands.step("decline", part, (player, request) -> part.talk.answer(player, request.id(), Answer.DECLINE)))
                .then(Commands.literal("meet").then(CommandKit.who().executes(context -> meet(context, part, Answer.SHOWN))
                        .then(Commands.literal("listen").executes(context -> meet(context, part, Answer.LISTEN)))
                        .then(Commands.literal("joke").executes(context -> meet(context, part, Answer.JOKE)))
                        .then(Commands.literal("plain").executes(context -> meet(context, part, Answer.PLAIN)))
                        .then(Commands.literal("give").executes(context -> meet(context, part, Answer.HAND_OVER)))))
                .then(RequestCommands.step("bring", part, (player, request) -> part.talk.answer(player, request.id(), Answer.HAND_OVER)))
                .then(RequestCommands.step("handin", part, (player, request) -> part.requests.handIn(request, player)))
                .then(RequestCommands.step("giveup", part, (player, request) -> {
                    part.talk.answer(player, request.id(), Answer.GIVE_UP);
                    part.talk.answer(player, request.id(), Answer.SURE);
                }))
                .then(RequestCommands.step("fail", part, (player, request) -> part.requests.fail(request)))
                .then(Commands.literal("day").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    part.days.stayed(player, parts.feasts.calendar.table().nearTicks());
                    part.days.newDay();
                    part.days.check();
                    return RequestCommands.list(context, part);
                }));
    }

    /** To a colonist who is part of a request the player has taken: what they can be told, or the answer to it. */
    private static int meet(CommandContext<CommandSourceStack> context, RequestPart part, Answer answer) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        ServerPlayer player = context.getSource().getPlayerOrException();
        for (Request request : part.requests.in(ColonyKey.of(citizen.getColony()))) {
            Meeting meeting = request.state() == RequestState.TAKEN && player.getUUID().equals(request.taker())
                    ? part.requests.errand(request).meeting(request, citizen).orElse(null) : null;
            if (meeting != null) {
                part.talk.answer(player, request.id(), citizen.getId(), answer);
                return CommandKit.reply(context, "%s, %s %s: %s", citizen.getName(), meeting.occasion(), meeting.answers(), RequestCommands.describe(part, request));
            }
        }
        return CommandKit.reply(context, "%s has nothing to say about what you have taken, or not today", citizen.getName());
    }

    /** For this very target, whatever they think of it, wherever the players have been. */
    private static int hunt(CommandContext<CommandSourceStack> context, RequestPart part) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        HuntErrand.Chosen chosen = part.hunt.asking(StringArgumentType.getString(context, "target")).orElse(null);
        if (chosen == null) {
            return CommandKit.reply(context, "Nobody hunts that, there are %s", part.hunt.targets());
        }
        return RequestCommands.asked(context, part, citizen, chosen.errand(), chosen.difficulty());
    }

    /** As if the taker had killed so many. */
    private static int kill(CommandContext<CommandSourceStack> context, RequestPart part, int count) throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        Request request = part.requests.open(citizen).orElse(null);
        if (request == null) {
            return CommandKit.reply(context, "%s asks for nothing", citizen.getName());
        }
        part.hunt.count(request, count);
        return CommandKit.reply(context, "%s", RequestCommands.describe(part, request));
    }

    /** A reward of this difficulty for no request at all. */
    private static int reward(CommandContext<CommandSourceStack> context, RequestPart part, Difficulty difficulty)
            throws CommandSyntaxException {
        ICitizenData citizen = CommandKit.citizen(context);
        String given = part.rewards.give(citizen, difficulty, context.getSource().getPlayerOrException());
        return CommandKit.reply(context, "%s, %s: %s", citizen.getName(), difficulty.id(), given);
    }
}
