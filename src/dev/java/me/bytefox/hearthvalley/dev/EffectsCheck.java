package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.ServerSettings;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.voice.Barks;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;

/**
 * Colony life on real colonists, server side: at cohesion 65 everyone walks 5 % faster and a friend more, at 64 the
 * colony is MineColonies' own; at 39 everyone walks 3 % slower and learns 5 % less, at 40 they don't, before and after;
 * a finished building is a reason to praise its builder. The server starts with the 0.4.0
 * settings the script put there ({@code penalties}, an edited {@code cohesion.json}): the rest of them must still hold.
 */
final class EffectsCheck {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "colony_life");
    /** Longer than the ten seconds between the mod's looks at a colony. */
    private static final int WAIT = 260;
    /** The colony faster, as usual, slower below 40 and as usual again; up to 40 two in it are upset with the mayor. */
    private static final int[] STAGES = {65, 40, 39, 40};
    /** How long one walks along the path, and from when they go at full speed. */
    private static final int WALK = 100;
    private static final int FULL_SPEED = 30;
    private static final double EARNED = 3;
    private static final Pattern COHESION = Pattern.compile("cohesion (\\d+)");
    /** The colonist's own share in the answer of {@code bonus}. */
    private static final Pattern XP = Pattern.compile("theirs Effect\\[[^]]*xp=(-?[\\d.E-]+)");

    private final ServerPlayer player;
    private final IColony colony;
    private final List<ICitizenData> grownUps;
    private final ICitizenData stranger;
    private final ICitizenData friend;
    private final List<String> failures = new ArrayList<>();
    /** The two with a grudge while the colony is low, none before. */
    private List<ICitizenData> upset = List.of();
    private final List<Double> paces = new ArrayList<>();
    private final List<Double> steps = new ArrayList<>();
    private BlockPos path;
    private double lastX;
    private double experience;
    private int ticks;

    private EffectsCheck(ServerPlayer player, IColony colony, List<ICitizenData> grownUps, ICitizenData stranger, ICitizenData friend) {
        this.player = player;
        this.colony = colony;
        this.grownUps = grownUps;
        this.stranger = stranger;
        this.friend = friend;
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        List<ICitizenData> grownUps = colony.getCitizenManager().getCitizens().stream().filter(c -> !c.isChild()).toList();
        List<ICitizenData> loaded = grownUps.stream().filter(c -> c.getEntity().isPresent()).toList();
        if (loaded.size() < 2) {
            LiveRuns.report("FAIL, {} colonists loaded", loaded.size());
            return () -> { };
        }
        return new EffectsCheck(player, colony, grownUps, loaded.get(0), loaded.get(1))::tick;
    }

    private void tick() {
        switch (ticks++) {
            case 0 -> {
                settings();
                setCohesion(65);
            }
            case WAIT -> {
                modifiers("at 65", 65, 0.05, 0.05 + 0.06, 0.05);
                setCohesion(64);
            }
            case 2 * WAIT -> {
                modifiers("at 64", 64, 0, 0.06, 0);
                building();
                stage(0);
            }
            default -> work(ticks - 1 - 2 * WAIT);
        }
    }

    private void stage(int number) {
        upset = STAGES[number] > 40 ? List.of() : grownUps.stream().filter(one -> one != stranger && one != friend).limit(2).toList();
        setCohesion(STAGES[number]);
    }

    /** What the colonist's attribute is at this cohesion, over the usual. */
    private static double share(int cohesion) {
        return cohesion >= 65 ? 0.05 : cohesion < 40 ? -0.03 : 0;
    }

    /** Each of {@link #STAGES}: a wait for the mod to look, then a walk and some experience, and a wait for the next look. */
    private void work(int since) {
        int stage = since / (2 * WAIT);
        int cohesion = STAGES[stage];
        int now = since % (2 * WAIT) - WAIT;
        if (now == 0) {
            modifiers("at " + cohesion, cohesion, share(cohesion), share(cohesion) + 0.06, Math.max(0, share(cohesion)));
            experience = earn();
            path();
        } else if (now > 0 && now <= WALK) {
            walk(now);
        } else if (now == WAIT - 1) {
            learned(cohesion);
            if (stage + 1 < STAGES.length) {
                // The next stage begins with the next tick.
                stage(stage + 1);
                return;
            }
            paces();
            LiveRuns.report(failures.isEmpty() ? "PASS, old settings load, colony life starts at 65, below 40 the colony is slower, a finished building is a reason to praise"
                    : "FAIL," + String.join(";", failures));
            LiveRuns.done();
        }
    }

    /**
     * A mob's pace goes by the square of its speed attribute: {@code Mob.setSpeed} sets both how strongly it pushes
     * forward and how much that push is worth. So 3 % off the attribute is about 6 % off the way they make.
     */
    private void paces() {
        double usual = paces.get(1);
        for (int i = 0; i < STAGES.length; i++) {
            double pace = paces.get(i) / usual;
            LiveRuns.report("at {}: {} makes {} of the usual way, the attribute is {} of the usual", STAGES[i], stranger.getName(), pace, 1 + share(STAGES[i]));
            if (Math.abs(pace - Math.pow(1 + share(STAGES[i]), 2)) > 0.003) {
                failures.add(" the pace at " + STAGES[i] + ": " + pace);
            }
        }
    }

    /** A straight stone path over the roofs, and the stranger at its start. */
    private void path() {
        var level = player.serverLevel();
        path = player.blockPosition().atY(Math.min(level.getMaxBuildHeight() - 10, player.blockPosition().getY() + 60));
        BlockPos.betweenClosed(path.offset(-3, -1, -3), path.offset(40, -1, 3)).forEach(at -> level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState()));
        AbstractEntityCitizen body = stranger.getEntity().orElseThrow();
        body.teleportTo(path.getX() + 0.5, path.getY(), path.getZ() + 0.5);
        lastX = body.getX();
        steps.clear();
    }

    /** They only ever want to go along the path, whatever their work tells them. */
    private void walk(int now) {
        AbstractEntityCitizen body = stranger.getEntity().orElse(null);
        if (body == null) {
            failures.add(" the one who walks is gone");
            return;
        }
        if (now > FULL_SPEED) {
            steps.add(body.getX() - lastX);
        }
        lastX = body.getX();
        body.getNavigation().stop();
        body.getMoveControl().setWantedPosition(body.getX() + 5, path.getY(), path.getZ() + 0.5, 1);
        if (now == WALK) {
            List<Double> sorted = steps.stream().sorted().toList();
            double pace = sorted.get(sorted.size() / 2);
            paces.add(pace);
            LiveRuns.report("{} walks {} blocks a tick (from {} to {}), {} blocks in all", stranger.getName(), pace, sorted.getFirst(), sorted.getLast(),
                    body.getX() - path.getX() - 0.5);
        }
    }

    private ICitizenData worker() {
        return grownUps.stream().filter(one -> ColonyLife.mainSkill(one) != null).findFirst().orElseThrow();
    }

    private double skill() {
        return worker().getCitizenSkillHandler().getSkills().get(ColonyLife.mainSkill(worker())).getExperience();
    }

    /** Gives a worker some experience in their main skill; returns what they have then. */
    private double earn() {
        double before = skill();
        worker().getCitizenSkillHandler().addXpToSkill(ColonyLife.mainSkill(worker()), EARNED, worker());
        LiveRuns.report("{} earns experience: {} -> {}", worker().getName(), before, skill());
        if (Math.abs(skill() - before - EARNED) > 1e-6) {
            failures.add(" the experience given by hand isn't " + EARNED);
        }
        return skill();
    }

    private void learned(int cohesion) {
        double share = (skill() - experience) / EARNED;
        double own = Double.NaN;
        Matcher theirs = XP.matcher(command("hvdebug bonus " + worker().getId()));
        if (theirs.find()) {
            own = Double.parseDouble(theirs.group(1));
        }
        LiveRuns.report("at {}: the mod added {} of what {} earned, {} by their bonus", cohesion, share, worker().getName(), own);
        if (!(Math.abs(share - own) < 0.005)) {
            failures.add(" learning at " + cohesion + ": " + share + " for " + own);
        }
    }

    /** The 0.4.0 settings: what the script changed in them holds, and the old cohesion file isn't read. */
    private void settings() {
        boolean kept = ServerSettings.BARKS.get() == Barks.Frequency.RARE && !ServerSettings.LETTERS.get() && ServerSettings.BONUSES.get();
        LiveRuns.report("old server settings: barks {}, letters {}, bonuses {}, strength {}", ServerSettings.BARKS.get(), ServerSettings.LETTERS.get(),
                ServerSettings.BONUSES.get(), ServerSettings.BONUS_STRENGTH.get());
        // The edited file says base 20; the mod's own numbers start at 45.
        friendships(0);
        int cohesion = cohesion();
        String log = read(Path.of("logs", "latest.log"));
        boolean warned = log.contains("cohesion.json is for another formula");
        LiveRuns.report("old cohesion.json: cohesion {} with nobody close to the mayor, warned {}, the edited file untouched {}", cohesion, warned,
                read(Path.of("config", "hearthvalley", "content", "cohesion.json")).contains("\"base\": 20"));
        if (!kept || !warned || cohesion < 45) {
            failures.add(" the old settings didn't load as they should");
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            return "";
        }
    }

    /** Everyone but the stranger as close to the player as it takes for exactly this cohesion; the friend is their best friend. */
    private void setCohesion(int wanted) {
        for (int rapport = 0; rapport <= 100; rapport++) {
            friendships(rapport);
            if (cohesion() == wanted) {
                LiveRuns.report("cohesion {} with the others at rapport {}, {} at 0, {} at 100", wanted, rapport, stranger.getName(), friend.getName());
                return;
            }
        }
        failures.add(" no friendships give cohesion " + wanted + ", the last was " + cohesion());
    }

    private void friendships(int rapport) {
        for (ICitizenData citizen : grownUps) {
            int theirs = upset.contains(citizen) ? -30 : citizen == stranger ? 0 : citizen == friend && (rapport > 0 || !upset.isEmpty()) ? 100 : rapport;
            command("hvdebug friendship " + citizen.getId() + " " + theirs);
        }
    }

    private int cohesion() {
        Matcher value = COHESION.matcher(command("hvdebug cohesion"));
        return value.find() ? Integer.parseInt(value.group(1)) : -1;
    }

    private void modifiers(String when, int cohesion, double strangers, double friends, double guards) {
        int now = cohesion();
        double walk = modifier(stranger, Attributes.MOVEMENT_SPEED);
        double close = modifier(friend, Attributes.MOVEMENT_SPEED);
        LiveRuns.report("{}: cohesion {}; {} walks {} faster, {} {}", when, now, stranger.getName(), walk, friend.getName(), close);
        for (ICitizenData guard : grownUps) {
            if (guard.getJob() != null && guard.getJob().isGuard() && guard.getEntity().isPresent()) {
                double health = modifier(guard, Attributes.MAX_HEALTH);
                LiveRuns.report("{}: guard {} has {} more health", when, guard.getName(), health);
                if (Math.abs(health - guards) > 1e-6) {
                    failures.add(" a guard's health " + when + ": " + health);
                }
            }
        }
        LiveRuns.report("{}: {}", when, command("hvdebug bonus " + stranger.getId()));
        if (now != cohesion || Math.abs(walk - strangers) > 1e-6 || Math.abs(close - friends) > 1e-6) {
            failures.add(" walking " + when + ": " + walk + " and " + close + " at cohesion " + now);
        }
    }

    /** What the mod adds to the colonist's attribute; 0 without its modifier. */
    private static double modifier(ICitizenData citizen, Holder<Attribute> attribute) {
        return citizen.getEntity().map(body -> body.getAttribute(attribute)).map(instance -> instance.getModifier(ID))
                .map(modifier -> modifier.amount()).orElse(0.0);
    }

    /** MineColonies' own event for a finished building, posted by hand: a real one takes a builder hours. */
    private void building() {
        IBuilding hut = colony.getServerBuildingManager().getBuildings().values().stream()
                .filter(b -> b.getBuildingType().getRegistryName().getPath().equals("builder") && !b.getAllAssignedCitizen().isEmpty())
                .findFirst().orElse(null);
        if (hut == null) {
            failures.add(" no builder in the colony");
            return;
        }
        ICitizenData builder = hut.getAllAssignedCitizen().iterator().next();
        WorkOrderBuilding order = WorkOrderBuilding.create(WorkOrderType.UPGRADE, hut);
        order.setClaimedBy(hut.getPosition());
        String before = command("hvdebug occasions " + builder.getId());
        IMinecoloniesAPI.getInstance().getEventBus().post(new BuildingConstructionModEvent(hut, order));
        String after = command("hvdebug occasions " + builder.getId());
        LiveRuns.report("a finished building (event posted by hand): {} -> {}", before, after);
        if (before.contains("built") || !after.contains("built")) {
            failures.add(" no reason to praise the builder");
        }
    }

    /** Runs a command as the player and returns what it answered. */
    private String command(String command) {
        return command(player, command);
    }

    static String command(ServerPlayer player, String command) {
        StringBuilder answer = new StringBuilder();
        CommandSource listener = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                answer.append(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withSource(listener), command);
        return answer.toString();
    }
}
