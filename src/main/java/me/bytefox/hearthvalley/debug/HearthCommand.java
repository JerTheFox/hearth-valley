package me.bytefox.hearthvalley.debug;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.client.HearthHoliday;
import me.bytefox.hearthvalley.client.RealHoliday;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * {@code /hvdebug hearth <holiday>} shows a real holiday's fire without touching the computer's date, {@code today} goes
 * back to it. The only part of {@code /hvdebug} the game itself answers: the server doesn't know the player's date.
 */
@EventBusSubscriber(modid = HearthValley.MODID, value = Dist.CLIENT)
public final class HearthCommand {
    private HearthCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var hearth = Commands.literal("hearth").then(Commands.literal("today").executes(context -> show(context.getSource(), null)));
        for (RealHoliday holiday : RealHoliday.values()) {
            hearth.then(Commands.literal(holiday.id()).executes(context -> show(context.getSource(), holiday)));
        }
        event.getDispatcher().register(Commands.literal("hvdebug")
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(hearth));
    }

    private static int show(CommandSourceStack source, RealHoliday holiday) {
        HearthHoliday.ask(holiday);
        RealHoliday now = HearthHoliday.today();
        source.sendSuccess(() -> Component.literal("Hearth: " + (now == null ? "no holiday" : now.id())
                + (holiday == null ? " by the computer's date" : ", until /hvdebug hearth today")
                + (HearthHoliday.holidays() ? "" : ". MineColonies' holidayFeatures is off, so the plain fire stays")), false);
        return 1;
    }
}
