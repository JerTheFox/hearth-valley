package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.colonyEvents.EventStatus;
import com.minecolonies.api.entity.ModEntities;
import com.minecolonies.api.entity.ai.combat.CombatAIStates;
import com.minecolonies.api.entity.ai.statemachine.tickratestatemachine.TickRateStateMachine;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesRaider;
import com.minecolonies.api.entity.mobs.RaiderMobUtils;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.core.colony.eventhooks.citizenEvents.CitizenBornEvent;
import com.minecolonies.core.colony.events.raid.barbarianEvent.BarbarianRaidEvent;
import com.minecolonies.core.colony.events.raid.barbarianEvent.Horde;
import com.minecolonies.core.entity.mobs.aitasks.RaiderMeleeAI;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * What real MineColonies tells the chronicle, server side: a newcomer by its own command, a child with parents out of its log,
 * who grows up, one struck down by a raider, one dead of something else while the raid goes on, a stranger under a dead one's number, one
 * brought back, and a colony founded. {@code chronicle-again} after it on the same world: the same, no more and no less.
 */
final class ChronicleCheck {
    private static final String KEPT = "hearthvalley-live-chronicle.txt";
    /** Longer than the mod's look at the colonies. */
    private static final int STEP = 2 * VillageChronicle.CHECK_TICKS + 20;

    private final ServerPlayer player;
    private final IColony colony;
    private final VillageChronicle chronicle = HearthValley.running().parts().chronicles.chronicle;
    private final List<String> wrong = new ArrayList<>();
    private int ticks;
    private ICitizenData guest;
    private ICitizenData child;
    private BarbarianRaidEvent raid;
    private int fallen;
    private int died;
    private CompoundTag body;

    private ChronicleCheck(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        ChronicleCheck check = new ChronicleCheck(player, colony);
        return LiveRuns.run().endsWith("-again") ? check::again : check::tick;
    }

    private void tick() {
        ticks++;
        // Raiders only stand there: they would kill whom the next steps need.
        player.serverLevel().getAllEntities().forEach(entity -> {
            if (entity instanceof AbstractEntityMinecoloniesRaider raider) {
                raider.setNoAi(true);
            }
        });
        if (ticks % STEP != 0) {
            return;
        }
        switch (ticks / STEP) {
            case 1 -> {
                check(told().equals(List.of("old_village ")), "an old village claims " + told());
                check(chronicle.begins(ColonyKey.of(colony)).orElseThrow().getValue(), "taken for a new one");
                command("hvdebug calendar next");
                guest = comes();
                check(past(guest).equals(List.of("arrived " + guest.getName())), "the newcomer: " + past(guest));
                List<ICitizenData> parents = colony.getCitizenManager().getCitizens().stream().filter(one -> !one.isChild() && one != guest).limit(2).toList();
                child = colony.getCitizenManager().spawnOrCreateCitizen(null, colony.getWorld(), player.blockPosition());
                child.setIsChild(true);
                child.setParents(parents.get(0).getName(), parents.get(1).getName());
                parents.forEach(parent -> parent.addChildren(child.getId()));
                colony.getEventDescriptionManager().addEventDescription(new CitizenBornEvent(player.blockPosition(), child.getName()));
            }
            case 2 -> {
                check(past(child).size() == 1 && past(child).getFirst().startsWith("born " + child.getName() + ", ") && past(child).getFirst().split(", ").length == 3,
                        "the child: " + past(child));
                child.setIsChild(false);
            }
            case 3 -> {
                check(past(child).contains("grew_up " + child.getName()), "who grew up: " + past(child));
                raid();
            }
            case 4 -> {
                ICitizenData stranger = comes();
                LiveRuns.report("{} has number {}", stranger.getName(), stranger.getId());
                check(past(stranger).equals(List.of("arrived " + stranger.getName())), "a stranger's past: " + past(stranger));
                check(past(fallen).size() == 2, "the past of the dead: " + past(fallen));
                ICitizenData back = colony.getCitizenManager().resurrectCivilianData(body, true, colony.getWorld(), player.blockPosition()) instanceof ICitizenData one ? one : null;
                check(back != null && chronicle.person(back).number() == fallen, "brought back as somebody else");
            }
            case 5 -> {
                check(past(fallen).getLast().startsWith("returned "), "brought back: " + past(fallen));
                IColony second = IColonyManager.getInstance().createColony(player.serverLevel(), player.blockPosition().offset(3000, 0, 0), player, "Second", "Caledonia");
                // The player's own click does the two one after another.
                IMinecoloniesAPI.getInstance().getEventBus().post(new ColonyCreatedModEvent(second));
                check(second != null && chronicle.season(ColonyKey.of(second), 1, 0).entries().stream().anyMatch(entry -> entry.kind().id().equals("founded")),
                        "a new colony has no founding: " + second);
                over(raid);
            }
            case 6 -> {
                List<String> told = told();
                LiveRuns.report("the village: {}", told);
                check(told.stream().map(line -> line.substring(0, line.indexOf(' '))).toList().equals(List.of("old_village", "died_raid", "died", "returned")), "the village has " + told);
                command("hvdebug chronicle");
                command("hvdebug chronicle former " + died);
                long longest = 0;
                for (int i = 0; i < 100; i++) {
                    long from = System.nanoTime();
                    chronicle.look(colony);
                    longest = Math.max(longest, System.nanoTime() - from);
                }
                LiveRuns.report("the longest of a hundred looks at {} colonists: {} ms", colony.getCitizenManager().getCitizens().size(), longest / 1e6);
                keep();
            }
            case 7 -> end();
            default -> {
            }
        }
    }

