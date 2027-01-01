package me.bytefox.hearthvalley.dev;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Live runs in a real world, server side: with {@code -Dhearthvalley.liveRun=<name>}, takes the first player who joins
 * to the colony, runs the server part of the scenario and tells the client it is ready; the client side
 * ({@link LiveRunsClient}) plays the part of the player. Scenarios whose name ends in {@code -restart} run without a
 * player, on the world a previous scenario left. Dev only: this source set never goes into the built jar.
 * <p>
 * {@code smoke}: the mod loads on both sides next to MineColonies and the player gets into the colony of {@code TEST}.
 */
@EventBusSubscriber(modid = HearthValley.MODID)
public final class LiveRuns {
    private static final int SETTLE_TICKS = 200;
    /** The server keeps up with a hundred ticks a second on {@code TEST}; the client stays at its twenty. */
    private static final int SPEED = 5;
    /** The names of the scenario's scenes. */
    private static final Set<String> KNOWN = new LinkedHashSet<>();
    /** The chat line that tells the client the colony is reached, followed by its id and name: {@code 1|Name}. */
    static final String READY = "[live run] ready: ";

    /** What the client asks for in the chat: the server's time this many times faster than the game's. */
    static final String PACE = "[live run] pace ";
    /** The client wants seasons of so many days in the server's calendar.json. */
    static final String SEASON_DAYS = "[live run] season days ";

    private static int waited;
    private static boolean ready;
    private static boolean began;
    /** A scenario that keeps working after the start, ticked until it reports. */
    static Runnable ongoing;
    /** The colonist {@link #placeColonist} put in front of the player. */
    static int placed = -1;

    private LiveRuns() {
    }

    static String run() {
        return System.getProperty("hearthvalley.liveRun", "");
    }

    /** The scenes asked for ({@code help:cheer,food}); empty for every one. */
    private static List<String> scenes() {
        String names = System.getProperty("hearthvalley.liveRun.scenes", "");
        return names.isEmpty() ? List.of() : List.of(names.split(","));
    }

    /** Whether this scene of the scenario is to be played. */
    static boolean wanted(String scene) {
        return scenes().isEmpty() || scenes().contains(scene);
    }

    /** A scene the scenario has, so a name it doesn't have is noticed. */
    static void known(String scene) {
        KNOWN.add(scene);
    }

    /** The scenes are over: {@code PASS} if all of them passed, or what went wrong in which, one line for the script. */
    static void result(List<String> passed, Map<String, List<String>> failures) {
        List<String> unknown = scenes().stream().filter(scene -> !KNOWN.contains(scene)).toList();
        if (!unknown.isEmpty()) {
            report("FAIL, no scene called {}, there are {}", unknown, KNOWN);
        } else if (failures.isEmpty()) {
            report("PASS, {} of {} scenes: {}", passed.size(), KNOWN.size(), String.join(", ", passed));
        } else {
            report("FAIL, {} of {} scenes: {}; passed: {}", failures.size(), failures.size() + passed.size(), failures, String.join(", ", passed));
        }
    }

    /** How many times faster than the game the server goes while a scenario of scenes waits. */
    static int speed() {
        return Integer.getInteger("hearthvalley.liveRun.speed", SPEED);
    }

    private static void pace(MinecraftServer server, int times) {
        server.tickRateManager().setTickRate(20 * times);
    }

