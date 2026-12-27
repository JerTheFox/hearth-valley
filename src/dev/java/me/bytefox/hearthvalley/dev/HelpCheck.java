package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.events.ModEvents;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * HV-13 check, server side: every kind of help after a real blow, poison, hunger and worn armour, an effect after a
 * fight, kind words, and a close friend's cheer after a talk. One friend stands by the player and takes the job each scene
 * needs; a scene begins with the care reset, so any of them can be played alone, and one that fails doesn't stop the rest. {@code help-again} goes on after a restart: the wait is kept.
 * {@link HelpView} takes the pictures, in both languages.
 */
final class HelpCheck {
    private static final int PATIENCE = 700;
    /** Longer than the quiet a friend waits for. */
    private static final int NOBODY = 500;
    private static final int PICTURE = 15;
    private static final int WORDS = 90;
    private static final int OVER = 200;

    private record Scene(String name, String job, String kind, Runnable trouble) {
    }

    private final ServerPlayer player;
    private final IColony colony;
    private final ICitizenData friend;
    private final Map<String, List<String>> failures = new LinkedHashMap<>();
    private final List<String> passed = new ArrayList<>();
    private final List<Scene> scenes = new ArrayList<>();
    private final boolean again = LiveRuns.run().equals("help-again");
    private IJob<?> role;
    private final net.minecraft.world.phys.Vec3 place;
    private final float yaw;
    private int scene;
    private int time;
    private int helpedAt = -1;
    private String kind = "";
    /** The client is still at what it was told. */
    private static boolean waiting;
    /** What went wrong at the client, empty for nothing. */
    private static String trouble = "";

    private HelpCheck(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
        yaw = player.getYRot();
        double angle = Math.toRadians(yaw);
        // The fence of the town hall is on the right.
        place = player.position().add(Math.cos(angle) * 3, 0, Math.sin(angle) * 3);
        friend = colony.getCitizenManager().getCitizens().stream().filter(c -> !c.isChild() && c.getJob() != null && !c.getJob().isGuard()
                && (again || c.getEntity().isPresent())).findFirst().orElse(null);
        ModEvents.BUS.on(ColonistCared.class, cared -> {
            if (helpedAt < 0) {
                helpedAt = time;
                kind = cared.kind();
            }
        });
        if (again) {
            scenes.add(new Scene("wait", "healer", "", () -> bitten(8)));
            LiveRuns.known("wait");
            return;
        }
        scenes.add(new Scene("bandage", "builder", "bandage", () -> bitten(8)));
        scenes.add(new Scene("heal", "healer", "heal", () -> bitten(8)));
        scenes.add(new Scene("potion", "alchemist", "potion", () -> bitten(8)));
        scenes.add(new Scene("cure", "beekeeper", "cure", () -> player.addEffect(new MobEffectInstance(MobEffects.POISON, 1200))));
        scenes.add(new Scene("wither", "healer", "cure", () -> player.addEffect(new MobEffectInstance(MobEffects.WITHER, 800))));
        scenes.add(new Scene("food", "cook", "food", () -> {
            bitten(13);
            player.setHealth(20);
            player.getFoodData().setFoodLevel(6);
        }));
        scenes.add(new Scene("repair", "blacksmith", "repair", () -> {
            bitten(13);
            player.setHealth(20);
            ItemStack worn = new ItemStack(Items.IRON_CHESTPLATE);
            worn.setDamageValue(worn.getMaxDamage() / 2);
            player.setItemSlot(EquipmentSlot.CHEST, worn);
        }));
        scenes.add(new Scene("words", "enchanter", "sympathy", this::fought));
        scenes.add(new Scene("boost-builder", "builder", "boost", this::fought));
        scenes.add(new Scene("boost-miner", "miner", "boost", this::fought));
        // A guard's job can't be played without a tower.
        scenes.add(new Scene("cheer", "deliveryman", "", () -> tell("talk:" + friend.getId())));
        // The wait this one leaves is what help-again looks for.
        scenes.add(new Scene("last", "builder", "bandage", () -> bitten(8)));
        scenes.forEach(one -> LiveRuns.known(one.name()));
        scenes.removeIf(one -> !LiveRuns.wanted(one.name()));
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        HelpCheck check = new HelpCheck(player, colony);
        if (check.friend == null) {
            LiveRuns.report("FAIL, no working colonist loaded");
            return () -> { };
        }
        check.command("gamerule doMobSpawning false");
        check.command("gamerule naturalRegeneration false");
        check.command("gamerule doDaylightCycle false");
        check.command("time set day");
        check.command("effect clear @s");
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        // The dice for a cheer are always lucky here.
        Dice.use(new Random() {
            @Override
            public int nextInt(int bound) {
                return bound == 3 ? 0 : super.nextInt(bound);
            }
        });
        if (!check.again) {
            // The copied world has had its talks and praise lately: more than a week later they count again.
            check.command("time add 192000");
        }
        for (ICitizenData one : colony.getCitizenManager().getCitizens()) {
            check.command("hvdebug friendship " + one.getId() + " " + (one == check.friend ? 70 : 0));
        }
        check.tell("lang:en_us");
        return check::tick;
    }

