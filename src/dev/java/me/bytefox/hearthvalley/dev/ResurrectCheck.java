package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import me.bytefox.hearthvalley.afterlife.AfterlifeData;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.friendship.FriendshipData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The undertaker's work on real MineColonies: a friend dies, and {@code resurrectCivilianData} brings them back, first under
 * their own number, then, with a newcomer in their place, under another, and at last beside a hired namesake. PASS when
 * each time MineColonies' own word is enough for the mod, in the same tick: the friendship is theirs under the number they
 * have now, never the namesake's, and there is no grave and no candle left for them.
 */
final class ResurrectCheck {
    private static final int STEP = 40;

    private final ServerPlayer player;
    private final IColony colony;
    private final List<String> wrong = new ArrayList<>();
    private int friend;
    private String name;
    private CompoundTag body;
    private int ticks;

    private ResurrectCheck(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
        this.friend = LiveRuns.placed;
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        LiveRuns.placeColonist(player, colony);
        return new ResurrectCheck(player, colony)::tick;
    }

    private void tick() {
        ticks++;
        if (ticks == STEP) {
            for (String command : List.of("calendar next", "friendship " + friend + " 70")) {
                player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug " + command);
            }
        } else if (ticks == 2 * STEP) {
            dies();
        } else if (ticks == 3 * STEP) {
            dead();
            comesBack(true);
        } else if (ticks == 4 * STEP) {
            dies();
        } else if (ticks == 5 * STEP) {
            dead();
            ICitizenData newcomer = colony.getCitizenManager().spawnOrCreateCivilian(null, colony.getWorld(), List.of(player.blockPosition()), true);
            LiveRuns.report("a newcomer, {}, has number {}", newcomer.getName(), newcomer.getId());
            check(newcomer.getId() == friend, "the newcomer didn't take the place");
            comesBack(false);
        } else if (ticks == 9 * STEP) {
            // The look round has come by since.
            alive();
            dies();
        } else if (ticks == 10 * STEP) {
            dead();
            hired();
        } else if (ticks == 14 * STEP) {
            // The look round has come by since.
            check(!friendships().contains(key(friend)), "the namesake is taken for the dead one");
            check(kept(AfterlifeData.factory(), AfterlifeData.NAME).contains(name), "no grave beside the namesake");
            comesBack(false);
        } else if (ticks == 18 * STEP) {
            alive();
            LiveRuns.report(wrong.isEmpty() ? "PASS, brought back three times, a friend each time, and a namesake is nobody's friend" : "FAIL: " + wrong);
            LiveRuns.ongoing = null;
        }
    }

    private void dies() {
        ICitizenData citizen = colony.getCitizenManager().getCivilian(friend);
        name = citizen.getName();
        body = (CompoundTag) citizen.serializeNBT(player.registryAccess());
        var colonist = citizen.getEntity().orElseThrow();
        // A placed one takes no damage.
        colonist.die(colonist.damageSources().genericKill());
        LiveRuns.report("{} (number {}) dies", name, friend);
    }

    /** Somebody of the dead one's very name comes in their place. The tavern can't be made to have one: its word is said by hand. */
    private void hired() {
        ICitizenData namesake = colony.getCitizenManager().spawnOrCreateCivilian(null, colony.getWorld(), List.of(player.blockPosition()), true);
        namesake.setName(name);
        IMinecoloniesAPI.getInstance().getEventBus().post(new CitizenAddedModEvent(namesake, CitizenAddedModEvent.CitizenAddedSource.HIRED));
        LiveRuns.report("a namesake, {}, has number {}", namesake.getName(), namesake.getId());
        check(namesake.getId() == friend, "the namesake didn't take the place");
    }

    private void dead() {
        check(colony.getCitizenManager().getCivilian(friend) == null, "still alive");
        check(kept(AfterlifeData.factory(), AfterlifeData.NAME).contains(name), "no grave");
        check(kept(CalendarData.factory(), CalendarData.NAME).contains(name), "not among the departed");
    }

    private void comesBack(boolean ownNumber) {
        ICitizenData back = colony.getCitizenManager().resurrectCivilianData(body, true, colony.getWorld(), player.blockPosition());
        LiveRuns.report("{} is back, number {}", back.getName(), back.getId());
        check(back.getId() == friend == ownNumber, "number " + back.getId());
        String before = key(friend);
        friend = back.getId();
        check(ownNumber || !friendships().contains(before), "a friendship left with the stranger");
        alive();
    }

    private void alive() {
        check(friendships().contains(key(friend)), "the friendship is lost");
        check(!kept(AfterlifeData.factory(), AfterlifeData.NAME).contains(name), "a grave is left");
        check(!kept(CalendarData.factory(), CalendarData.NAME).contains(name), "still among the departed");
    }

    private String key(int citizen) {
        return me.bytefox.hearthvalley.colony.ColonyKey.of(colony).prefix() + citizen + ":" + player.getUUID();
    }

    private String friendships() {
        return kept(FriendshipData.factory(), FriendshipData.NAME);
    }

    private <T extends SavedData> String kept(SavedData.Factory<T> factory, String file) {
        return player.getServer().overworld().getDataStorage().computeIfAbsent(factory, file).save(new CompoundTag(), player.registryAccess()).toString();
    }

    private void check(boolean good, String what) {
        if (!good) {
            wrong.add(what + " at tick " + ticks);
        }
    }
}
