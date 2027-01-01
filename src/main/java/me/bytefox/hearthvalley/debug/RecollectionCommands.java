package me.bytefox.hearthvalley.debug;

import java.util.List;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.recollection.Recollection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * {@code /hvdebug recollect <colonist>}: what they could tell the player of the past now; {@code say}: the first of it in passing;
 * {@code talk}: their next talk opens with one. Past the dice and the day's limit, but nothing that didn't happen.
 */
final class RecollectionCommands {
    private RecollectionCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> make(Parts parts) {
        var past = parts.past.recollections;
        return Commands.literal("recollect").then(CommandKit.who().executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            List<Recollection> all = past.all(citizen, context.getSource().getPlayerOrException().getUUID());
            return CommandKit.reply(context, "%s could remember:%s", citizen.getName(), all.isEmpty() ? " nothing"
                    : all.stream().map(one -> "\n " + (one.occasion() + " " + String.join(", ", one.names())).strip()).collect(Collectors.joining()));
        }).then(Commands.literal("say").executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            var player = context.getSource().getPlayerOrException();
            List<Recollection> all = past.all(citizen, player.getUUID());
            boolean said = !all.isEmpty() && parts.talks.barks.say(citizen, player, parts.past.remark(citizen, all.getFirst()));
            return CommandKit.reply(context, all.isEmpty() ? "%s has nothing to remember" : said ? "%s remembers: %s" : "%s is busy: %s", citizen.getName(),
                    all.isEmpty() ? "" : all.getFirst().occasion());
        })).then(Commands.literal("talk").executes(context -> {
            ICitizenData citizen = CommandKit.citizen(context);
            var player = context.getSource().getPlayerOrException().getUUID();
            if (past.all(citizen, player).isEmpty()) {
                return CommandKit.reply(context, "%s has nothing to remember", citizen.getName());
            }
            past.force(citizen);
            parts.talks.talk.pastAgain(citizen, player);
            return CommandKit.reply(context, "%s will open the next talk with the past", citizen.getName());
        })));
    }
}
