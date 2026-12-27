package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import me.bytefox.hearthvalley.calendar.CandleBlock;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.network.HolidayRequest;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * {@code pair}: the holidays and both boxes with two real games on one server, each playing these same scenes as its own
 * player: the owner {@code Dev} and {@code Sam}, an officer and in the last scene only a friend. They meet at every place
 * that matters ({@link PairSetup}) and click in the same moment, twice each; what each then has is compared. Screenshots
 * {@code live-pair-<scene>-<player>-*.png} in the folder of each game.
 */
final class PairCheck {
    private static final String OK = "done";
    private static final String LATE = "late";
    /** Ticks of the client to wait for the other one: they may be a whole failed step behind. */
    private static final int LONG = 3000;
    private static final int DIAMONDS = 5;

    /** What the server told of the places both have come to. */
    private static final Map<String, String[]> GONE = new java.util.concurrent.ConcurrentHashMap<>();

    private final Minecraft minecraft = Minecraft.getInstance();
    private final FestivalCheck play;
    private final Scenes steps;
    private final boolean owner;
    private String scene;
    private int places;
    private int whom;
    private String clicked = "";
    private BlockPos theirs;

    PairCheck(FestivalCheck play, Scenes steps) {
        this.play = play;
        this.steps = steps;
        owner = minecraft.getUser().getName().equals(PairSetup.OWNER);
        scene("flowers", this::flowers);
        scene("fair", this::fair);
        scene("tournament", this::tournament);
        scene("harvest", this::harvest);
        scene("remembrance", this::remembrance);
        scene("exchange", this::exchange);
        scene("founding", this::founding);
        scene("present", this::present);
        // The last one: Sam is no officer any more.
        scene("friend", this::friend);
    }

    static void told(String words) {
        String[] parts = words.split("\\|", 3);
        GONE.put(parts[0], parts);
    }

    /** Whether both have come to this place; says so once. */
    static boolean gone(String place) {
        return GONE.remove(place) != null;
    }

    private void scene(String name, Runnable plays) {
        scene = name;
        places = 0;
        steps.scene(name, () -> {
            meet("stand");
            plays.run();
        });
    }

    private String shot(String name) {
        return minecraft.getUser().getName().toLowerCase(java.util.Locale.ROOT) + "-" + name;
    }

    // Meeting

    private void meet(String does) {
        meet(does, () -> "", (mine, others) -> true);
    }

    /** Both come here, the server does so, and what the owner and the other one have must be as {@code good} says. */
    private void meet(String does, Supplier<String> has, BiPredicate<String, String> good) {
        String place = scene + "-" + ++places;
        steps.add(() -> {
            minecraft.player.connection.sendChat(PairSetup.HERE + place + "|" + (owner ? does : "") + "|" + has.get());
            return true;
        });
        int[] waited = {0};
        Scenes.Quick wait = () -> {
            String[] gone = GONE.remove(place);
            if (gone == null) {
                if (++waited[0] > LONG) {
                    throw new IllegalStateException("the other one never came to " + place);
                }
                return false;
            }
            if (!good.test(gone[1], gone[2])) {
                steps.fail(place + ": the owner has '" + gone[1] + "', the other '" + gone[2] + "'");
            }
            return true;
        };
        steps.add(wait);
    }

    private static boolean one(String mine, String others) {
        return List.of(mine, others).stream().sorted().toList().equals(List.of(OK, LATE));
    }

    private static boolean each(String mine, String others) {
        return mine.equals(OK) && others.equals(OK);
    }

    private void pause(int count) {
        for (int i = 0; i < count; i++) {
            steps.add(() -> true);
        }
    }

    // Talking

    private void talk(IntSupplier who) {
        meet("");
        steps.add(() -> {
            whom = who.getAsInt();
            return true;
        });
        play.talk(() -> whom);
        // Said hello.
        pause(2);
    }

