package me.bytefox.hearthvalley.dev;

import java.util.Comparator;
import java.util.List;

import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

/**
 * HV-14 check, client side, in {@link Scenes}: the bell, a bouquet taken from one colonist to another with its petals and
 * thanks, the Craftsperson of the Year with the salute (under the open sky, and under a roof), congratulations and title, and
 * the holidays' pages before and after. {@code festivals-again} goes on after a restart: the bell is silent for who heard it
 * and the pages remember. {@code bouquet} is the bouquet as a thing: in the hand, its tooltip, lost and made again, no room
 * for it, brought; {@code bouquet-again} after a restart brings one and keeps a copy until the day is over. {@code tournament}
 * is the Guards' Tournament: the ribbon given, the evening at dusk with its horn, salute and swings, the ribbon back and its
 * tooltip, and two titles on one colonist; {@code tournament-again} after a restart takes a ribbon back the day after.
 * {@code founding} is Founding Day: a newcomer helped to a master and another to a neighbor, the evening with the big salute
 * over the town hall; {@code founding-again} after a restart remembers it.
 * {@code remembrance} is the Night of Remembrance: a candle taken in the book
 * and changed, put down with its lights and label, lit and put out by hand, broken and put down again, out at dawn, and those
 * close to the departed coming to it; {@code remembrance-again} finds it after a restart. Screenshots
 * {@code live-<run>-<scene>-*-<language>.png}.
 */
final class FestivalCheck {
    /** What the server understands: keep the colonist of this id in front of the player. */
    static final String BRING = "[live run] bring ";
    /** What the server understands: say who is around the colonist of this id. */
    static final String AROUND = "[live run] around ";
    /** What the server understands: somebody new comes to live in the colony. */
    static final String NEWCOMER = "[live run] newcomer";
    /** What the server understands: the colonist of this id dies. */
    static final String SAID = "[live run] said ";
    static final String DIES = "[live run] dies ";
    private static final int STEP = 20;
    /** A step that waits longer than this has failed: the bell takes a minute. */
    private static final int PATIENCE = 110;
    /** A visit to a candle, a minute's way and half a minute there, and some to spare; the slices it is waited for in. */
    private static final int VISIT = 2000;
    private static final int SLICE = 200;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final int colonyId;
    private final Scenes steps = new Scenes(STEP, PATIENCE, this::ready);
    private int giver;
    private int friend;
    private int best;
    private List<Integer> nominees = List.of();
    private String pressed;
    /** What stood in the menu when the choice was made. */
    private String before;
    private net.minecraft.core.BlockPos chest;
    /** Between the choice at the fair and the end of the salute: the anvil's blows heard, and in how many ticks the best one's hand moved. */
    private int blows;
    private int waved;
    private int horns;
    private int chimes;
    /** The Night of Remembrance's: where the candle stands, what the first one said, and what the server says of who comes to it. */
    private net.minecraft.core.BlockPos candle;
    private String first;
    private String visits = "";
    private int passing;
    /** The Gift Exchange's: whom the present is for, where the box stands or stood, and what goes into it. */
    private MayorBook.Somebody lucky;
    private net.minecraft.core.BlockPos box;
    private net.minecraft.core.BlockPos waits;
    private String present = "";
    /** Whom the player treats, and the neighbors kept near them while the menu is open. */
    private int guest;
    private List<Integer> near = List.of();
    private int ticks;