    /** One falls to a raider, another to something else beside them. */
    private void raid() {
        ICitizenData other = comes();
        raid = begin(player, colony);
        fallen = chronicle.person(guest).number();
        died = chronicle.person(other).number();
        body = (CompoundTag) guest.serializeNBT(player.registryAccess());
        String unhurt = strike(raid, guest);
        if (unhurt != null) {
            // Nobody to bring back: the next steps would only bring the server down.
            check(false, unhurt);
            end();
            return;
        }
        LivingEntity beside = other.getEntity().orElseThrow();
        beside.die(beside.damageSources().genericKill());
        check(past(fallen).getLast().startsWith("died_raid"), "who fell in the raid: " + past(fallen));
        check(past(died).getLast().startsWith("died "), "who didn't: " + past(died));
    }

    /**
     * A raid with its chief there at once. The horde has room for one chief and one archer, and MineColonies removes whoever
     * comes over that; its own raiders come with the colony's next slow tick, up to 500 ticks later, and take that room.
     */
    static BarbarianRaidEvent begin(ServerPlayer player, IColony colony) {
        BarbarianRaidEvent raid = new BarbarianRaidEvent(colony);
        raid.setSpawnPoint(player.blockPosition());
        raid.setHorde(new Horde(1));
        raid.setStatus(EventStatus.PROGRESSING);
        colony.getEventManager().addEvent(raid);
        RaiderMobUtils.spawn(ModEntities.CHIEFBARBARIAN, 1, player.blockPosition(), player.level(), colony, raid.getID());
        return raid;
    }

    /** The raid's chief strikes the colonist down with MineColonies' own blow. Null if they died of it, or what went wrong. */
    static String strike(BarbarianRaidEvent raid, ICitizenData citizen) {
        if (!(raid.getEntities().stream().findFirst().orElse(null) instanceof AbstractEntityMinecoloniesRaider raider)) {
            return "no raider came";
        }
        AbstractEntityCitizen victim = citizen.getEntity().orElse(null);
        if (victim == null) {
            return citizen.getName() + " isn't there to be struck";
        }
        Blow blow = new Blow(raider);
        int blows = 0;
        for (; blows < 1000 && victim.isAlive(); blows++) {
            victim.invulnerableTime = 0;
            blow.doAttack(victim);
        }
        LiveRuns.report("{} struck {} {} times", raider.getName().getString(), citizen.getName(), blows);
        return victim.isAlive() ? "the raider's blows didn't kill" : null;
    }

    static void over(BarbarianRaidEvent raid) {
        raid.setStatus(EventStatus.CANCELED);
        List.copyOf(raid.getEntities()).forEach(Entity::discard);
    }

    /** What a raider does to whom they have reached; the state machine only holds what is never ticked. */
    private static final class Blow extends RaiderMeleeAI<AbstractEntityMinecoloniesRaider> {
        Blow(AbstractEntityMinecoloniesRaider raider) {
            super(raider, new TickRateStateMachine<>(CombatAIStates.NO_TARGET, problem -> {
                throw problem;
            }));
        }

        @Override
        protected void doAttack(LivingEntity target) {
            super.doAttack(target);
        }
    }

    private void again() {
        ticks++;
        if (ticks == STEP) {
            try {
                List<String> before = Files.readAllLines(player.getServer().getServerDirectory().resolve(KEPT));
                check(before.equals(all()), "after the restart " + all() + " instead of " + before);
                LiveRuns.report("{} lines kept", before.size());
            } catch (IOException e) {
                check(false, "nothing to compare with: " + e);
            }
            command("hvdebug chronicle");
        } else if (ticks == 2 * STEP) {
            end();
        }
    }

    private void end() {
        LiveRuns.report(wrong.isEmpty() ? "PASS" : "FAIL: " + wrong);
        LiveRuns.ongoing = null;
    }

    private void keep() {
        try {
            Files.write(player.getServer().getServerDirectory().resolve(KEPT), all());
        } catch (IOException e) {
            check(false, "couldn't be kept: " + e);
        }
    }

    /** By MineColonies' own command, which tells the mods of it. */
    private ICitizenData comes() {
        Set<ICitizenData> before = new HashSet<>(colony.getCitizenManager().getCitizens());
        command("minecolonies citizens spawnNew " + colony.getID());
        return colony.getCitizenManager().getCitizens().stream().filter(one -> !before.contains(one)).findFirst().orElseThrow();
    }

    private void command(String command) {
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    /** The village's season now, and the past of everyone it knows. */
    private List<String> all() {
        List<String> all = new ArrayList<>(told());
        for (int number = 1; number < 100; number++) {
            int one = number;
            chronicle.person(ColonyKey.of(colony), one).ifPresent(person -> all.add(one + " " + person.name() + ": " + past(one)));
        }
        return all;
    }

    private List<String> told() {
        return chronicle.season(ColonyKey.of(colony), 1, 0).entries().stream().map(this::line).toList();
    }

    private List<String> past(ICitizenData citizen) {
        return past(chronicle.person(citizen).number());
    }

    private List<String> past(int number) {
        return chronicle.past(ColonyKey.of(colony), number, player.getUUID()).stream().map(one -> line(one.entry())).toList();
    }

    private String line(Entry entry) {
        return entry.kind().id() + " " + entry.people().stream().map(number -> chronicle.person(ColonyKey.of(colony), number).orElseThrow().name())
                .collect(Collectors.joining(", "));
    }

    private void check(boolean good, String what) {
        if (!good) {
            wrong.add(what + " at tick " + ticks);
        }
    }
}