    /** The first choice of these in the order of the alphabet, the same one in both games. */
    private String choice(String start) throws ReflectiveOperationException {
        return play.options().stream().filter(one -> one.startsWith(start)).sorted().findFirst().orElse(null);
    }

    private void leads(String start) {
        steps.add(() -> {
            String choice = choice(start);
            if (choice == null) {
                return false;
            }
            play.choose(choice);
            return true;
        });
    }

    /** Both click the same choice in the same moment, two times each; {@link #OK} or {@link #LATE} comes out for each. */
    private void clash(String start, String picture, BiPredicate<String, String> good) {
        steps.add(() -> choice(start) != null);
        if (picture != null) {
            steps.shot(shot(picture));
        }
        steps.add(() -> {
            clicked = choice(start);
            return true;
        });
        meet("");
        Scenes.Quick twice = () -> {
            TalkMenuChoice choice = new TalkMenuChoice(play.colonyId(), whom, clicked);
            PacketDistributor.sendToServer(choice);
            PacketDistributor.sendToServer(choice);
            return true;
        };
        steps.add(twice);
        pause(4);
        steps.shot(shot((picture == null ? "" : picture + "-") + "answer"));
        meet("", this::outcome, good);
    }

    private String outcome() {
        try {
            String line = play.line();
            LiveRunsClient.report("{} with {}: {}", clicked, whom, line);
            return List.of("late", "harvest.with.who").stream().anyMatch(key -> line.equals(Component.translatable("hearthvalley.menu." + key).getString()))
                    ? LATE : OK;
        } catch (ReflectiveOperationException e) {
            return e.toString();
        }
    }

    // The book

    private String state() {
        try {
            MayorBook.Festivity now = play.calendar().festivity();
            return now == null ? "none" : now.state();
        } catch (ReflectiveOperationException e) {
            return e.toString();
        }
    }

    /** The holiday's page in both games, and what it says there to each. */
    private void page(String name, String holiday, BiPredicate<String, String> good) {
        play.page(name == null ? null : shot(name), holiday, null);
        meet("", this::state, good);
    }

    private void begins(String holiday) {
        steps.add(() -> {
            play.clearChat();
            return true;
        });
        meet("hvdebug holiday " + holiday);
        steps.add(() -> play.rung() || play.rungQuietly());
    }

    // The scenes

    /** The same bouquet asked of the same colonist by both: each has one, and only the first brings the two together. */
    private void flowers() {
        begins("flowers");
        page("1-page", "flowers", (mine, others) -> mine.equals("choose") && others.equals("choose"));
        talk(() -> play.colonists().getFirst());
        leads("bouquet");
        clash("bouquet.for:", "2-whom", PairCheck::each);
        meet("", () -> own() + "", (mine, others) -> mine.equals("1") && others.equals("1"));
        steps.add(() -> {
            theirs = new BlockPos(Integer.parseInt(clicked.split(":")[1]), 0, 0);
            return true;
        });
        talk(() -> theirs.getX());
        clash("bouquet.give:", "3-give", PairCheck::one);
        play.close();
        page("4-page", "flowers", (mine, others) -> mine.equals("done") != others.equals("done"));
        play.close();
    }

    private void fair() {
        begins("fair");
        page("1-page", "fair", (mine, others) -> mine.equals("choose") && others.equals("choose"));
        steps.add(() -> {
            whom = play.calendar().festivity().people().getLast().citizenId();
            return true;
        });
        talk(() -> whom);
        clash("fair.best:", "2-best", PairCheck::one);
        play.close();
        page("3-page", "fair", (mine, others) -> mine.equals("done") && others.equals("done"));
        play.close();
    }