    private void tick() {
        keep();
        if (role != null) {
            play();
        }
        if (waiting) {
            return;
        }
        if (!trouble.isEmpty()) {
            fail(trouble);
            trouble = "";
        }
        if (scene == scenes.size()) {
            Dice.use(null);
            LiveRuns.result(passed, failures);
            LiveRuns.done();
            return;
        }
        Scene now = scenes.get(scene);
        try {
            play(now);
        } catch (RuntimeException e) {
            fail("broke off: " + e);
            next();
        }
        time++;
    }

    private void play(Scene now) {
        String name = now.name();
        if (time == 0) {
            begin(now);
        }
        if (name.equals("cheer")) {
            cheer(name);
        } else if (again) {
            if (time == NOBODY) {
                String status = command("hvdebug care");
                LiveRuns.report("{}: {} is {} blocks away, helped '{}', {}", name, friend.getName(),
                        friend.getEntity().map(body -> body.distanceTo(player)).orElse(-1f), kind, status);
                if (helpedAt >= 0 && !kind.equals("sympathy") || status.contains("next help in 0 s")) {
                    fail("the wait was lost");
                }
                next();
            }
        } else {
            help(now, name);
        }
    }

    private void fail(String what) {
        failures.computeIfAbsent(scenes.get(Math.min(scene, scenes.size() - 1)).name(), name -> new ArrayList<>()).add(what);
    }

    private void begin(Scene now) {
        if (!again) {
            command("hvdebug care reset");
        }
        player.removeAllEffects();
        player.setHealth(20);
        player.getFoodData().setFoodLevel(20);
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        JobEntry job = IMinecoloniesAPI.getInstance().getJobRegistry().get(ResourceLocation.fromNamespaceAndPath("minecolonies", now.job()));
        role = job.produceJob(friend);
        play();
        helpedAt = -1;
        kind = "";
        now.trouble().run();
        stand();
        LiveRuns.report("{}: {} is a {}; {}", now.name(), friend.getName(), friend.getJob().getJobRegistryEntry().getKey(), state());
    }

