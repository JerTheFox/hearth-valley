package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.entity.citizen.VisibleCitizenStatus;
import com.minecolonies.core.colony.interactionhandling.StandardInteraction;
import me.bytefox.hearthvalley.parts.RequestPart;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.window.RequestWindow;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Server side of {@code request}: one colonist in front of the player, whose request goes as the client asks in the chat, by {@code /hvdebug request}. */
final class RequestSetup {
    static final String ASK = "[live run] request ";
    /** To the games: whom the colonist in the middle has beside them, on the left and on the right. */
    static final String OTHERS = "[live run] others: ";
    static final Component THEIRS = Component.literal("hearthvalley:request_theirs");
    /** Whether MineColonies' own trouble is on. */
    static boolean theirs;

    /** In the server's folder. */
    private static final Path NOTE = Path.of("live-run-request");

    private static ICitizenData colonist;
    private static List<ICitizenData> others;
    private static VisibleCitizenStatus status;
    private static Vec3 place;

    private RequestSetup() {
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "gamerule doDaylightCycle false");
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "time set 2000");
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), 0, 0);
        place = player.position().add(0, 0, 4);
        List<Integer> before = again() ? noted() : List.of();
        colonist = again() ? colony.getCitizenManager().getCivilian(before.getFirst()) : colony.getCitizenManager().getCitizens().stream()
                .filter(c -> !c.isChild() && c.getJob() != null && c.getEntity().isPresent()).findFirst().orElse(null);
        if (colonist == null) {
            LiveRuns.report("FAIL, no working colonist loaded");
            return () -> { };
        }
        others = again() ? before.stream().skip(1).map(id -> (ICitizenData) colony.getCitizenManager().getCivilian(id)).toList()
                : colony.getCitizenManager().getCitizens().stream().filter(c -> c != colonist && !c.isChild() && c.getEntity().isPresent()).limit(2).toList();
        if (others.size() < 2) {
            LiveRuns.report("FAIL, nobody to stand beside the colonist");
            return () -> { };
        }
        if (!again()) {
            note(Stream.concat(Stream.of(colonist), others.stream()).map(ICitizenData::getId).toList());
        }
        String beside = OTHERS + others.stream().map(one -> String.valueOf(one.getId())).collect(Collectors.joining(","));
        player.server.getPlayerList().getPlayers().forEach(one -> one.sendSystemMessage(Component.literal(beside)));
        player.server.getPlayerList().getPlayers().forEach(one -> one.sendSystemMessage(Component.literal(RefuseSpike.COLONIST + colonist.getId())));
        return RequestSetup::tick;
    }

    private static boolean again() {
        return LiveRuns.run().endsWith("-again");
    }

    /** Whose request it was before the restart, and who stood beside them. */
    private static void note(List<Integer> ids) {
        try {
            Files.writeString(NOTE, ids.stream().map(String::valueOf).collect(Collectors.joining(",")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Integer> noted() {
        try {
            return Arrays.stream(Files.readString(NOTE).split(",")).map(Integer::parseInt).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void tick() {
        hold(colonist, place);
        // The others stand there only when a request is about them.
        if (LiveRuns.run().startsWith("favours") || LiveRuns.run().startsWith("carry") || PairSetup.running()) {
            hold(others.getFirst(), place.add(2.5, 0, 0));
            hold(others.getLast(), place.add(-2.5, 0, 0));
            // A trouble of their own, as no house, would stand in front of our mark.
            others.stream().filter(one -> one.getStatus() != null).forEach(one -> one.setVisibleStatus(null));
        }
        // Their work sets one of its own again and again.
        if (colonist.getStatus() != status) {
            colonist.setVisibleStatus(status);
        }
    }

    private static void hold(ICitizenData held, Vec3 place) {
        held.getEntity().ifPresent(body -> {
            // Taken from a scaffold, they would die of the fall.
            body.resetFallDistance();
            if (body.position().distanceTo(place) > 0.3) {
                body.stopRiding();
                body.getNavigation().stop();
                body.teleportTo(place.x, place.y, place.z);
            }
            body.setYRot(180);
            body.setYHeadRot(180);
        });
        held.setSaturation(20);
    }

    static void asked(ServerPlayer player, String words) {
        String[] parts = words.split(" ");
        switch (parts[0]) {
            case "new" -> {
                command(player, "clear @s minecraft:lantern");
                debug(player, "close");
                debug(player, "give");
            }
            case "lanterns" -> {
                command(player, "clear @s minecraft:lantern");
                if (!parts[1].equals("0")) {
                    command(player, "give @s minecraft:lantern " + parts[1]);
                }
            }
            // Who asks for what, of those who stand there: "favour check_on", "favour reconcile", "favour friend".
            case "favour" -> {
                String left = String.valueOf(others.getFirst().getId());
                String right = String.valueOf(others.getLast().getId());
                String middle = String.valueOf(colonist.getId());
                for (String one : List.of(middle, left, right)) {
                    command(player, "hvdebug request close " + one);
                }
                // A thing given for the last one lies in the hand, and with food there MineColonies feeds a colonist who is clicked.
                command(player, "clear @s");
                command(player, "hvdebug character " + middle + " joker");
                command(player, "hvdebug character " + left + " caring");
                command(player, "hvdebug character " + right + " grumbler");
                boolean friend = parts[1].equals("friend");
                command(player, "hvdebug bond " + middle + " " + left + (friend ? " 40" : parts[1].equals("reconcile") ? " -50" : " 0"));
                command(player, "hvdebug bond " + middle + " " + right + (friend ? " 40" : " 0"));
                command(player, "hvdebug bond " + left + " " + right + (friend ? " -50" : " 0"));
                command(player, "hvdebug grief " + left + " start");
                command(player, "hvdebug request give " + middle + (parts[1].equals("check_on") ? " check_on easy" : " reconcile medium"));
            }
            // The middle one asks for this: "errand deliver medium", with those beside them among whom it is for.
            case "errand" -> errand(player, parts[1], Difficulty.valueOf(parts[2].toUpperCase(java.util.Locale.ROOT)));
            // So many of what is asked for, whatever it is: "things all", "things 1", "things 0".
            case "things" -> {
                command(player, "clear @s");
                Request request = part().requests.open(colonist).orElseThrow();
                int count = parts[1].equals("all") ? part().requests.errand(request).need(request).orElseThrow().count() : Integer.parseInt(parts[1]);
                if (count > 0) {
                    command(player, "give @s " + BuiltInRegistries.ITEM.getKey(part().requests.errand(request).things(request).iterator().next()) + " " + count);
                }
            }
            // The second player: nothing on them, or as many as asked for of what the owner is to bring.
            case "others" -> {
                command(player, "clear @a");
                if (parts[1].equals("things")) {
                    Request request = part().requests.open(colonist).orElseThrow();
                    Errand errand = part().requests.errand(request);
                    command(player, "give " + PairSetup.OTHER + " " + BuiltInRegistries.ITEM.getKey(errand.things(request).iterator().next()) + " "
                            + errand.need(request).orElseThrow().count());
                }
            }
            case "full" -> command(player, "give @s minecraft:dirt 2304");
            // Whoever of the three doesn't stand here comes for a moment and gets theirs by a command.
            case "third" -> {
                Request request = part().requests.open(colonist).orElseThrow();
                part().requests.errand(request).needed(request).stream().filter(id -> others.stream().noneMatch(one -> one.getId() == id))
                        .forEach(id -> {
                            hold(colonist.getColony().getCitizenManager().getCivilian(id), place.add(0, 0, -2));
                            command(player, "hvdebug request meet " + id + " give");
                        });
            }
            // The middle one asks to hunt this: "hunt zombie", "hunt bone".
            case "hunt" -> {
                command(player, "clear @s");
                debug(player, "close");
                command(player, "hvdebug request hunt " + colonist.getId() + " " + parts[1]);
            }
            case "prey" -> prey(player, parts[1]);
            case "run" -> command(player, words.substring("run ".length()));
            case "nether" -> {
                boolean before = window().beenToNether(player);
                command(player, "advancement grant @s only minecraft:story/enter_the_nether");
                boolean after = window().beenToNether(player);
                command(player, "advancement revoke @s only minecraft:story/enter_the_nether");
                player.sendSystemMessage(Component.literal("nether " + before + " " + after + " " + window().beenToNether(player)));
            }
            case "clear" -> colonist.getColony().getCitizenManager().getCitizens().forEach(one -> command(player, "hvdebug request close " + one.getId()));
            case "bond" -> command(player, "hvdebug bond " + colonist.getId() + " " + others.getFirst().getId());
            case "list" -> command(player, "hvdebug request");
            case "tomorrow" -> command(player, "time add 24000");
            case "status" -> status = switch (parts[1]) {
                case "eat" -> VisibleCitizenStatus.EAT;
                case "rest" -> VisibleCitizenStatus.HOUSE;
                case "rain" -> VisibleCitizenStatus.BAD_WEATHER;
                default -> null;
            };
            case "theirs" -> {
                theirs = parts[1].equals("on");
                if (theirs) {
                    colonist.triggerInteraction(new StandardInteraction(Component.translatable("hearthvalley.spike.request.theirs"), THEIRS, ChatPriority.BLOCKING));
                }
                colonist.markDirty(0);
            }
            default -> debug(player, parts[0]);
        }
    }

    /** Asked again until it is for those who stand beside the author. */
    private static void errand(ServerPlayer player, String kind, Difficulty difficulty) {
        command(player, "clear @s");
        for (ICitizenData one : Stream.concat(Stream.of(colonist), others.stream()).toList()) {
            command(player, "hvdebug request close " + one.getId());
        }
        colonist.getColony().getCitizenManager().getCitizens().stream().filter(one -> one.getId() != colonist.getId())
                .forEach(one -> command(player, "hvdebug bond " + colonist.getId() + " " + one.getId() + " 40"));
        Errand errand = part().errands.get(kind);
        for (int i = 0; i < 500; i++) {
            Request request = part().requests.ask(colonist, errand, difficulty).orElseThrow();
            Set<Integer> needed = errand.needed(request);
            // For several rather a thing they get more than one of: then the window has two numbers to tell apart.
            boolean enough = needed.size() < 2 || errand.need(request).orElseThrow().icon().getCount() > 1 || i >= 400;
            if (enough && (needed.isEmpty() || needed.contains(others.getFirst().getId()) && (needed.size() == 1 || needed.contains(others.getLast().getId())))) {
                LiveRuns.report("asked: {} {} {}", kind, difficulty, request.data());
                return;
            }
            part().requests.close(request, "live run");
        }
        LiveRuns.report("FAIL, never for those who stand here");
    }

    /** A husk with hardly any life beside the player, which the sun doesn't burn, and what becomes of it. */
    static void prey(ServerPlayer player, String how) {
        ServerLevel level = player.serverLevel();
        Husk husk = EntityType.HUSK.create(level);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        husk.moveTo(player.getX() + 1.5, player.getY(), player.getZ() + 1, 90, 0);
        husk.setHealth(0.1F);
        level.addFreshEntity(husk);
        switch (how) {
            // The player strikes it themselves.
            case "hand" -> { }
            case "arrow" -> {
                Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
                arrow.setPos(husk.getX(), husk.getY(0.5), husk.getZ() - 1);
                arrow.shoot(0, 0, 1, 2, 0);
                level.addFreshEntity(arrow);
            }
            // Struck and set on fire, then left to burn.
            case "burn" -> {
                husk.setHealth(husk.getMaxHealth());
                husk.hurt(level.damageSources().playerAttack(player), 1);
                husk.setHealth(0.5F);
                husk.igniteForSeconds(5);
            }
            case "fire" -> husk.igniteForSeconds(5);
            case "lava" -> {
                husk.setHealth(husk.getMaxHealth());
                husk.hurt(level.damageSources().playerAttack(player), 1);
                husk.invulnerableTime = 0;
                husk.hurt(level.damageSources().lava(), 100);
            }
            case "trap" -> {
                Arrow arrow = new Arrow(level, husk.getX(), husk.getY(0.5), husk.getZ() - 1, new ItemStack(Items.ARROW), null);
                arrow.shoot(0, 0, 1, 2, 0);
                level.addFreshEntity(arrow);
            }
            default -> LiveRuns.report("FAIL, no such prey: {}", how);
        }
    }

    private static RequestPart part() {
        try {
            return LoadCheck.mod().requests;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RequestWindow window() {
        return new RequestWindow();
    }

    private static void debug(ServerPlayer player, String step) {
        command(player, "hvdebug request " + step + " " + colonist.getId());
    }

    private static void command(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), command);
    }
}