    private void tournament() {
        steps.add(() -> {
            List<Integer> adults = play.colonists();
            if (owner) {
                play.server("gamerule doDaylightCycle false");
                play.server("gamerule doMobSpawning false");
                play.server("time add " + Math.floorMod(1000 - minecraft.level.getDayTime(), 24000L));
                minecraft.player.connection.sendChat(GuardSetup.ASK + adults.get(0) + ":5," + adults.get(1) + ":3");
            }
            return true;
        });
        // The mod's own day begins a while after a midnight.
        pause(16);
        begins("tournament");
        page("1-page", "tournament", (mine, others) -> mine.equals("choose") && others.equals("choose"));
        talk(() -> play.colonists().get(1));
        clash("ribbon.give", "2-give", PairCheck::each);
        play.close();
        page("3-page", "tournament", (mine, others) -> mine.equals("given") && others.equals("given"));
        play.close();
        meet("hvdebug festival evening");
        pause(20);
        talk(() -> play.colonists().get(1));
        clash("ribbon.back", "4-back", PairCheck::each);
        play.close();
        meet("", () -> own() + "", (mine, others) -> mine.equals("1") && others.equals("1"));
    }

    private void harvest() {
        begins("harvest");
        steps.add(() -> {
            play.server("item replace entity @s hotbar.1 with bread 16");
            minecraft.player.getInventory().selected = 1;
            return true;
        });
        steps.add(() -> {
            if (owner) {
                // Those who can share it stand behind.
                List<Integer> adults = play.colonists();
                play.near(adults.subList(1, 5));
            }
            return minecraft.player.getMainHandItem().is(Items.BREAD);
        });
        talk(() -> play.colonists().getFirst());
        leads("harvest:");
        clash("harvest.with:", "1-whom", PairCheck::one);
        steps.add(() -> {
            play.near(List.of());
            return true;
        });
        meet("", () -> count(Items.BREAD) + "", (mine, others) -> Integer.parseInt(mine) + Integer.parseInt(others) == 31);
        play.close();
        page("2-page", "harvest", (mine, others) -> !mine.equals(others));
        play.close();
    }

    /** Each takes a candle for one of the departed and puts it down before them. */
    private void remembrance() {
        play.remembranceFor(owner);
        meet("");
        page("1-page", "remembrance", (mine, others) -> mine.equals("choose") && others.equals("choose"));
        steps.add(() -> {
            String who = play.calendar().festivity().people().stream().map(MayorBook.Somebody::note).filter(note -> note.startsWith("for:"))
                    .map(note -> note.substring(4)).sorted().findFirst().orElseThrow();
            clicked = "candle:" + who;
            return true;
        });
        meet("");
        steps.add(this::asksTwice);
        pause(2);
        meet("", () -> own() + "", (mine, others) -> mine.equals("1") && others.equals("1"));
        play.close();
        steps.add(() -> {
            // In creative a candle put down stays in the hand.
            play.server("gamemode survival");
            return true;
        });
        play.putCandle();
        pause(3);
        meet("", () -> candles() + "", (mine, others) -> mine.equals("2") && others.equals("2"));
        steps.shot(shot("2-candles"));
        // Once it has been put down there is no other.
        steps.add(this::asksTwice);
        pause(2);
        meet("", () -> own() + "", (mine, others) -> mine.equals("0") && others.equals("0"));
        page("3-page", "remembrance", (mine, others) -> mine.equals("done") && others.equals("done"));
        play.close();
    }

    private boolean asksTwice() {
        PacketDistributor.sendToServer(new HolidayRequest(play.colonyId(), clicked));
        PacketDistributor.sendToServer(new HolidayRequest(play.colonyId(), clicked));
        return true;
    }