    private void help(Scene now, String name) {
        if (helpedAt < 0) {
            if (time == PATIENCE) {
                fail("nobody helped");
                LiveRuns.report("{}: nobody helped; {}; {} asleep {} sick {} {} blocks away, sees the player {}; {}", name, command("hvdebug care"),
                        friend.getName(), friend.isAsleep(), friend.getCitizenDiseaseHandler().isSick(),
                        friend.getEntity().map(body -> body.distanceTo(player)).orElse(-1f),
                        friend.getEntity().map(body -> body.hasLineOfSight(player)).orElse(false), state());
                tell("shot:" + name + "-nobody");
                next();
            }
            return;
        }
        int since = time - helpedAt;
        if (since == 0) {
            LiveRuns.report("{}: {} after {} ticks; {}", name, kind, time, state());
            if (!kind.equals(now.kind())) {
                fail("came as " + kind);
            }
            if (!player.getInventory().items.stream().allMatch(ItemStack::isEmpty)) {
                fail("left something in the inventory");
            }
        } else if (since == PICTURE) {
            tell("shot:" + name + "-line");
        } else if (since == WORDS) {
            tell("shot:" + name + "-words");
        } else if (since == OVER) {
            next();
        }
    }

    /** The menu is open for ten seconds with nothing given, then closes. */
    private void cheer(String name) {
        if (time == 200) {
            LiveRuns.report("{}: menu open, {}", name, state());
            if (!player.getActiveEffects().isEmpty()) {
                fail("came while the menu was open");
            }
            tell("shot:" + name + "-menu");
        } else if (time == 220) {
            tell("close:");
        } else if (time > 220 && helpedAt < 0 && !player.getActiveEffects().isEmpty()) {
            helpedAt = time;
            LiveRuns.report("{}: {} ticks after the menu closed; {}", name, time - 220, state());
        } else if (helpedAt >= 0 && time == helpedAt + PICTURE) {
            tell("shot:" + name + "-line");
        } else if (helpedAt >= 0 && time == helpedAt + OVER) {
            next();
        } else if (time > 220 + PATIENCE) {
            fail("no effect after the menu");
            next();
        }
    }

    private void next() {
        if (!failures.containsKey(scenes.get(scene).name())) {
            passed.add(scenes.get(scene).name());
        }
        scene++;
        time = -1;
    }

    private void fought() {
        bitten(13);
        player.setHealth(20);
    }

    /** A zombie bites until the player has this much health or less. */
    private void bitten(float left) {
        var zombie = EntityType.ZOMBIE.create(player.serverLevel());
        for (int i = 0; i < 20 && player.getHealth() > left; i++) {
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().mobAttack(zombie), 3);
        }
    }

    private String state() {
        return "health %.1f, food %d, chest %d worn, effects %s".formatted(player.getHealth(), player.getFoodData().getFoodLevel(),
                player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue(), player.getActiveEffects().stream()
                        .map(effect -> effect.getDescriptionId() + " " + (effect.getAmplifier() + 1) + " for " + effect.getDuration() / 20 + " s").toList());
    }

    /** Blows push the player away: back to the open place where the friend sees them. */
    private void stand() {
        player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        player.teleportTo(player.serverLevel(), place.x, place.y, place.z, yaw, 0);
        player.hurtMarked = true;
    }

    /** MineColonies takes away a job that has no hut, so the friend only plays the part: the job is put back every tick. */
    private void play() {
        try {
            var field = com.minecolonies.core.colony.CitizenData.class.getDeclaredField("job");
            field.setAccessible(true);
            field.set(friend, role);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The friend stays three blocks in front of the player, face to face. */
    private void keep() {
        friend.getEntity().ifPresent(body -> {
            body.getNavigation().stop();
            double angle = Math.toRadians(yaw);
            var front = place.add(-Math.sin(angle) * 3, 0, Math.cos(angle) * 3);
            if (body.position().distanceTo(front) > 0.7) {
                body.teleportTo(front.x, front.y, front.z);
            }
            body.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
        });
        friend.setSaturation(20);
    }

    private void tell(String what) {
        waiting = true;
        player.sendSystemMessage(Component.literal(HelpView.TELL + what));
    }

    /** The client has done what it was told, or says what went wrong. */
    static void done(String wrong) {
        waiting = false;
        trouble = wrong;
    }

    private String command(String command) {
        return EffectsCheck.command(player, command);
    }
}
