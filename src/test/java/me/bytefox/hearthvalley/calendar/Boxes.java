package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The gift boxes of the scenarios' world, and what only the calendar's package may ask. */
public final class Boxes implements BoxWorld {
    /** Those that stand there, and whether they are closed. */
    public final Map<BlockPos, Boolean> blocks = new HashMap<>();
    public final List<ItemStack> dropped = new ArrayList<>();

    @Override
    public void show(GlobalPos at, boolean full) {
        blocks.computeIfPresent(at.pos(), (pos, before) -> full);
    }

    @Override
    public void vanish(GlobalPos at) {
        blocks.remove(at.pos());
    }

    @Override
    public void drop(GlobalPos at, ItemStack stack) {
        dropped.add(stack);
    }

    @Override
    public HolderLookup.Provider registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static String why(Optional<Component> answer) {
        return answer.map(words -> ((TranslatableContents) words.getContents()).getKey().replace("hearthvalley.box.", "")).orElse("");
    }

    /** As the item does it: why not, or put down. */
    public String place(ExchangeDay day, Level level, BlockPos at, HolidayNote note, Player player) {
        String why = why(day.misplaced(level, at, note, player));
        if (why.isEmpty()) {
            blocks.put(at, false);
            day.placed(level, at, note);
        }
        return why;
    }

    public String put(ExchangeDay day, Level level, BlockPos at, HolidayNote note, Player player, ItemStack stack) {
        return why(day.put(level, at, note, player, stack));
    }

    public String take(ExchangeDay day, Level level, BlockPos at, HolidayNote note, Player player) {
        return why(day.take(level, at, note, player));
    }

    /** The block is gone, whatever did it; whether it goes on as an item. */
    public boolean gone(ExchangeDay day, Level level, BlockPos at, HolidayNote note) {
        blocks.remove(at);
        return day.gone(level, at, note);
    }

    /** Whether the item, or the block at that place, still counts. */
    public static boolean current(ExchangeDay day, HolidayNote note, Level level, BlockPos at) {
        return day.current(note, at == null ? null : GlobalPos.of(level.dimension(), at));
    }

    public static boolean sealed(ExchangeDay day, HolidayNote note) {
        return day.sealed(note);
    }

    /** What the day has kept, as it is saved. */
    public static String kept(ColonyCalendar calendar, IColony colony) {
        return calendar.lastFestival(ColonyKey.of(colony)).save().toString();
    }
}