    static void report(String format, Object... args) {
        HearthValley.LOGGER.info("Live run " + run() + ": " + format, args);
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        HearthValley.LOGGER.info("Live run: dev hooks loaded{}", run().isEmpty() ? "" : ", run " + run());
        if (run().equals("exchange-delete")) {
            BoxCheck.Delete.letGo();
        }
        if (run().equals("news-again")) {
            NewsSetup.listen();
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (run().equals("news-again") && !began) {
            began = true;
            NewsSetup.atOnce();
        }
        if (ongoing != null) {
            ongoing.run();
            return;
        }
        if (run().isEmpty() || ready || server.getTickCount() % 20 != 0 || (waited += 20) < SETTLE_TICKS) {
            return;
        }
        if (run().endsWith("-restart")) {
            ready = true;
            IColonyManager.getInstance().getAllColonies().stream().findFirst()
                    .ifPresentOrElse(LiveRuns::afterRestart, () -> report("FAIL, the world has no colony"));
            return;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty() || PairSetup.running() && !PairSetup.both(players)) {
            return;
        }
        ServerPlayer player = PairSetup.running() ? server.getPlayerList().getPlayerByName(PairSetup.OWNER) : players.get(0);
        IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        if (colony == null) {
            IColonyManager.getInstance().getAllColonies().stream().findFirst().ifPresentOrElse(first -> {
                var center = first.getCenter();
                player.teleportTo(center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5);
            }, () -> {
                report("FAIL, the world has no colony");
                ready = true;
            });
            return;
        }
        ready = true;
        report("ready, {} in {} ({} colonists)", player.getGameProfile().getName(), colony.getName(),
                colony.getCitizenManager().getCitizens().size());
        switch (run()) {
            case "gift" -> GiftCheck.run(player, colony);
            case "book", "book-help", "book-help-again", "calendar", "moods", "stars" -> {
                // The book in hand, a friend and a taste learned, so both tabs have something to show.
                player.getInventory().setItem(player.getInventory().selected,
                        new net.minecraft.world.item.ItemStack(me.bytefox.hearthvalley.book.MayorBookItem.BOOK.get()));
                placeColonist(player, colony);
                ICitizenData colonist = colony.getCitizenManager().getCivilian(placed);
                // The world was saved on a day with a gift given already.
                server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug gifts reset " + placed);
                report("cake to {}: gift {}", colonist.getName(),
                        GiftCheck.give(player, colonist, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CAKE)));
            }
            case "festivals", "festivals-again", "bouquet", "bouquet-again", "tournament", "tournament-again", "founding", "founding-again",
                    "remembrance", "remembrance-again", "exchange", "exchange-again", "pair", "memories" -> {
                if (run().equals("pair")) {
                    PairSetup.start(player, colony);
                }
                player.getInventory().setItem(player.getInventory().selected,
                        new net.minecraft.world.item.ItemStack(me.bytefox.hearthvalley.book.MayorBookItem.BOOK.get()));
                me.bytefox.hearthvalley.events.ModEvents.BUS.on(me.bytefox.hearthvalley.api.event.ColonistSpoke.class, spoke ->
                        report("said by {}: {}", spoke.citizen().getName(), spoke.line().getString()));
                if (run().startsWith("exchange")) {
                    // Over their heads the client can only be looked at.
                    me.bytefox.hearthvalley.events.ModEvents.BUS.on(me.bytefox.hearthvalley.api.event.ColonistSpoke.class, spoke ->
                            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(FestivalCheck.SAID + spoke.citizen().getName()
                                    + (spoke.line().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents line ? " " + line.getKey() : ""))));
                }
                // Whoever the client asks for stays in front of the player.
                int[] wait = {0};
                ongoing = () -> {
                    unseat(colony);
                    if ((run().startsWith("remembrance") || run().startsWith("exchange") || run().equals("pair")) && wait[0] % 100 == 0) {
                        // Nobody hungry comes to a candle or a box, and nobody serves food here.
                        colony.getCitizenManager().getCitizens().forEach(one -> {
                            // Whoever has begun to eat goes on until 60.
                            one.setSaturation(100);
                            // Whoever has set out for the restaurant would wait there for good.
                            one.getEntity().filter(com.minecolonies.core.entity.citizen.EntityCitizen.class::isInstance)
                                    .map(body -> ((com.minecolonies.core.entity.citizen.EntityCitizen) body).getCitizenAI())
                                    .filter(ai -> ai.getState() instanceof com.minecolonies.core.entity.ai.minimal.EntityAIEatTask.EatingState)
                                    .ifPresent(ai -> ai.reset());
                        });
                    }
                    if (wait[0]++ % 10 == 0 && placed >= 0) {
                        keepColonist(player, colony);
                    }
                };
            }
            case "news" -> ongoing = NewsSetup.start(player, colony);
            case "news-again" -> player.getInventory().setItem(player.getInventory().selected,
                    new net.minecraft.world.item.ItemStack(me.bytefox.hearthvalley.book.MayorBookItem.BOOK.get()));
            case "debug" -> placeColonist(player, colony);
            case "admin" -> {
                // Sam is of the colony, an officer even, but no operator.
                PairSetup.start(player, colony);
                me.bytefox.hearthvalley.api.HearthValleyApi.events().on(me.bytefox.hearthvalley.api.event.ChroniclerChanged.class,
                        changed -> report("another mod hears: {} writes the chronicle", changed.citizen().getName()));
                server.getPlayerList().deop(server.getPlayerList().getPlayerByName(PairSetup.OTHER).getGameProfile());
            }
            case "heights" -> ongoing = HeightCheck.start(player, colony);
            case "gender" -> ongoing = GenderSetup.start(player, colony);
            case "delete" -> ongoing = DeleteCheck.start(player, colony);
            case "chronicle", "chronicle-again" -> ongoing = ChronicleCheck.start(player, colony);
            case "chronicler", "chronicler-again" -> ongoing = ChroniclerCheck.start(player, colony);
            case "old-village-past" -> ongoing = OldVillagePast.start(player, colony);
            case "old-village", "old-village-again", "old-village-lost", "old-village-new" -> ongoing = OldVillageCheck.start(player, colony);
            case "resurrect" -> ongoing = ResurrectCheck.start(player, colony);
            case "load" -> ongoing = LoadCheck.start(player, colony);
            case "exchange-day" -> ongoing = BoxCheck.Day.start(player, colony);
            case "exchange-visits" -> ongoing = BoxVisits.start(player, colony);
            case "exchange-tricks" -> ongoing = BoxTricks.start(player, colony);
            case "present-tricks", "present-again" -> ongoing = PresentTricks.start(player, colony, run().equals("present-again"));
            case "present-colonist", "present-colonist-again" -> ongoing = PresentColonist.start(player, colony, run().endsWith("-again"));
            case "exchange-delete" -> ongoing = BoxCheck.Delete.start(player, colony);
            case "facts" -> {
                // What the mod reads of the colony, to compare with MineColonies' own windows.
                var facts = me.bytefox.hearthvalley.needs.facts.MineColoniesFacts.read(colony);
                facts.citizens().forEach(c -> report("citizen {} {} child {} job '{}' home {} sick {} work {} requests {} items {}",
                        c.id(), c.name(), c.child(), c.job(), c.home(), c.sick(), c.work(), c.requests(), c.items()));
                facts.huts().forEach(h -> report("hut {} {} level {} workers {}", h.type(), h.pos(), h.level(), h.workers()));
                report(facts.citizens().isEmpty() || facts.huts().isEmpty() ? "FAIL, the facts are empty" : "PASS, the mod read the colony");
            }
            case "box-look", "rarity" -> {
            }
            case "talk", "bubble", "tastes" -> {
                // A worker heads off to their job at once: keep them by the player for the whole check.
                int[] wait = {0};
                ongoing = () -> {
                    if (wait[0]++ % 20 == 0) {
                        keepColonist(player, colony);
                    }
                    if (wait[0] == 100 && run().equals("bubble")) {
                        // A gift through the gift window: they type, then thank the player.
                        // The TEST world may have had the week's gift from someone who played in it.
                        server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "hvdebug gifts reset " + placed);
                        ICitizenData colonist = colony.getCitizenManager().getCivilian(placed);
                        report("cake to {}: gift {}", colonist.getName(),
                                GiftCheck.give(player, colonist, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CAKE)));
                    }
                };
                placeColonist(player, colony);
                if (run().equals("tastes")) {
                    TasteSetup.prepare(player, colony.getCitizenManager().getCivilian(placed));
                }
            }
            case "presents", "presents-again", "presents-mods", "no-room" -> PresentSetup.start(player, colony);
            case "care" -> ongoing = CareCheck.start(player, colony);
            case "help", "help-again" -> {
                pace(server, speed());
                ongoing = HelpCheck.start(player, colony);
            }
            case "builder", "builder-candle", "builder-present" -> {
                pace(server, speed());
                ongoing = BuilderCheck.start(player, colony);
            }
            case "block" -> ongoing = BlockCheck.start(player);
            case "effects" -> ongoing = EffectsCheck.start(player, colony);
            case "leave" -> ongoing = new LeaveSpike(server, colony)::tick;
            case "bonus" -> ongoing = new BonusSpike(player, colony)::tick;
            case "request", "request-reproach", "request-again", "request-pair", "reward", "reward-again", "favours", "favours-again", "carry", "carry-again", "hunt", "hunt-again" -> {
                if (PairSetup.running()) {
                    PairSetup.start(player, colony);
                }
                ongoing = RequestSetup.start(player, colony);
            }
            case "achievements", "achievements-again" -> ongoing = RequestSetup.start(player, colony);
            case "request-page", "chronicle-page", "chronicler-page", "person-past", "season-length", "season-length-again" -> {
                player.getInventory().setItem(player.getInventory().selected,
                        new net.minecraft.world.item.ItemStack(me.bytefox.hearthvalley.book.MayorBookItem.BOOK.get()));
                ongoing = RequestSetup.start(player, colony);
            }
            case "refuse" -> {
                RefuseSpike refuse = RefuseSpike.start(player, colony);
                if (refuse != null) {
                    ongoing = refuse::tick;
                }
            }
            default -> {
            }
        }
        // One player, but for the run of two.
        players.forEach(one -> one.sendSystemMessage(Component.literal(READY + colony.getID() + "|" + colony.getName())));
    }

    /** The administrator's edit of the file. */
    private static void seasonDays(String days) {
        java.nio.file.Path file = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("hearthvalley/content/calendar.json");
        try {
            String text = java.nio.file.Files.readString(file);
            String edited = text.replaceFirst("\"seasonDays\":\\s*\\d+", "\"seasonDays\": " + Integer.parseInt(days));
            java.nio.file.Files.writeString(file, edited);
            report("seasons of {} days in {}", days, file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @SubscribeEvent
    public static void asked(net.neoforged.neoforge.event.ServerChatEvent event) {
        if (!run().isEmpty() && event.getRawText().startsWith(FestivalCheck.BRING)) {
            placed = Integer.parseInt(event.getRawText().substring(FestivalCheck.BRING.length()));
            feed(event.getPlayer());
            event.setCanceled(true);
        } else if (PairSetup.running() && event.getRawText().startsWith(PairSetup.HERE)) {
            PairSetup.here(event.getPlayer(), event.getRawText().substring(PairSetup.HERE.length()));
            event.setCanceled(true);
        } else if (event.getRawText().startsWith(RequestSetup.ASK) && !run().isEmpty()) {
            RequestSetup.asked(event.getPlayer(), event.getRawText().substring(RequestSetup.ASK.length()));
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(FestivalCheck.DIES)) {
            dies(event.getPlayer(), Integer.parseInt(event.getRawText().substring(FestivalCheck.DIES.length())));
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(GuardSetup.ASK)) {
            GuardSetup.asked(event.getPlayer(), event.getRawText().substring(GuardSetup.ASK.length()));
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().equals(FestivalCheck.NEWCOMER)) {
            var player = event.getPlayer();
            var citizens = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition()).getCitizenManager();
            // Those who live here already know their trades better.
            citizens.getCitizens().forEach(one -> java.util.Arrays.stream(com.minecolonies.api.entity.citizen.Skill.values())
                    .forEach(skill -> one.getCitizenSkillHandler().incrementLevel(skill, 20)));
            var came = citizens.spawnOrCreateCitizen(null, player.level(), player.blockPosition());
            report("{} came to live here, a child: {}", came.getName(), came.isChild());
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(FestivalCheck.AROUND)) {
            around(event.getPlayer(), Integer.parseInt(event.getRawText().substring(FestivalCheck.AROUND.length())));
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(PresentTricks.ASK)) {
            PresentTricks.asked(event.getPlayer(), event.getRawText().substring(PresentTricks.ASK.length()));
            event.setCanceled(true);
        } else if (!run().isEmpty() && BlockCheck.asked(event.getRawText())) {
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(PACE)) {
            pace(event.getPlayer().server, Integer.parseInt(event.getRawText().substring(PACE.length())));
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(SEASON_DAYS)) {
            seasonDays(event.getRawText().substring(SEASON_DAYS.length()));
            event.setCanceled(true);
        } else if (run().equals("news") && event.getRawText().equals(NewsSetup.LEAVE)) {
            NewsSetup.leave(event.getPlayer());
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(HelpView.DONE)) {
            HelpCheck.done(event.getRawText().substring(HelpView.DONE.length()));
            event.setCanceled(true);
        } else if (!run().isEmpty() && event.getRawText().startsWith(PresentSetup.ASK)) {
            PresentSetup.asked(event.getRawText().substring(PresentSetup.ASK.length()));
            event.setCanceled(true);
        }
    }

    /** As in a fight; the game's own command takes a colonist away without a death. */
    private static void dies(ServerPlayer player, int id) {
        IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        var body = colony.getCitizenManager().getCivilian(id).getEntity().orElseThrow();
        report("{} dies", body.getName().getString());
        body.setHealth(0);
        body.die(body.damageSources().generic());
    }

    /** Says who is within a holiday's reach of the colonist, as the server has them: what a menu offers depends on it. */
    private static void around(ServerPlayer player, int id) {
        IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        var center = colony.getCitizenManager().getCivilian(id).getEntity().orElseThrow();
        report("around {} at {}: {}", center.getName().getString(), center.blockPosition().toShortString(),
                colony.getCitizenManager().getCitizens().stream().filter(one -> one.getId() != id)
                        .flatMap(one -> one.getEntity().stream()).filter(body -> body.distanceTo(center) <= 12)
                        .map(body -> body.getName().getString() + (body.isBaby() ? ", a child" : ", grown up") + ", at "
                                + body.blockPosition().toShortString() + ", sits on " + body.getVehicle()).toList());
    }

    /**
     * Nobody stays seated while the scenes are played: a hungry colonist sits in the dining hall, and the seat takes
     * back whoever is teleported off it. Nor does anybody die of a fall: a place beside the player may be off a roof.
     */
    private static void unseat(IColony colony) {
        colony.getCitizenManager().getCitizens().stream().flatMap(one -> one.getEntity().stream()).forEach(body -> {
            body.resetFallDistance();
            if (body.isPassenger()) {
                body.stopRiding();
            }
        });
    }

    /** Nobody serves food in the run's world, and a hungry colonist doesn't speak of the holiday. */
    private static void feed(ServerPlayer player) {
        IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        var colonist = colony == null ? null : colony.getCitizenManager().getCivilian(placed);
        if (colonist != null) {
            report("{} comes, food {}", colonist.getName(), colonist.getSaturation());
            colonist.setSaturation(20);
        }
    }

    /** A colonist with a job stands in front of the player, facing them; the client learns their id. */
    static void placeColonist(ServerPlayer player, IColony colony) {
        colony.getCitizenManager().getCitizens().stream()
                .filter(c -> !c.isChild() && c.getJob() != null && c.getEntity().isPresent()).findFirst().ifPresentOrElse(colonist -> {
                    placed = colonist.getId();
                    var body = colonist.getEntity().get();
                    var front = player.position().add(player.getLookAngle().multiply(distance(), 0, distance()));
                    body.teleportTo(front.x, player.getY(), front.z);
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, body.getEyePosition());
                    player.sendSystemMessage(Component.literal(RefuseSpike.COLONIST + colonist.getId()));
                    report("{} stands in front of the player", colonist.getName());
                }, () -> report("FAIL, no working colonist loaded"));
    }

    /** How far in front of the player the colonist stands: farther for a bubble, so it fits on the screen. */
    private static double distance() {
        return run().equals("bubble") ? 6 : 2.5;
    }

    /** The colonist placed by {@link #placeColonist} comes back in front of the player if they walked off. */
    private static void keepColonist(ServerPlayer player, IColony colony) {
        java.util.Optional.ofNullable(colony.getCitizenManager().getCivilian(placed))
                .flatMap(c -> c.getEntity())
                .filter(body -> Math.abs(body.distanceTo(player) - distance()) > 1)
                .ifPresent(body -> {
                    var front = player.position().add(player.getLookAngle().multiply(distance(), 0, distance()));
                    body.getNavigation().stop();
                    body.teleportTo(front.x, player.getY(), front.z);
                    report("{} walked off, back in front: {} blocks", body.getName().getString(), Math.round(body.distanceTo(player)));
                });
    }

    private static void afterRestart(IColony colony) {
        if (run().equals("leave-restart")) {
            LeaveSpike.afterRestart(colony);
        }
    }

    /** The scenario is over: stop ticking it. */
    static void done() {
        ongoing = () -> { };
    }
}