    /** One helps the newcomer; the other had asked the same helper. */
    private void founding() {
        int[] lived = {0};
        steps.add(() -> {
            lived[0] = play.colonists().size();
            return true;
        });
        meet("hvdebug holiday fair");
        steps.add(() -> {
            if (owner) {
                minecraft.player.connection.sendChat(FestivalCheck.NEWCOMER);
            }
            return true;
        });
        steps.add(() -> play.colonists().size() > lived[0]);
        // They are somebody the mayor can walk up to only once they have settled in.
        pause(10);
        meet("hvdebug calendar set winter 24");
        steps.add(() -> {
            play.clearChat();
            return true;
        });
        meet("hvdebug calendar next");
        steps.add(play::rung);
        page("1-page", "founding", (mine, others) -> mine.equals("choose") && others.equals("choose"));
        steps.add(() -> {
            whom = play.calendar().festivity().people().getFirst().citizenId();
            return true;
        });
        talk(() -> whom);
        leads("founding.help");
        steps.add(() -> choice("founding.ask:") != null);
        steps.shot(shot("2-helpers"));
        steps.add(() -> {
            clicked = choice("founding.ask:");
            theirs = new BlockPos(Integer.parseInt(clicked.split(":")[1]), 0, 0);
            play.choose(clicked);
            return true;
        });
        pause(3);
        page(null, "founding", (mine, others) -> mine.equals("ask") && others.equals("ask"));
        talk(() -> theirs.getX());
        clash("founding.", "3-agree", PairCheck::one);
        play.close();
        page("4-page", "founding", (mine, others) -> mine.equals("done") != others.equals("done"));
        play.close();
    }

    /** A box each; the other one's lets nothing in or out. The next day both are opened while their mayors wait. */
    private void exchange() {
        steps.add(() -> {
            play.server("gamemode survival");
            play.server("effect give @s minecraft:resistance infinite 4 true");
            play.server("effect give @e[type=minecolonies:citizen] minecraft:resistance infinite 4 true");
            return true;
        });
        begins("gift_exchange");
        page("1-page", "gift_exchange", (mine, others) -> mine.equals("choose") && others.equals("choose"));
        play.prepare();
        meet("", () -> own() + "", (mine, others) -> mine.equals("1") && others.equals("1"));
        play.close();
        // The owner's first: both may be for the same home.
        if (owner) {
            puts();
            meet("");
            meet("");
        } else {
            meet("");
            puts();
            meet("");
        }
        steps.shot(shot("2-box"));
        steps.add(() -> {
            play.server("item replace entity @s hotbar.6 with diamond " + DIAMONDS);
            return true;
        });
        whereabouts();
        steps.add(() -> {
            play.server("tp @s " + (theirs.getX() + 0.5) + " " + theirs.getY() + " " + (theirs.getZ() + 2.5) + " 180 30");
            minecraft.player.getInventory().selected = 6;
            return true;
        });
        pause(2);
        steps.add(() -> {
            play.use(theirs);
            minecraft.player.getInventory().selected = 8;
            return true;
        });
        steps.shot(shot("3-others"));
        steps.add(() -> {
            play.use(theirs);
            return true;
        });
        pause(2);
        meet("", () -> count(Items.DIAMOND) + " " + play.tied(), (mine, others) -> mine.equals(DIAMONDS + " true") && others.equals(DIAMONDS + " true"));
        steps.add(() -> {
            play.clearChat();
            return true;
        });
        meet("hvdebug calendar next");
        // Before either goes to a box: a colonist who is near may open it at once.
        page("4-page", "gift_exchange", (mine, others) -> mine.equals("opens") && others.equals("opens"));
        play.close();
        steps.add(() -> {
            play.server("tp @s " + (play.box().getX() + 0.5) + " " + play.box().getY() + " " + (play.box().getZ() + 3.5) + " 180 20");
            return true;
        });
        play.lucky("^ ^ ^12");
        play.within(6000, () -> play.tied() == null);
        play.within(600, () -> play.chat().stream().anyMatch(line -> line.contains(" your gift: ")));
        steps.shot(shot("5-opened"));
        meet("", () -> play.chat().stream().filter(line -> line.contains(" your gift: ")).count() + "", (mine, others) -> mine.equals("1") && others.equals("1"));
        page("6-page", "gift_exchange", (mine, others) -> true);
        play.close();
    }

    private void puts() {
        play.putBox(null);
        play.holds("like");
        play.lucky("~40 ~20 ~");
        play.fills();
    }