    FestivalCheck(int colonyId, String run) {
        this.colonyId = colonyId;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition event) -> {
            if (event.getLevel().isClientSide() && event.getSound() != null && event.getSound().value() == net.minecraft.sounds.SoundEvents.ANVIL_LAND) {
                blows++;
            }
            if (event.getLevel().isClientSide() && event.getSound() != null
                    && event.getSound().value() == net.minecraft.sounds.SoundEvents.GOAT_HORN_SOUND_VARIANTS.getFirst().value()) {
                horns++;
            }
            if (event.getLevel().isClientSide() && event.getSound() != null && event.getSound().value() == net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME) {
                chimes++;
            }
        });
        switch (run) {
            case "bouquet" -> bouquet();
            case "bouquet-again" -> steps.scene("keepsake", this::keepsake);
            case "festivals-again" -> again();
            case "tournament" -> {
                steps.scene("nobody", this::noGuards);
                steps.scene("ribbon", this::ribbon);
                steps.scene("evening", this::evening);
                steps.scene("two-titles", this::twoTitles);
                // For tournament-again: the favorite still has the ribbon.
                steps.scene("keep", this::favorite);
            }
            case "tournament-again" -> steps.scene("ribbon-after", this::ribbonAfter);
            case "founding" -> {
                steps.scene("lonely", () -> settles("lonely"));
                steps.scene("day", this::foundingDay);
                steps.scene("master", () -> settles("craft"));
                steps.scene("neighbor", () -> settles("elder"));
                steps.scene("salute", this::bigSalute);
            }
            case "founding-again" -> steps.scene("remembered", this::foundingAfter);
            case "remembrance" -> {
                steps.scene("candle", this::candle);
                steps.scene("hands", this::candleByHand);
                steps.scene("visit", this::candleVisited);
                // For remembrance-again: one that stands and burns.
                steps.scene("keep", () -> lit(null));
            }
            case "remembrance-again" -> steps.scene("stands", this::candleStands);
            case "exchange" -> {
                steps.scene("hide", this::hide);
                steps.scene("found", () -> found("love"));
                steps.scene("comes", this::comes);
                steps.scene("not-theirs", () -> found("dislike"));
                steps.scene("alone", this::alone);
                steps.scene("returned", this::returned);
                // For exchange-again: a present that waits.
                steps.scene("keep", () -> hidden("love"));
            }
            case "exchange-again" -> steps.scene("found", this::boxStands);
            case "pair" -> new PairCheck(this, steps);
            default -> {
                steps.scene("harvest", this::harvest);
                steps.scene("treats", this::treats);
                steps.scene("flowers", this::flowers);
                steps.scene("own-choice", this::ownChoice);
                steps.scene("fair", () -> fair(false));
                steps.scene("fair-roof", () -> fair(true));
            }
        }
    }

    int colonyId() {
        return colonyId;
    }

    net.minecraft.core.BlockPos box() {
        return box;
    }

    /** Those kept behind whoever the player talks to; empty for nobody. */
    void near(List<Integer> who) {
        near = who;
    }

    /** The Night of Remembrance as {@link #remembrance} brings it about; the other game of {@code pair} only gets ready for it. */
    void remembranceFor(boolean owner) {
        if (owner) {
            remembrance();
            return;
        }
        steps.add(() -> {
            server("gamemode creative");
            return true;
        });
    }

    /** Every scene begins so: nobody is brought to the player, who looks ahead with the book in hand; a bouquet from before the restart stays. */
    private void ready() {
        steps.add(() -> {
            minecraft.player.connection.sendChat(BRING + -1);
            minecraft.player.setXRot(0);
            if (!LiveRuns.run().endsWith("-again")) {
                server("clear @s");
                server("item replace entity @s hotbar.0 with hearthvalley:mayor_book");
            }
            return true;
        });
        steps.add(() -> {
            book();
            return minecraft.player.getMainHandItem().getItem() instanceof me.bytefox.hearthvalley.book.MayorBookItem;
        });
    }

    /** The harvest's bell, and the pages of the others on another day. */
    private void harvest() {
        steps.add(() -> {
            clearChat();
            return command("holiday harvest");
        });
        bell("0-harvest");
        village("0-harvest-village", 960, 540, 2);
        for (String holiday : List.of("harvest", "founding", "tournament", "remembrance", "gift_exchange")) {
            page("0-page-" + holiday, holiday, null);
        }
    }

    /** Three colonists are treated to bread, each shares it with a neighbor; the choice greyed and why, the scene, the count in the book. */
    private void treats() {
        steps.add(() -> {
            List<Integer> adults = colonists();
            guest = adults.get(0);
            // One of each: at odds, new to each other, getting along, friends.
            int[] rapport = {-45, 0, 15, 40};
            for (int i = 0; i < rapport.length; i++) {
                command("bond " + guest + " " + adults.get(i + 1) + " " + rapport[i]);
            }
            clearChat();
            return command("holiday harvest");
        });
        bell("1-bell");
        village("1-village");
        page("1-page", "harvest", "choose");
        talk(() -> guest);
        look("2-no-food", "harvest.food");
        close();
        // Everyone else in a room of their own, out of reach.
        steps.add(() -> {
            server("item replace entity @s hotbar.1 with bread 16");
            server("execute at @s run fill ~38 ~10 ~-3 ~44 ~14 ~3 barrier hollow");
            for (int other : colonists()) {
                if (other != guest && body(other) != null) {
                    server("execute at @s run tp " + body(other) + " ~41 ~11 ~");
                }
            }
            minecraft.player.getInventory().selected = 1;
            return true;
        });
        talk(() -> guest);
        steps.add(() -> {
            minecraft.player.connection.sendChat(AROUND + guest);
            return true;
        });
        look("3-nobody", "harvest.nobody:");
        close();
        // The chat is for what the festival says.
        steps.add(() -> {
            server("gamerule sendCommandFeedback false");
            return true;
        });
        for (int time = 1; time <= 3; time++) {
            treat(time);
        }
        steps.add(() -> {
            server("gamerule sendCommandFeedback true");
            return true;
        });
        steps.add(() -> command("festival"));
        steps.add(() -> {
            LiveRunsClient.report("{}", chat().stream().filter(line -> line.contains("treats ")).toList());
            return true;
        });
        village("9-village", 960, 540, 2);
        village("9-village-small", 640, 480, 2);
        page("9-page", "harvest", "three");
        close();
        steps.add(() -> {
            server("execute at @s run fill ~38 ~10 ~-3 ~44 ~14 ~3 air replace barrier");
            return true;
        });
    }

    private void treat(int time) {
        String at = (3 + time) + "-";
        steps.add(() -> {
            List<Integer> adults = colonists();
            guest = adults.get(time - 1);
            near = adults.stream().filter(one -> one != guest).limit(4).toList();
            minecraft.player.getInventory().selected = 1;
            minecraft.player.setXRot(0);
            return true;
        });
        talk(() -> guest);
        press(at + "treat", "harvest:");
        steps.add(() -> options().stream().anyMatch(option -> option.startsWith("harvest.with:")));
        press(at + "whom", "harvest.with:");
        // From here on the neighbors go where they like: the one chosen should wait.
        steps.add(() -> {
            near = List.of();
            return true;
        });
        shot(at + "answer");
        steps.add(() -> {
            int left = minecraft.player.getInventory().getItem(1).getCount();
            LiveRunsClient.report("{} shared with {}, {} pieces left", guest, pressed, left);
            if (left != 16 - time) {
                steps.fail(left + " pieces left after " + time);
            }
            return true;
        });
        steps.calm();
        steps.add(() -> {
            minecraft.player.connection.sendChat(BRING + -1);
            minecraft.player.setXRot(5);
            minecraft.setScreen(null);
            clearChat();
            return true;
        });
        for (int i = 1; i <= 7; i++) {
            steps.snap(at + "scene-" + i);
        }
        shot(at + "thanks");
        steps.hurry();
        if (time == 1) {
            village(at + "village");
            page(at + "page", "harvest", "one");
            talk(() -> guest);
            look(at + "already", "harvest.already");
            close();
        }
    }

    /** They stand in a row behind whoever the player talks to. */
    private void around(List<Integer> who) {
        double[] side = {-1.6, 1.6, -3.2, 3.2};
        for (int i = 0; i < who.size(); i++) {
            String body = body(who.get(i));
            if (body == null) {
                continue;
            }
            server("execute at @s rotated ~ 0 run tp " + body + " ^" + side[i] + " ^ ^4");
        }
    }

    /** Null once they are dead. */
    private String body(int id) {
        ICitizenDataView view = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens().get(id);
        return view == null ? null : "@e[type=minecolonies:citizen,limit=1,name=\"" + view.getName() + "\"]";
    }

    private void flowers() {
        steps.add(() -> {
            List<Integer> adults = colonists();
            giver = adults.get(0);
            friend = adults.get(2);
            clearChat();
            // Everyone new to each other, but for one quarrel and one who could be a friend.
            for (int other : adults.subList(1, adults.size())) {
                command("bond " + giver + " " + other + " " + (other == adults.get(1) ? -45 : other == friend ? 25 : 0));
            }
            return command("holiday flowers");
        });
        bell("1-flowers");
        village("2-flowers-village", 960, 540, 2);
        page("2-flowers-page", "flowers", "choose");
        talk(() -> giver);
        press("3-bouquet", "bouquet");
        press("4-whom", "bouquet.for:" /* the quarrel comes first */);
        shot("5-taken");
        village("6-carried-village", 960, 540, 2);
        page("6-flowers-carried", "flowers", "carry");
        steps.add(() -> {
            friend = calendar().festivity().people().stream().mapToInt(MayorBook.Somebody::citizenId).filter(id -> id != giver).findFirst().orElse(-1);
            return true;
        });
        close();
        talk(() -> friend);
        press("7-give", "bouquet.give:");
        shot("8-given");
        // The petals and the thanks are for whoever looks up from the menu; the sender stands beside them.
        steps.add(() -> {
            minecraft.player.setXRot(-12);
            return beside(List.of(giver), 5);
        });
        steps.add(() -> beside(List.of(giver), 5));
        steps.calm();
        close();
        steps.snap("8-petals-1");
        steps.snap("8-petals-2");
        steps.hurry();
        for (int i = 1; i <= 8; i++) {
            steps.add(() -> beside(List.of(giver), 5));
            shot("8-thanks-" + i);
        }
        village("9-done-village", 960, 540, 2);
        page("9-flowers-done", "flowers", "done");
        close();
    }

    /** The day begins and the first grown-up gives a bouquet; the player has it. */
    private void take(boolean pictures) {
        steps.add(() -> {
            List<Integer> adults = colonists();
            giver = adults.get(0);
            for (int other : adults.subList(1, adults.size())) {
                command("bond " + giver + " " + other + " " + (other == adults.get(1) ? -45 : other == adults.get(2) ? 25 : 0));
            }
            return command("holiday flowers");
        });
        talk(() -> giver);
        press(pictures ? "1-ask" : null, "bouquet");
        press(pictures ? "2-whom" : null, "bouquet.for:");
        steps.add(() -> bouquets() == 1);
        if (pictures) {
            shot("2-taken");
        }
        village(pictures ? "2-carry-village" : null);
        steps.add(() -> {
            friend = calendarNow("carry").people().getFirst().citizenId();
            return true;
        });
        close();
    }

    private void bouquet() {
        steps.scene("take", () -> take(true));
        steps.scene("hand", () -> {
            take(false);
            // In the hand, seen by the player and from the front.
            steps.add(() -> {
                minecraft.player.getInventory().selected = slot();
                return true;
            });
            steps.add(() -> true);
            shot("3-hand");
            steps.add(() -> {
                minecraft.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                return true;
            });
            shot("4-hand-front");
            steps.add(() -> {
                minecraft.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                var stack = minecraft.player.getInventory().getItem(slot());
                LiveRunsClient.report("{} tags {} compost {} stacks to {}", stack.getItem(), stack.getTags().toList(),
                        stack.getItemHolder().getData(net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps.COMPOSTABLES), stack.getMaxStackSize());
                if (stack.getTags().findAny().isPresent() || stack.getItem() instanceof net.minecraft.world.item.BlockItem) {
                    steps.fail("something may ask for a bouquet: " + stack.getTags().toList());
                }
                return true;
            });
            tooltip("5-tooltip");
        });
        steps.scene("lost", () -> {
            take(false);
            steps.add(() -> command("festival"));
            // Lost: the page, whom it is for and its giver say so.
            lose();
            village("6-lost-village");
            page("7-lost-page", "flowers", "lost");
            talk(() -> friend);
            look("8-missing", "bouquet.missing:");
            talk(() -> giver);
            press("9-lost", "bouquet.lost");
            steps.add(() -> bouquets() == 1);
            shot("10-again");
        });
        steps.scene("no-room", () -> {
            take(false);
            // No room: it falls by the player, and no colonist gathers it.
            lose();
            for (int slot = 0; slot < 36; slot++) {
                int at = slot;
                steps.add(() -> {
                    if (minecraft.player.getInventory().getItem(at).isEmpty()) {
                        server("item replace entity @s " + (at < 9 ? "hotbar." + at : "inventory." + (at - 9)) + " with dirt 64");
                    }
                    return true;
                });
            }
            talk(() -> giver);
            press("11-full", "bouquet.lost");
            steps.add(() -> dropped() == 1 && bouquets() == 0);
            shot("12-dropped");
            // The giver stands beside it all the while.
            for (int i = 0; i < 15; i++) {
                steps.add(() -> true);
            }
            close();
            shot("13-on-the-ground");
            steps.add(() -> {
                if (dropped() != 1) {
                    steps.fail("the dropped bouquet is gone");
                }
                server("clear @s dirt");
                return true;
            });
            steps.add(() -> {
                server("execute at @s run tp @e[type=item,distance=..16] @s");
                return bouquets() == 1;
            });
        });
        steps.scene("give", () -> {
            take(false);
            talk(() -> friend);
            press("14-give", "bouquet.give:");
            steps.add(() -> bouquets() == 0);
            shot("15-given");
            village("16-given-village");
            close();
            steps.add(() -> command("festival"));
            steps.add(() -> {
                LiveRunsClient.report("{}", chat().stream().filter(line -> line.contains("bouquet ")).toList());
                return true;
            });
        });
        // For bouquet-again: the last bouquet stays with the player.
        steps.scene("keep", () -> take(false));
    }

    /** After a restart: the bouquet is still with the player and is brought; a copy in a chest is a keepsake the day after. */
    private void keepsake() {
        steps.add(() -> bouquets() == 1);
        tooltip("1-after-restart");
        village("1-after-restart-village");
        steps.add(() -> {
            LiveRunsClient.report("after the restart: {}", calendarNow("carry"));
            friend = calendarNow("carry").people().getFirst().citizenId();
            minecraft.setScreen(null);
            chest = minecraft.player.blockPosition().offset(0, 0, 1);
            server("setblock " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + " chest");
            return true;
        });
        steps.add(() -> {
            int at = slot();
            server("item replace block " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + " container.0 from entity @s "
                    + (at < 9 ? "hotbar." + at : "inventory." + (at - 9)));
            return true;
        });
        talk(() -> friend);
        press("2-give", "bouquet.give:");
        steps.add(() -> bouquets() == 0);
        close();
        steps.add(() -> command("calendar next"));
        steps.add(() -> true);
        steps.add(() -> {
            minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                    chest.getCenter(), net.minecraft.core.Direction.UP, chest, false));
            return true;
        });
        steps.add(() -> minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen);
        steps.add(() -> {
            var menu = ((net.minecraft.client.gui.screens.inventory.ContainerScreen) minecraft.screen).getMenu();
            over(menu.getSlot(0));
            return true;
        });
        steps.inBothLanguages(() -> {
            String words = tip(((net.minecraft.client.gui.screens.inventory.ContainerScreen) minecraft.screen).getMenu().getSlot(0).getItem());
            LiveRunsClient.report("the day after: {}", words);
            String passed = net.minecraft.network.chat.Component.translatable("hearthvalley.bouquet.over").getString();
            if (!words.contains(passed)) {
                steps.fail("the bouquet in the chest doesn't say the day is over: " + words);
            }
            return true;
        });
        shot("3-keepsake");
        steps.add(() -> {
            minecraft.player.closeContainer();
            return true;
        });
    }

    /** The day begins in the morning, with these guards: ids with the levels of their towers. */
    private void tournament(java.util.function.Supplier<String> guards) {
        steps.add(() -> {
            // The evening comes when a scene wants it.
            server("gamerule doDaylightCycle false");
            // After the evening's scene the night's monsters would kill those the next scenes need.
            server("gamerule doMobSpawning false");
            passing = minecraft.level.getDayTime() % 24000 > 1000 ? 16 : 1;
            server("time add " + Math.floorMod(1000 - minecraft.level.getDayTime(), 24000L));
            minecraft.player.connection.sendChat(GuardSetup.ASK + guards.get());
            return true;
        });
        // After a midnight the mod begins its own day once a member has been here for a minute.
        steps.add(() -> --passing <= 0);
        steps.add(() -> {
            clearChat();
            return command("holiday tournament");
        });
    }

    /** Three guards: the strongest, the mayor's friend and the dark horse. */
    private void three() {
        tournament(() -> {
            List<Integer> adults = colonists();
            command("friendship " + adults.get(1) + " 45");
            return adults.get(0) + ":5," + adults.get(1) + ":3," + adults.get(2) + ":1";
        });
    }

    private void noGuards() {
        tournament(() -> "");
        bell("0-nobody");
        page("0-nobody-page", "tournament", "nobody");
        close();
    }

    private void ribbon() {
        three();
        bell("1-bell");
        village("2-village-small", 640, 480, 2);
        village("2-village-large", 1280, 800, 1);
        village("2-village");
        page("2-page", "tournament", "choose");
        steps.add(() -> {
            nominees = calendarNow("choose").people().stream().map(MayorBook.Somebody::citizenId).toList();
            if (nominees.size() != 3) {
                steps.fail("not three guards: " + calendarNow("choose"));
            }
            friend = nominees.get(1);
            return true;
        });
        talk(() -> friend);
        press("3-give", "ribbon.give");
        shot("4-given");
        steps.calm();
        close();
        for (int i = 1; i <= 4; i++) {
            steps.snap("4-flash-" + i);
        }
        steps.hurry();
        village("5-given-village");
        page("5-given-page", "tournament", "given");
        talk(() -> nominees.getFirst());
        steps.add(() -> {
            if (options().stream().anyMatch(option -> option.startsWith("ribbon"))) {
                steps.fail("a second ribbon: " + options());
            }
            return true;
        });
        close();
        steps.add(() -> command("festival"));
        steps.add(() -> {
            LiveRunsClient.report("{}", chat().stream().filter(line -> line.contains("tournament")).toList());
            return true;
        });
    }

    /** The mayor's ribbon with a friend, and the evening. */
    private void favorite() {
        three();
        steps.add(() -> {
            friend = colonists().get(1);
            return true;
        });
        talk(() -> friend);
        press(null, "ribbon.give");
        close();
        steps.add(() -> command("festival evening"));
        steps.add(() -> champion() != 0);
    }

    /** Whom the chat names the champion, 0 for nobody yet. */
    private int champion() {
        String line = chat().stream().filter(one -> one.contains("Champion of the Year is ") || one.contains("Чемпион года — ")).findFirst().orElse(null);
        return line == null ? 0 : IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens().values().stream()
                .filter(one -> line.contains(one.getName())).map(one -> one.getId()).findFirst().orElse(0);
    }

    /** The guards stand before the player, and only the colony is heard in the chat. */
    private void quiet() {
        server("gamerule sendCommandFeedback false");
        beside(nominees, 6);
        horns = 0;
        waved = 0;
        clearChat();
    }

    /** The scene of the evening, from the champion's name in the chat to the last congratulation. */
    private void celebrated(String name) {
        steps.add(() -> champion() != 0);
        steps.add(() -> {
            best = champion();
            LiveRunsClient.report("{}: {}", name, chat().stream().limit(6).toList());
            minecraft.player.setXRot(-22);
            return beside(nominees, 6);
        });
        for (int i = 1; i <= 6; i++) {
            steps.snap(name + "-salute-" + i);
        }
        steps.add(() -> {
            LiveRunsClient.report("{} horns heard, the hand moved in {} ticks", horns, waved);
            if (horns != 1 || waved == 0) {
                steps.fail(horns + " horns, the hand moved in " + waved + " ticks");
            }
            minecraft.player.setXRot(-8);
            return true;
        });
        steps.hurry();
        for (int i = 1; i <= 10; i++) {
            steps.add(() -> beside(nominees, 6));
            shot(name + "-congratulations-" + i);
        }
        steps.add(() -> {
            server("gamerule sendCommandFeedback true");
            return true;
        });
    }

    /** The sun sets by itself. */
    private void evening() {
        three();
        steps.add(() -> {
            nominees = colonists().subList(0, 3);
            friend = nominees.get(1);
            return true;
        });
        talk(() -> friend);
        press(null, "ribbon.give");
        steps.add(() -> {
            minecraft.player.connection.sendChat(BRING + -1);
            return true;
        });
        close();
        steps.calm();
        steps.add(() -> {
            quiet();
            server("time add " + Math.floorMod(11950 - minecraft.level.getDayTime(), 24000L));
            server("gamerule doDaylightCycle true");
            return true;
        });
        celebrated("6");
        village("7-village");
        page("7-page", "tournament", "back");
        close();
        steps.add(() -> command("bonus " + best));
        steps.add(() -> true);
        steps.add(() -> {
            LiveRunsClient.report("{}", chat().stream().filter(line -> line.startsWith("Colony life for")).toList());
            return true;
        });
        talk(() -> friend);
        press("8-back", "ribbon.back");
        steps.add(() -> bouquets() == 1);
        shot("9-taken");
        close();
        tooltip("10-tooltip");
        village("11-village");
        page("11-page", "tournament", "done");
        steps.add(() -> {
            LiveRunsClient.report("titles {}", calendar().titles());
            if (calendar().titles().stream().noneMatch(title -> title.citizenId() == best && title.percent() == 10)) {
                steps.fail("no title: " + calendar().titles());
            }
            return true;
        });
        close();
    }

    /** The Craftsperson of the Year is the only guard: other words, and two titles in the talk and in the book. */
    private void twoTitles() {
        steps.add(() -> {
            clearChat();
            return command("holiday fair");
        });
        page(null, "fair", "choose");
        steps.add(() -> {
            best = calendarNow("choose").people().getFirst().citizenId();
            return true;
        });
        close();
        talk(() -> best);
        press(null, "fair.best:");
        close();
        tournament(() -> best + ":5");
        bell("12-only");
        page("12-only-page", "tournament", "choose");
        close();
        steps.calm();
        steps.add(() -> {
            nominees = List.of(best);
            quiet();
            return command("festival evening");
        });
        celebrated("13");
        steps.add(() -> {
            if (!chat().stream().anyMatch(line -> line.contains("rivals") || line.contains("соперников"))) {
                steps.fail("the only guard isn't said to be alone: " + chat());
            }
            return true;
        });
        title();
        steps.add(() -> {
            LiveRunsClient.report("titles {}", calendar().titles());
            if (calendar().titles().stream().filter(title -> title.citizenId() == best).count() != 2) {
                steps.fail("not two titles: " + calendar().titles());
            }
            return true;
        });
        close();
    }

    /** After a restart and on the next day the favorite still has the ribbon to give back. */
    private void ribbonAfter() {
        steps.add(() -> {
            friend = colonists().get(1);
            server("clear @s hearthvalley:tournament_ribbon");
            return command("calendar next");
        });
        talk(() -> friend);
        press("1-back", "ribbon.back");
        steps.add(() -> bouquets() == 1);
        shot("2-taken");
        close();
        tooltip("3-tooltip");
        page("4-page", "tournament", null);
        steps.add(() -> {
            LiveRunsClient.report("titles after the restart: {}", calendar().titles());
            if (calendar().titles().stream().noneMatch(title -> title.percent() == 10)) {
                steps.fail("the title is gone: " + calendar().titles());
            }
            return true;
        });
        close();
    }

    /** The day begins anew, in the morning; somebody came in the fall, a guard with a stronger one to learn from, or nobody did. */
    private void founding(boolean newcomer) {
        if (newcomer) {
            int[] lived = new int[1];
            steps.add(() -> {
                // Whoever came on Founding Day itself isn't new a year later.
                command("holiday fair");
                lived[0] = colonists().size();
                minecraft.player.connection.sendChat(NEWCOMER);
                return true;
            });
            steps.add(() -> colonists().size() > lived[0]);
        }
        tournament(() -> {
            List<Integer> adults = colonists();
            // Those who came last are the first on the list.
            return adults.getFirst() + ":5," + adults.getLast() + ":1";
        });
        steps.add(() -> {
            // The first day of the first year is no holiday yet.
            command("calendar set winter 24");
            clearChat();
            return command("calendar next");
        });
    }

    private void foundingDay() {
        founding(true);
        bell("1-bell");
        village("2-village-small", 640, 480, 2);
        village("2-village-large", 1280, 800, 1);
        village("2-village");
        page("3-page", "founding", "choose");
        close();
        steps.add(() -> command("festival"));
        steps.add(() -> {
            LiveRunsClient.report("{}", chat().stream().filter(line -> line.contains("founding")).toList());
            return true;
        });
    }

    /** The newcomer is asked, then whoever is to help them so; the two meet when the menu is closed. */
    private void settles(String how) {
        // The lonely come first of all scenes: once somebody has moved in there are newcomers.
        boolean lonely = how.equals("lonely");
        founding(!lonely);
        page(null, "founding", lonely ? "lonely" : "choose");
        steps.add(() -> {
            guest = calendarNow(lonely ? "lonely" : "choose").people().getFirst().citizenId();
            return true;
        });
        talk(() -> guest);
        press("1-help", lonely ? "founding.friends" : "founding.help");
        steps.add(() -> options().stream().anyMatch(option -> option.startsWith("founding.ask:")));
        look("2-whom", "founding.ask:");
        steps.add(() -> {
            String ask = options().stream().filter(option -> option.contains(":" + (lonely ? "elder" : how) + ":")).findFirst().orElse(null);
            if (ask == null) {
                steps.fail("nobody to help so: " + options());
                return true;
            }
            friend = Integer.parseInt(ask.split(":")[1]);
            choose(ask);
            return true;
        });
        shot("3-hope");
        village("4-ask-village");
        page("4-ask-page", "founding", "ask");
        talk(() -> friend);
        press("5-agree", lonely ? "founding.introduce:" : "founding.agree:");
        shot("6-agreed");
        steps.add(() -> {
            minecraft.player.connection.sendChat(BRING + -1);
            minecraft.player.setXRot(5);
            return beside(List.of(guest, friend), 5);
        });
        steps.calm();
        close();
        for (int i = 1; i <= 5; i++) {
            steps.snap("7-meet-" + i);
        }
        shot("8-thanks");
        steps.hurry();
        village("9-village");
        page("9-page", "founding", "done");
        steps.add(() -> {
            LiveRunsClient.report("titles {}", calendar().titles());
            if (how.equals("craft") && (calendar().titles().stream().noneMatch(title -> title.citizenId() == guest && title.percent() == 15)
                    || calendar().titles().stream().noneMatch(title -> title.citizenId() == friend))) {
                steps.fail("no titles: " + calendar().titles());
            }
            return true;
        });
        close();
        if (how.equals("craft")) {
            steps.add(() -> {
                best = guest;
                return true;
            });
            title();
            close();
        }
    }

    /** The sun sets over the town hall, and the salute goes on for a minute; whoever stands there is unhurt. */
    private void bigSalute() {
        double[] stood = new double[3];
        founding(false);
        steps.add(() -> {
            var at = minecraft.player.position();
            stood[0] = at.x;
            stood[1] = at.y;
            stood[2] = at.z;
            var hall = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getClientBuildingManager().getTownHall().getPosition();
            LiveRunsClient.report("the town hall is at {}, the player at {}", hall.toShortString(), minecraft.player.blockPosition().toShortString());
            server("gamemode creative");
            server("tp @s " + (hall.getX() + 30) + " " + (hall.getY() + 14) + " " + hall.getZ() + " 90 -12");
            return true;
        });
        steps.calm();
        steps.add(() -> {
            minecraft.player.getAbilities().flying = true;
            minecraft.player.onUpdateAbilities();
            server("gamerule sendCommandFeedback false");
            clearChat();
            server("time add " + Math.floorMod(11950 - minecraft.level.getDayTime(), 24000L));
            server("gamerule doDaylightCycle true");
            return true;
        });
        steps.add(() -> chat().stream().anyMatch(line -> line.startsWith("Last year in numbers")));
        shot("1-year");
        for (int i = 1; i <= 21; i++) {
            steps.snap("2-salute-" + (i < 10 ? "0" : "") + i);
            steps.add(() -> true);
            steps.add(() -> true);
        }
        steps.add(() -> {
            LiveRunsClient.report("{}", chat());
            server("gamerule sendCommandFeedback true");
            server("tp @s " + stood[0] + " " + stood[1] + " " + stood[2]);
            minecraft.player.getAbilities().flying = false;
            minecraft.player.onUpdateAbilities();
            return true;
        });
        steps.hurry();
        village("3-village");
        page("3-page", "founding", null);
        close();
    }

    private void foundingAfter() {
        page("1-page", "founding", null);
        steps.add(() -> {
            LiveRunsClient.report("after the restart: {}, titles {}", calendar().past(), calendar().titles());
            if (calendar().past().stream().noneMatch(past -> past.event().startsWith("founding.year"))) {
                steps.fail("the year is forgotten: " + calendar().past());
            }
            return true;
        });
        close();
    }

    /** Two of the colony have died, one of them close to others, and the day has come. */
    private void remembrance() {
        steps.add(() -> {
            server("gamerule doDaylightCycle false");
            server("gamerule doMobSpawning false");
            server("time add " + Math.floorMod(1000 - minecraft.level.getDayTime(), 24000L));
            // What a scene before left.
            server("execute at @s run fill ~-4 ~ ~-4 ~4 ~3 ~4 air");
            server("clear @s hearthvalley:remembrance_candle");
            server("gamemode creative");
            return true;
        });
        // A candle from before drops when its place is cleared.
        steps.add(() -> {
            server("execute at @s run kill @e[type=item,distance=..12]");
            server("clear @s hearthvalley:remembrance_candle");
            return true;
        });
        steps.add(() -> {
            if (calendarOrNull() != null && calendarOrNull().departed().size() >= 2) {
                return true;
            }
            List<Integer> workers = workers();
            int gone = workers.getLast();
            List<Integer> others = colonists().stream().filter(one -> !workers.subList(workers.size() - 2, workers.size()).contains(one)).toList();
            command("bond " + gone + " " + others.get(0) + " 60");
            command("bond " + gone + " " + others.get(1) + " 40");
            return true;
        });
        // The book tells who is gone already; a scene before may have seen to it.
        village(null);
        steps.add(() -> {
            if (calendar().departed().size() < 2) {
                List<Integer> workers = workers();
                minecraft.player.connection.sendChat(DIES + workers.get(workers.size() - 2));
                minecraft.player.connection.sendChat(DIES + workers.getLast());
            }
            minecraft.setScreen(null);
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            clearChat();
            command("festival reset");
            return command("holiday remembrance");
        });
        steps.add(this::rungQuietly);
    }

    /** Grown colonists with a job: the candle names it. */
    private List<Integer> workers() {
        var all = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens();
        return colonists().stream().filter(id -> all.get(id).getJobView() != null).toList();
    }

    private MayorBook.Calendar calendarOrNull() throws ReflectiveOperationException {
        return minecraft.screen instanceof MayorBookScreen ? calendar() : null;
    }

    boolean rungQuietly() {
        return chat().stream().anyMatch(line -> line.startsWith("Tonight is ") || line.startsWith("Сегодня Ночь"));
    }

    /** The button by the first name the player has no candle for, clicked on the holiday's page. */
    private void takeCandle() {
        steps.add(() -> {
            int[] button = BookDriver.tall(minecraft, me.bytefox.hearthvalley.client.ParchmentButton.HEIGHT);
            if (button == null) {
                return false;
            }
            minecraft.screen.mouseClicked(BookDriver.sheet(minecraft, "bodyX") + button[0], BookDriver.sheet(minecraft, "bodyY") + button[1], 0);
            BookDriver.noMouse(minecraft);
            return true;
        });
        steps.add(() -> candles() == 1);
    }

    private int candleSlot() {
        var inventory = minecraft.player.getInventory();
        return java.util.stream.IntStream.range(0, 36).filter(at -> isCandle(inventory.getItem(at))).findFirst().orElse(-1);
    }

    private static boolean isCandle(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof me.bytefox.hearthvalley.calendar.CandleBlock.Candle;
    }

    private long candles() {
        return minecraft.player.getInventory().items.stream().filter(FestivalCheck::isCandle).count();
    }

    /** The candle in the hand is put on the ground two blocks ahead, and the player looks at it. */
    void putCandle() {
        steps.add(() -> {
            candle = minecraft.player.blockPosition().relative(minecraft.player.getDirection(), 2);
            server("setblock " + place(candle.below()) + " stone");
            server("fill " + place(candle) + " " + place(candle.above(2)) + " air");
            if (candleSlot() > 8) {
                server("item replace entity @s hotbar.8 from entity @s inventory." + (candleSlot() - 9));
                server("item replace entity @s inventory." + (candleSlot() - 9) + " with air");
            }
            return true;
        });
        steps.add(() -> {
            if (candleSlot() > 8) {
                return false;
            }
            minecraft.player.getInventory().selected = candleSlot();
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            use(candle.below());
            return true;
        });
        steps.add(() -> {
            minecraft.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, candle.getCenter().subtract(0, 0.3, 0));
            return burns() != null;
        });
    }

    private static String place(net.minecraft.core.BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }

    void use(net.minecraft.core.BlockPos at) {
        minecraft.gameMode.useItemOn(minecraft.player, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                at.getCenter().add(0, 0.5, 0), net.minecraft.core.Direction.UP, at, false));
    }

    /** Whether the candle burns; null if there is none. */
    private Boolean burns() {
        var state = minecraft.level.getBlockState(candle);
        return state.getBlock() instanceof me.bytefox.hearthvalley.calendar.CandleBlock
                ? state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) : null;
    }

    /** Taken and put down; with pictures of the way there if named. */
    private void lit(String name) {
        remembrance();
        page(name == null ? null : name + "-page", "remembrance", "choose");
        takeCandle();
        close();
        if (name != null) {
            steps.calm();
            steps.add(() -> {
                clearChat();
                server("gamerule sendCommandFeedback false");
                chimes = 0;
                return true;
            });
        }
        putCandle();
        steps.add(() -> Boolean.TRUE.equals(burns()));
        if (name != null) {
            for (int i = 1; i <= 6; i++) {
                steps.snap(name + "-lights-" + i);
            }
            steps.add(() -> {
                server("gamerule sendCommandFeedback true");
                LiveRunsClient.report("{} chimes, {}", chimes, chat());
                if (chimes != 1 || chat().stream().noneMatch(line -> line.contains("lights a candle for"))) {
                    steps.fail(chimes + " chimes, " + chat());
                }
                return true;
            });
            steps.hurry();
        }
    }

    private void candle() {
        remembrance();
        steps.shot("1-morning");
        village("2-village");
        village("2-village-small", 640, 480, 2);
        page("3-page", "remembrance", "choose");
        steps.add(() -> {
            if (calendar().festivity().people().size() < 2) {
                steps.fail("not two departed: " + calendar().festivity());
            }
            return true;
        });
        takeCandle();
        shot("4-taken");
        // The other one instead: the first is gone.
        steps.add(() -> {
            first = tip(minecraft.player.getInventory().getItem(candleSlot()));
            int[] button = BookDriver.tall(minecraft, me.bytefox.hearthvalley.client.ParchmentButton.HEIGHT);
            minecraft.screen.mouseClicked(BookDriver.sheet(minecraft, "bodyX") + button[0], BookDriver.sheet(minecraft, "bodyY") + button[1], 0);
            return true;
        });
        steps.add(() -> candles() == 1 && !tip(minecraft.player.getInventory().getItem(candleSlot())).equals(first));
        page("5-changed", "remembrance", "carry");
        close();
        tooltip("6-tooltip", FestivalCheck::isCandle);
        lit("7");
        steps.add(() -> true);
        shot("8-label");
        village("9-village");
        page("9-page", "remembrance", "done");
        close();
    }

    /** Put out, lit, broken, put down again, and out by itself at dawn. */
    private void candleByHand() {
        lit(null);
        steps.add(() -> {
            minecraft.player.getInventory().selected = 5;
            use(candle);
            return true;
        });
        steps.add(() -> Boolean.FALSE.equals(burns()));
        shot("1-out");
        steps.add(() -> {
            server("item replace entity @s hotbar.5 with flint_and_steel");
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            use(candle);
            return true;
        });
        steps.add(() -> Boolean.TRUE.equals(burns()));
        steps.add(() -> {
            server("clear @s flint_and_steel");
            server("gamemode survival");
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            // In creative it stays in the hand when it is put down.
            server("clear @s hearthvalley:remembrance_candle");
            minecraft.gameMode.startDestroyBlock(candle, net.minecraft.core.Direction.UP);
            return true;
        });
        steps.add(() -> {
            minecraft.gameMode.continueDestroyBlock(candle, net.minecraft.core.Direction.UP);
            return burns() == null;
        });
        steps.add(() -> {
            server("execute at @s run tp @e[type=item,distance=..8] @s");
            return candles() == 1;
        });
        putCandle();
        steps.add(() -> Boolean.TRUE.equals(burns()));
        steps.add(() -> {
            server("gamemode creative");
            server("time add " + Math.floorMod(-minecraft.level.getDayTime(), 24000L));
            return true;
        });
        steps.add(() -> Boolean.FALSE.equals(burns()));
        shot("2-dawn");
    }

    /** They come one after another by themselves, then one by a command. It is the server that says who comes: others only pass by. */
    private void candleVisited() {
        lit(null);
        within(200, () -> visits().contains(", close ["));
        steps.add(() -> {
            List<String> close = names(visits, "close");
            for (int i = 0; i < close.size(); i++) {
                server("execute at @s rotated ~ 0 run tp @e[type=minecolonies:citizen,limit=1,name=\"" + close.get(i) + "\"] ^" + (i * 2 - 3) + " ^ ^12");
            }
            minecraft.player.setXRot(12);
            return true;
        });
        steps.calm();
        within(VISIT, () -> visits().contains(", by it "));
        steps.add(() -> {
            clearChat();
            return true;
        });
        for (int i = 1; i <= 10; i++) {
            steps.snap("1-visit-" + i);
        }
        steps.hurry();
        within(2 * VISIT, () -> visits().contains(", by it ") && names(visits, "came").size() == 2);
        shot("2-next");
        within(2 * VISIT, () -> visits().contains(", nobody there") && names(visits, "came").size() == 3);
        steps.add(() -> {
            LiveRunsClient.report("{}", visits);
            clearChat();
            return command("festival visit");
        });
        steps.add(() -> chat().stream().anyMatch(line -> line.contains(" to the candle for ")));
        within(VISIT, () -> visits().contains(", by it "));
        steps.add(() -> {
            LiveRunsClient.report("by the command: {}", visits);
            return true;
        });
    }

    /** The server's last word on who comes to the candle; asks for the next. */
    private String visits() {
        visits = chat().stream().filter(line -> line.contains("visits for "))
                .map(line -> line.substring(line.indexOf("visits for "))).findFirst().orElse(visits);
        clearChat();
        command("festival");
        return visits;
    }

    /** The names after the word in {@link #visits}. */
    private static List<String> names(String visits, String word) {
        String names = visits.substring(visits.indexOf(word + " [") + word.length() + 2);
        names = names.substring(0, names.indexOf(']'));
        return names.isEmpty() ? List.of() : List.of(names.split(", "));
    }

    /**
     * Waits so many of the server's own ticks: under load they are fewer than the client counts. A slice at a time, and
     * only a server that all but stands still runs out of a slice's steps.
     */
    void within(int ticks, java.util.function.BooleanSupplier done) {
        long[] since = {-1};
        for (int slice = 0; slice < ticks; slice += SLICE) {
            steps.add(() -> {
                if (since[0] == -2 || done.getAsBoolean()) {
                    since[0] = -2;
                    return true;
                }
                since[0] = since[0] < 0 ? minecraft.level.getGameTime() : since[0];
                boolean over = minecraft.level.getGameTime() - since[0] >= SLICE;
                since[0] = over ? -1 : since[0];
                return over;
            });
        }
        steps.add(() -> {
            if (since[0] != -2) {
                throw new IllegalStateException("not in " + ticks + " ticks of the server: " + visits);
            }
            return true;
        });
    }

    private void candleStands() {
        steps.add(() -> {
            candle = minecraft.player.blockPosition();
            candle = net.minecraft.core.BlockPos.betweenClosedStream(candle.offset(-6, -4, -6), candle.offset(6, 4, 6))
                    .filter(at -> minecraft.level.getBlockState(at).getBlock() instanceof me.bytefox.hearthvalley.calendar.CandleBlock)
                    .map(net.minecraft.core.BlockPos::immutable).findFirst().orElseThrow();
            LiveRunsClient.report("the candle at {} burns: {}", candle, burns());
            if (!Boolean.TRUE.equals(burns())) {
                steps.fail("it is out");
            }
            minecraft.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, candle.getCenter().subtract(0, 0.3, 0));
            return true;
        });
        steps.add(() -> true);
        shot("1-label");
        page("2-page", "remembrance", "done");
        close();
        steps.add(() -> command("calendar next"));
        page("3-next-day", "remembrance", null);
        steps.add(() -> {
            LiveRunsClient.report("the years: {}", calendar().past());
            if (calendar().past().stream().noneMatch(past -> past.event().equals("remembrance.lit"))) {
                steps.fail("nothing remembered");
            }
            return true;
        });
        close();
    }

    /** The day has come, in survival: what is given away has to be gone from the hand. */
    private void exchange() {
        steps.add(() -> {
            server("gamerule doDaylightCycle false");
            server("gamerule doMobSpawning false");
            server("time add " + Math.floorMod(1000 - minecraft.level.getDayTime(), 24000L));
            server("gamemode survival");
            server("effect give @s minecraft:resistance infinite 4 true");
            server("effect give @e[type=minecolonies:citizen] minecraft:resistance infinite 4 true");
            server("clear @s hearthvalley:gift_box");
            return true;
        });
        // The mod counts the new day some seconds after the clock is moved.
        long[] moved = {-1};
        steps.add(() -> {
            moved[0] = moved[0] < 0 ? minecraft.level.getGameTime() : moved[0];
            return minecraft.level.getGameTime() - moved[0] >= SLICE;
        });
        steps.add(() -> {
            clearChat();
            command("festival reset");
            return command("holiday gift_exchange");
        });
        steps.add(this::rung);
    }

    private static boolean isBox(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof me.bytefox.hearthvalley.calendar.GiftBoxBlock.Box;
    }

    private List<net.minecraft.world.item.ItemStack> boxes() {
        return minecraft.player.getInventory().items.stream().filter(FestivalCheck::isBox).toList();
    }

    /** "Prepare a gift" on the page that is open, the first one. */
    void prepare() {
        steps.add(() -> {
            int[] button = BookDriver.tall(minecraft, me.bytefox.hearthvalley.client.ParchmentButton.HEIGHT);
            if (button == null) {
                return false;
            }
            first = boxes().isEmpty() ? "" : tip(boxes().getFirst());
            minecraft.screen.mouseClicked(BookDriver.sheet(minecraft, "bodyX") + button[0], BookDriver.sheet(minecraft, "bodyY") + button[1], 0);
            BookDriver.noMouse(minecraft);
            return true;
        });
        steps.add(() -> boxes().size() == 1 && !tip(boxes().getFirst()).equals(first));
    }

    /** Whether the box is tied up; null if there is none. */
    Boolean tied() {
        var state = minecraft.level.getBlockState(box);
        return state.getBlock() instanceof me.bytefox.hearthvalley.calendar.GiftBoxBlock
                ? (Boolean) state.getValue(state.getProperties().stream().filter(one -> one.getName().equals("full")).findFirst().orElseThrow()) : null;
    }

    /** To the home of the one the box is for, by the open ground nearest to it, and the box put down there. */
    void putBox(String name) {
        page(null, "gift_exchange", "carry");
        steps.add(() -> {
            lucky = calendar().festivity().people().getFirst();
            var home = me.bytefox.hearthvalley.calendar.ExchangeWords.address(lucky).orElseThrow();
            box = new net.minecraft.core.BlockPos(home.x(), home.y(), home.z());
            LiveRunsClient.report("for {}: {}", lucky, home);
            minecraft.setScreen(null);
            // Up there the server takes a player in survival for a cheat.
            server("gamemode creative");
            server("tp @s " + place(box.above(20)));
            return true;
        });
        for (int i = 0; i < 4; i++) {
            steps.add(() -> true);
        }
        steps.add(() -> {
            net.minecraft.core.BlockPos home = box;
            box = open(home);
            LiveRunsClient.report("the home at {}, the box goes to {}", home, box);
            server("tp @s " + (box.getX() + 0.5) + " " + box.getY() + " " + (box.getZ() + 3.5) + " 180 25");
            server("gamemode survival");
            server("item replace entity @s hotbar.4 from entity @s hotbar." + java.util.stream.IntStream.range(0, 9)
                    .filter(at -> isBox(minecraft.player.getInventory().getItem(at))).findFirst().orElseThrow());
            return true;
        });
        steps.add(() -> {
            // One of the two is the copy that moving it left.
            for (int at = 0; at < 9; at++) {
                if (at != 4 && isBox(minecraft.player.getInventory().getItem(at))) {
                    server("item replace entity @s hotbar." + at + " with air");
                }
            }
            minecraft.player.getInventory().selected = 4;
            return true;
        });
        steps.add(() -> boxes().size() == 1);
        world(name == null ? null : name + "-in-hand");
        steps.add(() -> {
            use(box.below());
            return true;
        });
        steps.add(() -> {
            minecraft.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, box.getCenter().subtract(0, 0.3, 0));
            if (tied() == null && !boxes().isEmpty()) {
                use(box.below());
            }
            return tied() != null;
        });
        steps.add(() -> {
            if (!boxes().isEmpty()) {
                steps.fail("the box is still in the hand");
            }
            return true;
        });
    }

    /** Level ground under the sky with room around it, the nearest to the place. */
    private net.minecraft.core.BlockPos open(net.minecraft.core.BlockPos home) {
        return net.minecraft.core.BlockPos.betweenClosedStream(home.offset(-15, 0, -15), home.offset(15, 0, 15))
                .map(at -> minecraft.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at))
                .filter(at -> Math.abs(at.getY() - home.getY()) < 6)
                .filter(at -> net.minecraft.core.BlockPos.betweenClosedStream(at.offset(-1, 0, -1), at.offset(1, 0, 4)).allMatch(near ->
                        minecraft.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, near).getY() == at.getY()
                                && minecraft.level.getBlockState(near.below()).isSolidRender(minecraft.level, near.below())
                                // Another mayor's box may be for the same home.
                                && !(minecraft.level.getBlockState(near).getBlock() instanceof me.bytefox.hearthvalley.calendar.GiftBoxBlock)))
                .min(Comparator.comparingDouble(at -> at.distSqr(home))).orElseThrow().immutable();
    }

    /** A thing they feel so about, three of them, in the hand. */
    void holds(String taste) {
        steps.add(() -> {
            clearChat();
            return command("tastes " + lucky.citizenId());
        });
        steps.add(() -> {
            String line = chat().stream().flatMap(String::lines).map(String::strip).filter(one -> one.startsWith(taste + ": ")).findFirst().orElse(null);
            if (line == null) {
                return false;
            }
            present = line.substring(taste.length() + 2).split(" ")[0].replace("*", "");
            LiveRunsClient.report("{} for {}: {}", taste, lucky.name(), present);
            minecraft.player.getInventory().selected = 5;
            server("item replace entity @s hotbar.5 with " + present + " 1");
            return true;
        });
        steps.add(() -> !minecraft.player.getMainHandItem().isEmpty());
    }

    /** Whoever it is for is far off, so that they don't see it. */
    void lucky(String where) {
        steps.add(() -> {
            server("execute at @s rotated ~ 0 run tp @e[type=minecolonies:citizen,limit=1,name=\"" + lucky.name() + "\"] " + where);
            return true;
        });
    }

    void fills() {
        steps.add(() -> {
            use(box);
            return true;
        });
        steps.add(() -> Boolean.TRUE.equals(tied()) && minecraft.player.getInventory().getItem(5).isEmpty());
    }

    /** A present for them stands hidden. */
    private void hidden(String taste) {
        exchange();
        page(null, "gift_exchange", "choose");
        prepare();
        close();
        putBox(null);
        holds(taste);
        lucky("~40 ~20 ~");
        fills();
    }

    /** The place itself, without the commands' answers over it. */
    private void world(String name) {
        steps.add(() -> {
            clearChat();
            return true;
        });
        shot(name);
    }

    /** From the morning to the box tied up, taken back and tied up again. */
    private void hide() {
        exchange();
        steps.shot("1-morning");
        village("2-village");
        village("2-village-small", 640, 480, 2);
        page("3-page", "gift_exchange", "choose");
        prepare();
        shot("4-taken");
        close();
        shot("4-told");
        steps.add(() -> {
            int other = colonists().stream().filter(one -> !first.contains(name(one)) && !tip(boxes().getFirst()).contains(name(one))).findFirst().orElseThrow();
            BookDriver.screen(minecraft, 960, 540, 2);
            book();
            passing = other;
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> {
            BookDriver.person(minecraft, passing);
            BookDriver.noMouse(minecraft);
            return true;
        });
        shot("5-person");
        prepare();
        shot("5-person-taken");
        close();
        tooltip("6-tooltip", FestivalCheck::isBox);
        steps.add(() -> {
            // Nowhere near their home.
            minecraft.player.getInventory().selected = java.util.stream.IntStream.range(0, 9)
                    .filter(at -> isBox(minecraft.player.getInventory().getItem(at))).findFirst().orElseThrow();
            server("execute at @s run fill ~60 ~29 ~-1 ~60 ~29 ~1 stone");
            server("execute at @s run tp @s ~60 ~30 ~");
            minecraft.player.setXRot(60);
            return true;
        });
        for (int i = 0; i < 3; i++) {
            steps.add(() -> true);
        }
        steps.add(() -> {
            use(minecraft.player.blockPosition().below());
            return true;
        });
        world("7-far");
        steps.add(() -> {
            if (boxes().size() != 1) {
                steps.fail("the box is gone from the hand");
            }
            return true;
        });
        putBox("8");
        steps.add(() -> true);
        world("8-empty");
        village("8-village");
        close();
        holds("like");
        lucky("^2 ^ ^5");
        steps.add(() -> {
            use(box);
            return true;
        });
        world("9-seen");
        steps.add(() -> {
            if (Boolean.TRUE.equals(tied())) {
                steps.fail("filled under their eyes");
            }
            return true;
        });
        lucky("~40 ~20 ~");
        steps.calm();
        steps.add(() -> {
            use(box);
            return true;
        });
        for (int i = 1; i <= 3; i++) {
            steps.snap("10-closing-" + i);
        }
        steps.add(() -> Boolean.TRUE.equals(tied()));
        steps.hurry();
        world("11-full");
        steps.add(() -> {
            // With an empty hand it is back.
            minecraft.player.getInventory().selected = 7;
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            use(box);
            return true;
        });
        steps.add(() -> Boolean.FALSE.equals(tied()) && minecraft.player.getInventory().items.stream().anyMatch(one -> name(one).equals(present)));
        steps.add(() -> {
            minecraft.player.getInventory().selected = java.util.stream.IntStream.range(0, 9)
                    .filter(at -> name(minecraft.player.getInventory().getItem(at)).equals(present)).findFirst().orElseThrow();
            return true;
        });
        // They may have walked back by now.
        lucky("~40 ~20 ~");
        steps.add(() -> true);
        steps.add(() -> {
            use(box);
            return true;
        });
        steps.add(() -> Boolean.TRUE.equals(tied()));
        village("12-village");
        page("12-page", "gift_exchange", "hidden");
        close();
    }

    private static String name(net.minecraft.world.item.ItemStack stack) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().replace("minecraft:", "");
    }

    private String name(int citizen) {
        return IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens().get(citizen).getName();
    }

    /** The next morning, and they come home while their mayor stands by. */
    private void found(String taste) {
        hidden(taste);
        away();
        steps.add(() -> {
            clearChat();
            return command("calendar next");
        });
        steps.add(() -> chat().stream().anyMatch(line -> line.contains("is still in its box")));
        steps.shot("1-morning");
        opened(taste, "2");
    }

    /** The next day the book sends the mayor to the box; they wait there, and the colonist comes across the field to open it. */
    private void comes() {
        hidden("like");
        away();
        steps.add(() -> {
            clearChat();
            return command("calendar next");
        });
        steps.add(() -> chat().stream().anyMatch(line -> line.contains("is still in its box")));
        village("1-village");
        village("1-village-small", 640, 480, 2);
        page("2-page", "gift_exchange", "opens");
        close();
        steps.calm();
        steps.add(() -> {
            server("gamerule sendCommandFeedback false");
            var from = minecraft.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, box.offset(-6, 0, -14));
            server("tp @e[type=minecolonies:citizen,limit=1,name=\"" + lucky.name() + "\"] " + place(from));
            server("gamemode survival");
            server("tp @s " + (box.getX() + 1.5) + " " + box.getY() + " " + (box.getZ() + 4.5) + " 170 8");
            minecraft.player.getInventory().selected = 4;
            clearChat();
            return true;
        });
        for (int i = 1; i <= 6; i++) {
            steps.snap("3-comes-" + i);
        }
        steps.film("4-opens", 60, 1200, () -> Boolean.FALSE.equals(tied()));
        within(400, () -> tied() == null);
        within(200, () -> chat().stream().anyMatch(line -> line.contains(" your gift: ")));
        steps.add(() -> {
            server("gamerule sendCommandFeedback true");
            return true;
        });
        steps.hurry();
        for (String what : List.of("coming", "busy")) {
            steps.shot("5-" + what, () -> {
                clearChat();
                minecraft.gui.setOverlayMessage(net.minecraft.network.chat.Component.translatable("hearthvalley.box." + what, lucky.name()), false);
                return true;
            });
        }
        close();
    }

    /** The mayor is off, and nobody waits by the box. */
    private void away() {
        steps.add(() -> {
            // Up there the server takes a player in survival for a cheat.
            server("gamemode creative");
            server("tp @s " + (box.getX() + 40.5) + " " + (box.getY() + 20) + " " + (box.getZ() + 0.5));
            return true;
        });
        steps.add(() -> minecraft.player.isCreative());
    }

    /** They are brought to the box; what there is to see, what they say, and what is left of it. */
    private void opened(String taste, String name) {
        steps.calm();
        steps.add(() -> {
            server("gamerule sendCommandFeedback false");
            server("gamemode survival");
            clearChat();
            return true;
        });
        steps.add(() -> {
            server("tp @s " + (box.getX() + 0.5) + " " + box.getY() + " " + (box.getZ() + 5.5) + " 180 8");
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            server("tp @e[type=minecolonies:citizen,limit=1,name=\"" + lucky.name() + "\"] " + (box.getX() - 2.5) + " " + box.getY() + " " + (box.getZ() - 1.5));
            return true;
        });
        steps.film(name + "-pop", 6, 400, () -> Boolean.FALSE.equals(tied()));
        for (int i = 1; i <= 2; i++) {
            steps.snap(name + "-scene-" + i);
        }
        boolean[] shown = {false};
        // It flies to them in three ticks.
        steps.film(name + "-taken", 5, 200, () -> {
            boolean there = shown();
            shown[0] |= there;
            return shown[0] && !there;
        });
        for (int i = 3; i <= 9; i++) {
            steps.snap(name + "-scene-" + i);
        }
        within(400, () -> tied() == null);
        within(200, () -> said(".found." + (taste.equals("dislike") ? "miss" : taste)));
        shot(name + "-words");
        within(600, () -> said(".guess."));
        steps.add(() -> {
            LiveRunsClient.report("{}", chat());
            String felt = taste.equals("love") ? "loves" : taste.equals("like") ? "likes" : "has no use for";
            if (chat().stream().noneMatch(line -> line.contains(" your gift: ") && line.contains(felt))) {
                steps.fail("no word that it " + felt + ": " + chat());
            }
            if (!minecraft.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(box).inflate(4)).isEmpty()) {
                steps.fail("the present still shows over the place");
            }
            server("gamerule sendCommandFeedback true");
            return true;
        });
        shot(name + "-guess");
        steps.hurry();
        page(name + "-page", "gift_exchange", null);
        steps.add(() -> {
            LiveRunsClient.report("the years: {}", calendar().past());
            if (calendar().past().stream().noneMatch(past -> past.event().equals("gift_exchange.found") && past.names().getFirst().equals(lucky.name()))) {
                steps.fail("nothing remembered");
            }
            minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + BookDriver.sheet(minecraft, "bodyWidth") - 30,
                    BookDriver.sheet(minecraft, "bodyY") + 100, 0, -100);
            return true;
        });
        shot(name + "-page-years");
        close();
    }

    private boolean shown() {
        return !minecraft.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(box).inflate(2)).isEmpty();
    }

    /** Whether they have said a line of the exchange's. */
    private boolean said(String occasion) {
        return chat().stream().anyMatch(line -> line.startsWith(SAID + lucky.name() + " ") && line.contains(".gift_exchange" + occasion));
    }

    /** Nobody comes by all day: the day after it has been opened without a scene. */
    private void alone() {
        hidden("like");
        lucky("~60 ~20 ~");
        steps.add(() -> {
            clearChat();
            return command("calendar next");
        });
        steps.add(() -> command("calendar next"));
        steps.add(() -> tied() == null && chat().stream().anyMatch(line -> line.contains(" your gift: ")));
        shot("1-next-day");
    }

    /** Whom it was for dies while the mayor lies dead too: it comes with a letter that says so much and can't be taken for the day's own. */
    private void returned() {
        hidden("love");
        steps.add(() -> {
            clearChat();
            passing = colonists().stream().filter(one -> name(one).equals(lucky.name())).findFirst().orElseThrow();
            waits = minecraft.player.blockPosition();
            server("kill @s");
            return true;
        });
        steps.add(() -> minecraft.player.isDeadOrDying());
        steps.add(() -> {
            minecraft.player.connection.sendChat(DIES + passing);
            return true;
        });
        steps.add(() -> chat().stream().anyMatch(line -> line.contains("from the Gift Exchange came back")));
        steps.add(() -> {
            minecraft.player.respawn();
            minecraft.setScreen(null);
            return true;
        });
        steps.add(() -> !minecraft.player.isDeadOrDying());
        steps.add(() -> {
            server("tp @s " + waits.getX() + " " + waits.getY() + " " + waits.getZ() + " 180 8");
            server("item replace entity @s hotbar.0 with hearthvalley:mayor_book");
            return true;
        });
        // The dead aren't told what changes around them.
        steps.add(() -> tied() == null);
        steps.shot("1-told");
        village(null);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.LETTERS);
            BookDriver.noMouse(minecraft);
            return true;
        });
        shot("2-letters");
        steps.add(() -> {
            var letter = BookDriver.contents(minecraft).letters().stream().filter(one -> one.key().equals("hearthvalley.letters.back")).findFirst().orElseThrow();
            if (!letter.holiday().equals(lucky.name()) || letter.present().isEmpty()) {
                steps.fail("not what came back: " + letter);
            }
            BookDriver.letter(minecraft, letter);
            return true;
        });
        shot("3-open");
        close();
    }

    /** After a restart it stands there tied up, and is opened like any other. */
    private void boxStands() {
        steps.add(() -> {
            minecraft.player.setXRot(25);
            box = net.minecraft.core.BlockPos.betweenClosedStream(minecraft.player.blockPosition().offset(-6, -4, -6), minecraft.player.blockPosition().offset(6, 4, 6))
                    .filter(at -> minecraft.level.getBlockState(at).getBlock() instanceof me.bytefox.hearthvalley.calendar.GiftBoxBlock)
                    .map(net.minecraft.core.BlockPos::immutable).findFirst().orElseThrow();
            if (!Boolean.TRUE.equals(tied())) {
                steps.fail("it is empty");
            }
            minecraft.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, box.getCenter().subtract(0, 0.3, 0));
            return true;
        });
        steps.add(() -> true);
        world("1-label");
        page("1-page", "gift_exchange", "hidden");
        steps.add(() -> {
            lucky = calendar().festivity().people().getFirst();
            minecraft.setScreen(null);
            return true;
        });
        away();
        steps.add(() -> {
            clearChat();
            return command("calendar next");
        });
        steps.add(() -> chat().stream().anyMatch(line -> line.contains("is still in its box")));
        opened("love", "2");
    }

    /** The day as the book opened last has it; fails if it is another state. */
    private MayorBook.Festivity calendarNow(String state) throws ReflectiveOperationException {
        MayorBook.Festivity now = calendar().festivity();
        if (now == null || !now.state().equals(state)) {
            steps.fail("not " + state + ": " + now);
        }
        return now;
    }

    private void lose() {
        steps.add(() -> {
            server("clear @s hearthvalley:festival_bouquet");
            return true;
        });
        steps.add(() -> bouquets() == 0);
    }

    /** The mouse over the bouquet, or the ribbon, in the player's inventory. */
    private void tooltip(String name) {
        tooltip(name, FestivalCheck::bouquet);
    }

    private void tooltip(String name, java.util.function.Predicate<net.minecraft.world.item.ItemStack> which) {
        steps.add(() -> {
            BookDriver.screen(minecraft, 960, 540, 2);
            minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
            return true;
        });
        steps.add(() -> {
            // In creative the game opens the creative inventory instead: its last tab is the player's own.
            var screen = (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) minecraft.screen;
            if (screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen) {
                var select = net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab",
                        net.minecraft.world.item.CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(screen, net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.get(net.minecraft.world.item.CreativeModeTabs.INVENTORY));
            }
            var slot = screen.getMenu().slots.stream().filter(one -> which.test(one.getItem())).findFirst().orElseThrow();
            over(slot);
            LiveRunsClient.report("{}: {}", name, tip(slot.getItem()));
            return true;
        });
        shot(name);
        close();
    }

    private String tip(net.minecraft.world.item.ItemStack stack) {
        return stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(minecraft.level), minecraft.player,
                net.minecraft.world.item.TooltipFlag.NORMAL).stream().map(net.minecraft.network.chat.Component::getString).toList().toString();
    }

    private void over(net.minecraft.world.inventory.Slot slot) throws ReflectiveOperationException {
        var screen = (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) minecraft.screen;
        BookDriver.point(minecraft, screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8);
    }

    private static boolean bouquet(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof me.bytefox.hearthvalley.calendar.BouquetItem
                || stack.getItem() instanceof me.bytefox.hearthvalley.calendar.RibbonItem;
    }

    private int slot() {
        var inventory = minecraft.player.getInventory();
        return java.util.stream.IntStream.range(0, 36).filter(at -> bouquet(inventory.getItem(at))).findFirst().orElse(0);
    }

    private long bouquets() {
        return minecraft.player.getInventory().items.stream().filter(FestivalCheck::bouquet).count();
    }

    private long dropped() {
        return minecraft.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, minecraft.player.getBoundingBox().inflate(16),
                item -> bouquet(item.getItem())).size();
    }

    /** The Mayor's Book in the hand. */
    private void book() {
        var inventory = minecraft.player.getInventory();
        for (int at = 0; at < 9; at++) {
            if (inventory.getItem(at).getItem() instanceof me.bytefox.hearthvalley.book.MayorBookItem) {
                inventory.selected = at;
            }
        }
    }

    void server(String command) {
        minecraft.player.connection.sendCommand(command);
    }

    /** The mouse over the first choice beginning so, and a screenshot. */
    private void look(String name, String option) {
        steps.add(() -> {
            AbstractWidget button = button(option);
            if (button != null) {
                BookDriver.point(minecraft, button.getX() + 8, button.getY() + 6);
            }
            return button != null;
        });
        shot(name);
    }

    private void village(String name) {
        village(name, 960, 540, 2);
    }

    /** These colonists stand in a row this far in front of the player; in creative with commands. */
    private boolean beside(List<Integer> who, int far) {
        for (int i = 0; i < who.size(); i++) {
            String body = body(who.get(i));
            if (body != null) {
                server("execute at @s rotated ~ 0 run tp " + body + " ^" + (i % 2 == 0 ? 2 : -2) + " ^ ^" + far);
            }
        }
        return true;
    }

    /** The next day the village names its own. */
    private void ownChoice() {
        steps.add(() -> {
            clearChat();
            return command("holiday fair");
        });
        bell("10-own-fair");
        steps.add(() -> command("calendar next"));
        shot("10-own-choice");
        steps.add(() -> {
            LiveRunsClient.report("the village's own choice, {}", chat());
            return true;
        });
    }

    /** Under a roof only the salute is another one: what the book shows is seen in the open. */
    private void fair(boolean roof) {
        steps.add(() -> {
            clearChat();
            return command("holiday fair");
        });
        bell("10-fair");
        if (!roof) {
            village("11-fair-village-small", 640, 480, 2);
            village("11-fair-village-large", 1280, 800, 1);
            village("11-fair-village", 960, 540, 2);
            steps.add(() -> {
                // The block's title leads to the holiday's page.
                minecraft.screen.mouseClicked(BookDriver.sheet(minecraft, "bodyX") + 40, BookDriver.sheet(minecraft, "bodyY") + 47, 0);
                BookDriver.noMouse(minecraft);
                return true;
            });
            shot("11-fair-by-title");
        }
        page("11-fair-page", "fair", "choose");
        steps.add(() -> {
            List<MayorBook.Somebody> shown = calendar().festivity().people();
            nominees = shown.stream().map(MayorBook.Somebody::citizenId).toList();
            LiveRunsClient.report("nominated {}", shown);
            if (shown.size() != 3) {
                steps.fail("not three at the fair: " + shown);
            }
            best = shown.getLast().citizenId();
            return true;
        });
        close();
        talk(() -> best);
        press("14-best", "fair.best:");
        shot("15-praised");
        if (roof) {
            // Indoors: a roof for the while, of what nobody builds with.
            steps.add(() -> {
                server("execute at @s run fill ~-4 ~4 ~-4 ~4 ~4 ~4 sponge keep");
                return true;
            });
        }
        steps.calm();
        steps.add(() -> {
            blows = 0;
            waved = 0;
            return true;
        });
        close();
        steps.add(() -> {
            minecraft.player.setXRot(roof ? -5 : -45);
            return beside(nominees.stream().filter(id -> id != best).toList(), 6);
        });
        for (int i = 1; i <= 5; i++) {
            steps.snap("15-salute-" + i);
            // They have work to go to, and whoever nobody hears doesn't congratulate.
            steps.add(() -> beside(nominees.stream().filter(id -> id != best).toList(), 6));
        }
        steps.add(() -> {
            LiveRunsClient.report("{} blows of the hammer heard, the hand moved in {} ticks", blows, waved);
            if (blows != 3 || waved == 0) {
                steps.fail(blows + " blows of the hammer, the hand moved in " + waved + " ticks");
            }
            minecraft.player.setXRot(-8);
            if (minecraft.level.entitiesForRendering() instanceof Iterable<?> all) {
                for (Object one : all) {
                    if (one instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity) {
                        steps.fail("a rocket is still there");
                    }
                }
            }
            LiveRunsClient.report("{}", chat().stream().limit(12).toList());
            server("execute at @s run fill ~-4 ~4 ~-4 ~4 ~4 ~4 air replace sponge");
            return true;
        });
        steps.hurry();
        for (int i = 1; i <= (roof ? 4 : 20); i++) {
            steps.add(() -> beside(nominees.stream().filter(id -> id != best).toList(), 6));
            shot("15-congratulations-" + i);
        }
        steps.add(() -> command("bonus " + best));
        steps.add(() -> true);
        steps.add(() -> {
            LiveRunsClient.report("{}", chat().stream().filter(line -> line.startsWith("Colony life for")).toList());
            return true;
        });
        if (!roof) {
            title();
        }
        page("16-fair-done", "fair", "done");
        steps.add(() -> {
            LiveRunsClient.report("titles {}", calendar().titles());
            if (calendar().titles().stream().noneMatch(title -> title.citizenId() == best && title.percent() == 15)) {
                steps.fail("no title: " + calendar().titles());
            }
            return true;
        });
        close();
    }

    /** The title where the player meets it: in the talk, on the colonist's page and in the village's news. */
    private void title() {
        talk(() -> best);
        shot("15-title-in-talk");
        for (int large = 0; large < 2; large++) {
            int width = large == 0 ? 960 : 1280;
            int scale = large == 0 ? 2 : 1;
            village("15-book", width, width == 960 ? 540 : 800, scale);
            steps.add(() -> {
                BookDriver.hover(minecraft, BookDriver.sheet(minecraft, "bodyWidth") - 5, 4);
                return true;
            });
            shot("15-mood-tip-" + width);
            steps.add(() -> {
                BookDriver.tab(minecraft, BookDriver.PEOPLE);
                return true;
            });
            shot("15-titles-in-list-" + width);
            steps.add(() -> {
                BookDriver.person(minecraft, best);
                return true;
            });
            shot("15-title-on-page-" + width);
        }
        village("16-fair-done-village", 960, 540, 2);
    }

    private void again() {
        steps.scene("silent-bell", () -> {
            // Longer than the bell waits for a newcomer.
            for (int i = 0; i < 80; i++) {
                steps.add(() -> true);
            }
            steps.add(() -> {
                if (rung()) {
                    steps.fail("the bell rang again for who heard it: " + chat());
                }
                return true;
            });
        });
        steps.scene("years", () -> {
            for (String holiday : List.of("fair", "flowers", "harvest")) {
                String name = "17-after-restart-" + holiday;
                page(name, holiday, holiday.equals("fair") ? "done" : null);
                // The years are at the bottom of the page.
                steps.add(() -> {
                    minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + BookDriver.sheet(minecraft, "bodyWidth") - 30,
                            BookDriver.sheet(minecraft, "bodyY") + 100, 0, -100);
                    return true;
                });
                shot(name + "-years");
            }
            steps.add(() -> {
                LiveRunsClient.report("the years: {}", calendar().past());
                for (String holiday : List.of("flowers", "fair", "harvest")) {
                    if (calendar().past().stream().noneMatch(past -> past.holiday().equals(holiday))) {
                        steps.fail("nothing remembered of " + holiday);
                    }
                }
                return true;
            });
        });
    }

    private void bell(String name) {
        steps.add(this::rung);
        steps.add(() -> {
            LiveRunsClient.report("{}: {}", name, chat());
            return true;
        });
        shot(name);
    }

    /** The book opened anew at its home page, on a screen of this size. */
    private void village(String name, int width, int height, int scale) {
        close();
        steps.add(() -> {
            BookDriver.screen(minecraft, width, height, scale);
            book();
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            return true;
        });
        shot(name);
    }

    /** The holiday's page in the book, opened anew, with the state it should be in; null for any. */
    void page(String name, String holiday, String state) {
        close();
        steps.add(() -> {
            BookDriver.screen(minecraft, 960, 540, 2);
            book();
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.CALENDAR);
            return true;
        });
        steps.add(() -> {
            BookDriver.holiday(minecraft, holiday);
            BookDriver.noMouse(minecraft);
            MayorBook.Festivity now = calendar().festivity();
            LiveRunsClient.report("{}: {}", name, now);
            if (state != null && (now == null || !now.state().equals(state))) {
                steps.fail(name + " is not " + state + ": " + now);
            }
            return true;
        });
        shot(name);
    }

    void talk(java.util.function.IntSupplier who) {
        close();
        steps.add(() -> {
            minecraft.player.connection.sendChat(BRING + who.getAsInt());
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> true);
        steps.add(() -> command("menu " + who.getAsInt()));
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
    }

    /** The mouse over the first choice beginning so, a screenshot, and the choice made. */
    private void press(String name, String option) {
        steps.add(() -> {
            AbstractWidget button = button(option);
            if (button == null) {
                return false;
            }
            BookDriver.point(minecraft, button.getX() + 8, button.getY() + 6);
            return true;
        });
        shot(name);
        steps.add(() -> {
            LiveRunsClient.report("{}: {}", name == null ? option : name, options());
            String chosen = options().stream().filter(one -> one.startsWith(option)).findFirst().orElseThrow();
            BookDriver.noMouse(minecraft);
            pressed = chosen;
            before = line();
            choose(chosen);
            return true;
        });
        // A colonist who walked off that very second is out of reach: once they are back, again.
        steps.add(() -> {
            boolean heard = !options().contains(pressed) || !line().equals(before);
            if (!heard) {
                choose(pressed);
            }
            return heard;
        });
    }

    void choose(String option) throws ReflectiveOperationException {
        var choose = TalkMenuScreen.class.getDeclaredMethod("choose", String.class);
        choose.setAccessible(true);
        choose.invoke(minecraft.screen, option);
    }

    void close() {
        steps.add(() -> {
            minecraft.setScreen(null);
            return true;
        });
    }

    private void shot(String name) {
        if (name != null) {
            steps.shot(name);
        }
    }

    MayorBook.Calendar calendar() throws ReflectiveOperationException {
        return BookDriver.contents(minecraft).calendars().stream().filter(one -> one.colonyId() == colonyId).findFirst().orElseThrow();
    }

    /** The colony's grown people that the player can be brought to, by id. */
    List<Integer> colonists() {
        return IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens().values().stream()
                .filter(one -> !one.isChild()).map(one -> one.getId()).sorted(Comparator.naturalOrder()).toList();
    }

    private boolean command(String command) {
        minecraft.player.connection.sendCommand("hvdebug " + command);
        return true;
    }

    /** The day's line in the chat, in either language. */
    boolean rung() {
        return chat().stream().anyMatch(line -> line.startsWith("Today is ") || line.startsWith("Сегодня "));
    }

    @SuppressWarnings("unchecked")
    List<String> options() throws ReflectiveOperationException {
        if (!(minecraft.screen instanceof TalkMenuScreen)) {
            return List.of();
        }
        var field = TalkMenuScreen.class.getDeclaredField("options");
        field.setAccessible(true);
        return (List<String>) field.get(minecraft.screen);
    }

    String line() throws ReflectiveOperationException {
        if (!(minecraft.screen instanceof TalkMenuScreen)) {
            return "";
        }
        var field = TalkMenuScreen.class.getDeclaredField("line");
        field.setAccessible(true);
        return ((Component) field.get(minecraft.screen)).getString();
    }

    private AbstractWidget button(String option) throws ReflectiveOperationException {
        // What a holiday brings comes first on the screen.
        List<String> options = options().stream().sorted(Comparator.comparing(one -> me.bytefox.hearthvalley.calendar.HolidayActivities.choice(one) == null)).toList();
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).startsWith(option) && minecraft.screen.children().get(i) instanceof AbstractWidget button) {
                return button;
            }
        }
        return null;
    }

    void clearChat() {
        minecraft.gui.getChat().clearMessages(false);
    }

    List<String> chat() {
        return steps.chat();
    }

    /** One client tick; true when the check is over. */
    boolean tick() {
        if (best > 0 && minecraft.level != null) {
            for (net.minecraft.world.entity.Entity one : minecraft.level.entitiesForRendering()) {
                if (one instanceof com.minecolonies.api.entity.citizen.AbstractEntityCitizen body && body.swinging
                        && body.getCivilianID() == best) {
                    waved++;
                }
            }
        }
        if (!near.isEmpty() && minecraft.level != null && ticks++ % 10 == 0) {
            around(near);
        }
        return steps.tick();
    }
}
