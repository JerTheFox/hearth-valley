package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.ai.combat.threat.IThreatTableEntity;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.colony.jobs.AbstractJobGuard;
import com.minecolonies.core.entity.ai.workers.guard.AbstractEntityAIGuard;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.events.ModEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;

/**
 * A guard who is the player's friend, on MineColonies' own AI: a wolf and a goat hurt the player and are never the
 * guard's target, then a husk joins them and the guard keeps hitting it. After that every trade in the colony writes with its
 * first two special presents and the client takes them all: signed, and with one known enchantment at most.
 */
final class CareCheck {
    /** The client takes every letter's present once it hears this. */
    static final String LETTERS = "hv-live-letters|";
    /** How long each of the animals bites, in ticks: longer than the mod waits for the guard's answer. */
    private static final int ANIMAL = 160;
    private static final int MONSTER = 600;
    /** The first fight is forgotten and the client speaks Russian before the second one, for the guard's line. */
    private static final int BETWEEN = 400;
    private static final int SECOND = 300;
    private static final int TAKING = 200;
    private static final int LOADING = 2400;

    private final ServerPlayer player;
    private final List<ICitizenData> guards;
    private final IColony colony;
    private final List<String> failures = new ArrayList<>();
    private final Map<String, Integer> targets = new TreeMap<>();
    private final List<Mob> enemies = new ArrayList<>();
    private int cared;
    /** Ticks until the picture of the line over the hotbar. */
    private int picture;
    private int hits;
    private float health;
    private int bites;
    private int unready;
    private int ticks;
    private int waited;
    private int letters;