    /** Each learns where the other's box stands. */
    private void whereabouts() {
        String place = scene + "-" + (places + 1);
        meet("", () -> play.box().getX() + " " + play.box().getY() + " " + play.box().getZ(), (mine, others) -> {
            String[] at = (owner ? others : mine).split(" ");
            theirs = new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
            LiveRunsClient.report("{}: the other's box at {}", place, theirs);
            return !mine.equals(others);
        });
    }

    /** The box for any day: both fill it at once, both open it at once, and one leaves the game with the click. */
    private void present() {
        steps.add(() -> {
            play.server("gamemode survival");
            play.server("item replace entity @s hotbar.6 with diamond " + DIAMONDS);
            if (owner) {
                play.server("item replace entity @s hotbar.5 with hearthvalley:present_box");
                minecraft.player.getInventory().selected = 5;
            }
            return true;
        });
        // Between the two of them, two blocks ahead.
        steps.add(() -> {
            theirs = minecraft.player.blockPosition().offset(owner ? -1 : 1, 0, 2);
            if (owner) {
                play.server("execute as @s run fill " + at(theirs.offset(-2, 0, -2)) + " " + at(theirs.offset(2, 2, 1)) + " air");
                play.server("fill " + at(theirs.offset(-2, -1, -2)) + " " + at(theirs.offset(2, -1, 1)) + " stone");
            }
            return true;
        });
        pause(3);
        steps.add(() -> {
            if (owner) {
                play.use(theirs.below());
            }
            return true;
        });
        steps.add(() -> presentTied() != null);
        steps.add(() -> {
            minecraft.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, theirs.getCenter());
            minecraft.player.getInventory().selected = 6;
            return true;
        });
        // The box takes no second click for a few ticks: a hurrying server has them behind it before the other game's click comes.
        steps.calm();
        pause(2);
        meet("");
        steps.add(this::usesTwice);
        pause(3);
        steps.shot(shot("1-tied"));
        meet("", () -> count(Items.DIAMOND) + " " + presentTied(), (mine, others) -> sum(mine, others) == 2 * DIAMONDS - 1 && mine.endsWith("true"));
        steps.add(() -> {
            minecraft.player.getInventory().selected = 8;
            return true;
        });
        pause(2);
        meet("");
        steps.add(this::usesTwice);
        steps.shot(shot("2-open"));
        pause(6);
        gathers();
        meet("", () -> count(Items.DIAMOND) + " " + presentTied(), (mine, others) -> sum(mine, others) == 2 * DIAMONDS && !mine.endsWith("true"));
        // Sam puts one in and is gone in the same tick; the game joins again from its title screen.
        int[] before = {0};
        steps.add(() -> {
            before[0] = count(Items.DIAMOND);
            minecraft.player.getInventory().selected = java.util.stream.IntStream.range(0, 9)
                    .filter(slot -> minecraft.player.getInventory().getItem(slot).is(Items.DIAMOND)).findFirst().orElse(6);
            return true;
        });
        if (owner) {
            steps.add(() -> {
                play.server("setblock " + at(theirs) + " hearthvalley:present_box");
                return true;
            });
        }
        pause(3);
        meet("");
        if (!owner) {
            steps.add(() -> {
                play.use(theirs);
                minecraft.level.disconnect();
                minecraft.disconnect(new TitleScreen());
                return true;
            });
        }
        pause(5);
        meet("", () -> count(Items.DIAMOND) + " " + presentTied(), (mine, others) -> sum(mine, others) == 2 * DIAMONDS - 1 && mine.endsWith("true"));
        steps.shot(shot("3-left"));
        steps.add(() -> {
            minecraft.player.getInventory().selected = 8;
            if (owner) {
                play.use(theirs);
            }
            return true;
        });
        pause(6);
        gathers();
        meet("", () -> count(Items.DIAMOND) + " " + presentTied(), (mine, others) -> sum(mine, others) == 2 * DIAMONDS);
    }

    private boolean usesTwice() {
        play.use(theirs);
        play.use(theirs);
        return true;
    }

    /** What lies there goes to the owner. */
    private void gathers() {
        steps.add(() -> {
            if (owner) {
                play.server("tp @e[type=item,distance=..12] @s");
            }
            return true;
        });
        pause(4);
    }

    private static int sum(String mine, String others) {
        return Integer.parseInt(mine.split(" ")[0]) + Integer.parseInt(others.split(" ")[0]);
    }

    private Boolean presentTied() {
        var state = minecraft.level.getBlockState(theirs);
        return state.getBlock() instanceof PresentBoxBlock
                ? (Boolean) state.getValue(state.getProperties().stream().filter(one -> one.getName().equals("full")).findFirst().orElseThrow()) : null;
    }

    /** Sam is only a friend now: every page says who decides, no menu offers a thing, and what a changed game would send does nothing. */
    private void friend() {
        // There is no Night of Remembrance before somebody has died.
        play.remembranceFor(owner);
        meet("friend");
        for (String holiday : List.of("flowers", "tournament", "harvest", "remembrance", "gift_exchange", "fair")) {
            begins(holiday);
            page("1-" + holiday, holiday, (mine, others) -> !mine.equals("guest") && others.equals("guest"));
            steps.add(() -> {
                if (!owner && List.of("remembrance", "gift_exchange").contains(holiday)) {
                    clicked = holiday.equals("remembrance") ? play.calendar().festivity().people().stream().map(MayorBook.Somebody::note).filter(note -> note.startsWith("for:"))
                            .map(note -> "candle:" + note.substring(4)).findFirst().orElseThrow() : ExchangeWords.ask(play.colonists().getFirst());
                    asksTwice();
                }
                return true;
            });
            pause(2);
            meet("", () -> own() + "", (mine, others) -> others.equals("0"));
            play.close();
        }
        // The fair is today.
        page(null, "fair", (mine, others) -> true);
        steps.add(() -> {
            whom = play.calendar().festivity().people().getLast().citizenId();
            minecraft.player.connection.sendChat(FestivalCheck.BRING + whom);
            minecraft.setScreen(null);
            return true;
        });
        pause(3);
        steps.add(() -> {
            PacketDistributor.sendToServer(new TalkMenuOpen(play.colonyId(), whom));
            return true;
        });
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
        pause(2);
        steps.shot(shot("2-menu"));
        meet("", () -> {
            try {
                return play.options().stream().filter(one -> one.startsWith("fair")).findFirst().orElse("");
            } catch (ReflectiveOperationException e) {
                return e.toString();
            }
        }, (mine, others) -> {
            clicked = mine;
            return mine.startsWith("fair.best:") && others.isEmpty();
        });
        steps.add(() -> {
            if (!owner) {
                PacketDistributor.sendToServer(new TalkMenuChoice(play.colonyId(), whom, clicked));
            }
            return true;
        });
        pause(3);
        page(null, "fair", (mine, others) -> mine.equals("choose") && others.equals("guest"));
        // The owner decides, and the friend reads of it.
        talk(owner);
        page("3-decided", "fair", (mine, others) -> mine.equals("done") && others.equals("done"));
        play.close();
    }

    private void talk(boolean chooses) {
        play.close();
        if (chooses) {
            play.talk(() -> whom);
            steps.add(() -> choice("fair.best:") != null);
            leads("fair.best:");
            pause(3);
            play.close();
        }
        meet("");
    }

    // Counting

    private int count(net.minecraft.world.item.Item item) {
        return minecraft.player.getInventory().countItem(item);
    }

    /** The holidays' own things on the player: a bouquet, a ribbon, a candle, a box. */
    private long own() {
        return minecraft.player.getInventory().items.stream().filter(stack -> HolidayItem.read(stack).isPresent()).mapToInt(ItemStack::getCount).sum();
    }

    private long candles() {
        return BlockPos.betweenClosedStream(minecraft.player.blockPosition().offset(-6, -3, -6), minecraft.player.blockPosition().offset(6, 3, 6))
                .filter(at -> minecraft.level.getBlockState(at).getBlock() instanceof CandleBlock).count();
    }

    private static String at(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }
}