    private CareCheck(ServerPlayer player, IColony colony, List<ICitizenData> guards) {
        this.player = player;
        this.colony = colony;
        this.guards = guards;
        ModEvents.BUS.on(ColonistCared.class, event -> {
            if (event.kind().equals(ColonistCared.DEFEND)) {
                cared++;
                picture = 10;
            }
        });
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        List<ICitizenData> guards = colony.getCitizenManager().getCitizens().stream()
                .filter(c -> c.getJob() != null && c.getJob().isGuard() && c.getWorkBuilding() != null).limit(1).toList();
        if (guards.isEmpty()) {
            LiveRuns.report("FAIL, no guard in the colony");
            return () -> { };
        }
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "time set day");
        // The tower is far from the town hall: the guard loads once the player is there.
        var tower = guards.get(0).getWorkBuilding().getPosition();
        player.teleportTo(tower.getX() + 0.5, tower.getY() + 1, tower.getZ() + 0.5);
        CareCheck check = new CareCheck(player, colony, guards);
        return check::tick;
    }

    private void tick() {
        ICitizenData guard = guards.get(0);
        if (ticks == 0) {
            // Ready to fight: loaded, awake, fed, armed and through the preparations of a guard who has just loaded.
            if (body(guard) != null && waited++ % 20 == 0) {
                arm(guard, waited == 1);
            }
            if (body(guard) == null || guard.isAsleep() || !state(guard).equals("NO_TARGET")) {
                if (++unready == LOADING) {
                    LiveRuns.report("FAIL, guard {} didn't get ready: {}, waits for {}", guard.getName(), state(guard),
                            guard.getWorkBuilding().getOpenRequestsOfType(guard.getId(), com.google.common.reflect.TypeToken.of(
                                    com.minecolonies.api.colony.requestsystem.requestable.IRequestable.class)).stream()
                                    .map(request -> request.getShortDisplayString().getString()).toList());
                    LiveRuns.done();
                }
                return;
            }
            LiveRuns.report("guard {}, {}, ready after {} ticks", guard.getName(), guard.getJob().getJobRegistryEntry().getKey(), unready);
        }
        int time = ticks++;
        if (picture > 0 && --picture == 0) {
            tell("shot:guard-" + cared);
        }
        if (time == 0) {
            tell("lang:en_us");
            command("gamerule doMobSpawning false");
            command("hvdebug friendship " + guard.getId() + " 100");
            // The world is played in creative mode, where nothing hurts.
            player.setGameMode(GameType.SURVIVAL);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, -1, 4));
            spawn(EntityType.WOLF);
        } else if (time == ANIMAL) {
            animals();
            spawn(EntityType.GOAT);
        } else if (time == 2 * ANIMAL) {
            animals();
            // The animals stay and go on biting: they must not keep the guard from the monster.
            spawn(EntityType.HUSK);
        } else if (time == 2 * ANIMAL + MONSTER) {
            animals();
            monster();
            tell("lang:ru_ru");
        } else if (time == 2 * ANIMAL + MONSTER + BETWEEN) {
            spawn(EntityType.HUSK);
        } else if (time == 2 * ANIMAL + MONSTER + BETWEEN + SECOND) {
            if (cared != 2) {
                failures.add(" the second fight was credited " + (cared - 1) + " times");
            }
            enemies.forEach(Mob::discard);
            enemies.clear();
            letters();
        } else if (time == 2 * ANIMAL + MONSTER + BETWEEN + SECOND + TAKING) {
            presents();
            LiveRuns.report(failures.isEmpty() ? "PASS, the friend-guard leaves animals alone and fights the monster, special presents come signed"
                    : "FAIL," + String.join(";", failures));
            LiveRuns.done();
        }
        if (!enemies.isEmpty()) {
            if (time % 20 == 10) {
                bite();
            }
            watch();
        }
    }

    private void tell(String what) {
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal(HelpView.TELL + what));
    }

    /** Whatever the kind of guard, they have something to fight with, and what they asked for is given, as a player would. */
    private static void arm(ICitizenData guard, boolean first) {
        for (ItemStack arms : List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BOW), new ItemStack(Items.SHIELD))) {
            boolean asked = guard.getWorkBuilding().overruleNextOpenRequestOfCitizenWithStack(guard, arms.copy());
            if (first) {
                net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(guard.getInventory(), arms, false);
            }
            if (asked) {
                LiveRuns.report("{} asked for a {} and has it", guard.getName(), arms.getItem());
            }
        }
        guard.setSaturation(20);
    }

    private static String state(ICitizenData guard) {
        return guard.getJob() instanceof AbstractJobGuard<?> job && job.getWorkerAI() instanceof AbstractEntityAIGuard<?, ?> ai
                ? String.valueOf(ai.getState()) : "no AI";
    }

    private void spawn(EntityType<? extends Mob> type) {
        AbstractEntityCitizen body = body(guards.get(0));
        Mob enemy = type.create(player.serverLevel());
        enemy.setNoAi(true);
        enemy.setPersistenceRequired();
        enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        enemy.setHealth(1000);
        var place = body == null ? player.position() : body.position();
        enemy.moveTo(place.x, place.y, place.z, 0, 0);
        player.serverLevel().addFreshEntity(enemy);
        enemies.add(enemy);
        LiveRuns.report("a {} bites the player; MineColonies lets the guard fight it: {}, the guard is {}", name(enemy),
                body == null ? "?" : AbstractEntityAIGuard.isAttackableTarget(body, enemy), state(guards.get(0)));
    }

    private void bite() {
        AbstractEntityCitizen body = body(guards.get(0));
        if (body != null && body.distanceTo(player) > 8) {
            player.teleportTo(body.getX() + 2, body.getY(), body.getZ());
        }
        for (Mob enemy : enemies) {
            player.invulnerableTime = 0;
            bites += player.hurt(player.damageSources().mobAttack(enemy), 1) ? 1 : 0;
        }
    }

    private void watch() {
        AbstractEntityCitizen body = body(guards.get(0));
        if (body == null) {
            return;
        }
        if (body.getTarget() != null) {
            targets.merge("target " + name(body.getTarget()), 1, Integer::sum);
        }
        for (Mob enemy : enemies) {
            if (body instanceof IThreatTableEntity threats && threats.getThreatTable().getThreatFor(enemy) > 0) {
                targets.merge("listed " + name(enemy), 1, Integer::sum);
            }
        }
        float now = enemies.get(enemies.size() - 1).getHealth();
        if (now < health) {
            hits++;
        }
        health = now;
    }

    private void animals() {
        LiveRuns.report("{} bites landed; ticks with a target or on the list {}, credited {}", bites, targets, cared);
        if (bites == 0) {
            failures.add(" nothing hurt the player");
        }
        for (Mob enemy : enemies.subList(0, Math.min(2, enemies.size()))) {
            if (targets.containsKey("target " + name(enemy)) || targets.containsKey("listed " + name(enemy))) {
                failures.add(" the guard went for the " + name(enemy));
            }
        }
        if (enemies.size() < 3 && cared > 0) {
            failures.add(" the guard is thanked for an animal");
        }
    }

    private void monster() {
        Mob husk = enemies.get(2);
        LiveRuns.report("husk: hit {} times, health left {}, the guard is {}", hits, husk.getHealth(), state(guards.get(0)));
        if (!targets.containsKey("target husk") || hits < 3 || cared != 1) {
            failures.add(" the guard didn't fight the husk as they should");
        }
        enemies.forEach(Mob::discard);
        enemies.clear();
    }

    /** The first two special presents of each trade in the colony. */
    private void letters() {
        player.getInventory().clearContent();
        Set<String> trades = new HashSet<>();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            if (citizen.getJob() != null && !citizen.isChild() && trades.add(citizen.getJob().getJobRegistryEntry().getKey().getPath())) {
                for (int number = 1; number <= 2; number++) {
                    letters++;
                    LiveRuns.report("{}: {}", citizen.getJob().getJobRegistryEntry().getKey().getPath(), command("hvdebug letter " + citizen.getId() + " special"));
                }
            }
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal(LETTERS));
    }

    private void presents() {
        int enchanted = 0;
        int got = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.isEmpty()) {
                continue;
            }
            got++;
            var enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
            LiveRuns.report("taken from a letter: {} x{} {}", stack.getItem(), stack.getCount(), enchantments.entrySet().stream()
                    .map(e -> e.getKey().getRegisteredName() + " " + e.getIntValue()).toList());
            enchanted += enchantments.isEmpty() ? 0 : 1;
            if (enchantments.size() > 1 || enchantments.entrySet().stream().anyMatch(e -> e.getIntValue() > 2 || e.getKey().is(EnchantmentTags.CURSE)
                    || e.getKey().is(Enchantments.MENDING))) {
                failures.add(" more than one weak enchantment on " + stack.getItem());
            }
            if (!stack.has(DataComponents.LORE) || stack.get(DataComponents.LORE).lines().size() < 2) {
                failures.add(" " + stack.getItem() + " isn't signed");
            }
        }
        LiveRuns.report("{} letters written, {} stacks taken, {} enchanted", letters, got, enchanted);
        if (got != letters || enchanted == 0) {
            failures.add(" " + got + " presents of " + letters + " letters came, " + enchanted + " enchanted");
        }
    }

    private static AbstractEntityCitizen body(ICitizenData guard) {
        return guard.getEntity().orElse(null);
    }

    private static String name(net.minecraft.world.entity.LivingEntity enemy) {
        return enemy.getType().toShortString();
    }

    private String command(String command) {
        return EffectsCheck.command(player, command);
    }
}
