package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.requests.HuntErrand;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

/**
 * A mayor's book of a made-up colony of a hundred, to look at its pages full: MineColonies' own names, among them the
 * widest the game can make, long jobs, pairs, news and letters. Only shown on the client; the server knows none of them.
 */
final class BigBook {
    private static final int COLONY = 9999;
    private static final int PEOPLE = 100;
    private static final String[] JOBS = {"builder", "deliveryman", "netherworker", "farmer", "concretemixer", "researcher", "combattraining",
            "healer", "cook", "knight", "lumberjack", "glassblower", "beekeeper", "student", "teacher", "ranger"};
    private static final String[] HUTS = {"netherworker", "cook", "builder", "farmer", "school", "warehouse", "library", "tavern", "residence"};
    /** As many as a colonist has tastes for, so that nothing stands in two of them. */
    private static final String[] FOOD = {"bread", "cake", "apple", "cookie", "carrot", "poppy", "book", "bone", "stick", "diamond",
            "emerald", "honey_bottle", "lantern", "feather", "string", "clock", "compass", "painting", "candle", "egg", "sugar", "melon_slice",
            "flint", "leather"};
    /** The one with the longest words about them first. */
    private static final String[] CHARACTERS = {"proud", "caring", "worrier", "optimist"};
    private static final String[] LETTERS = {"gift.caring.1", "note.chatterbox.3", "note.optimist.1", "thanks.worrier.1", "note.caring.1",
            "note.optimist.2", "thanks.caring.2", "note.caring.2", "gift_special.caring.2", "note.optimist.3", "note.thinker.3", "gift_special.worrier.2"};

    /**
     * A hundred with every kind of trouble, a colony of five with two, a small one hungry with a
     * grudge and two hidden, a quiet day in a colony of a hundred, and seven with everything the other pages rarely
     * show: someone without friends and nothing known of them, birthdays on one day and on a holiday, no letters.
     */
    enum Scene {
        FULL, FEW, HARD, CALM, EDGES
    }

    private BigBook() {
    }

    /** @param real the book of the world's own colony, for its holidays */
    static MayorBook.Contents of(MayorBook.Contents real, Scene scene) throws IOException {
        List<String> names = names();
        int size = scene == Scene.FEW ? 5 : scene == Scene.HARD || scene == Scene.EDGES ? 7 : PEOPLE;
        Random random = new Random(7);
        List<MayorBook.Friend> friends = new ArrayList<>();
        List<MayorBook.Known> album = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            boolean stranger = i % 19 == 18 || scene == Scene.EDGES && i == 3;
            String status = new String[] {"", "", "", "", "lonely", "odds", "grief"}[random.nextInt(7)];
            friends.add(new MayorBook.Friend("Bytefox", COLONY, i, names.get(i), "com.minecolonies.job." + JOBS[(i + 2) % JOBS.length],
                    stranger ? 0 : random.nextInt(11), stranger ? -1 : Math.max(0, 60 - i * 2 / 3), status, i == 0 || i == 5, i == 0 || i == 6,
                    i == 20 || i == 21, false, place(i)));
            int known = stranger ? 0 : (i * 11 + 3) % 24;
            List<List<String>> tastes = new ArrayList<>();
            int at = 0;
            for (int count : new int[] {3, 7, 6, 5, 3}) {
                List<String> items = new ArrayList<>();
                for (int k = 0; k < count; k++) {
                    items.add(at++ < known ? "minecraft:" + FOOD[(at + i) % FOOD.length] : "");
                }
                tastes.add(items);
            }
            album.add(new MayorBook.Known(COLONY, i, names.get(i), tastes, i % 3, i % 3, i % 2 == 0 ? "level" : "", i % 4,
                    i % 4 == 3 ? List.of() : List.of((i + 8) % size, (i + 11) % size, (i + 15) % size), i % 5 == 0 ? List.of((i + 4) % size) : List.of(),
                    i == 2 && known > 0 ? List.of(tastes.get(0).get(0)) : List.of(), i % 2 == 0 ? new MayorBook.Date(2, 17, 0) : null,
                    stranger ? "" : CHARACTERS[i % CHARACTERS.length], i + 1));
        }
        MayorBook.Date today = new MayorBook.Date(2, 14, 2);
        Effect good = new Effect(0.05, 0.10, 0.05);
        ColonyLife.Steps steps = new ColonyLife.Steps(good, new Effect(0.07, 0.15, 0.10), false);
        MayorBook.Village village = switch (scene) {
            case FEW -> new MayorBook.Village("Bytefox", COLONY, 41, "even", 1, 6.8, "worry", "illness", 4, 3, 0, 1,
                    List.of(need("homeless", 0, 2, "alert.homeless.worrier.1", 2), need("neighbor_lonely", 0, 1, "alert.neighbor_lonely.caring.1", 3)),
                    List.of(news("lonely", names, 3), news("milestone.friend", names, 2, 1)), 0, List.of(news("bond.friends", names, 1, 4)), 0,
                    List.of(3), List.of(), List.of(List.of(1, 4), List.of(1, 2), List.of(2, 4)), Effect.NONE, steps, today);
            // The place of the last is unknown, that of the one they quarrel with isn't.
            case HARD, EDGES -> new MayorBook.Village("Bytefox", COLONY, 23, "cold", -1, 4.1, "worry", "illness", 4, 0, 1, 0,
                    List.of(need("hungry", 0, 2, "bark.hungry.worrier.2", 2), need("grudge", 0, 3, "alert.grudge.proud.1", 3),
                            hidden("homeless", 1), hidden("homeless", 4), need("neighbor_quarrel", 0, 1, "alert.neighbor_quarrel.caring.1", 5, 6)),
                    List.of(), 0, List.of(news("bond.odds", names, 5, 6)), 0, List.of(), List.of(List.of(5, 6)), List.of(), Effect.NONE, steps, today);
            case CALM -> new MayorBook.Village("Bytefox", COLONY, 92, "warm", 0, 8.9, "festive", "holiday", 84, 61, 0, 0, List.of(),
                    List.of(), 0, List.of(news("milestone.close", names, 32, 33), news("grown_up", names, 34)), 0, List.of(), List.of(), pairs(48),
                    new Effect(0.10, 0.20, 0.15), new ColonyLife.Steps(good, new Effect(0.10, 0.20, 0.15), true), today);
            default -> new MayorBook.Village("Bytefox", COLONY, 68, "warm", 1, 7.4, "calm", "", 84, 61, 7, 9, everyone(),
                    List.of(news("comfort", names, 35, 36), news("care", names, 37, 38), news("lonely", names, 39), news("bond.friends", names, 40, 41),
                            news("milestone.friend", names, 42, 43)), 3,
                    List.of(news("bond.odds", names, 0, 4), news("bond.friends", names, 30, 31), news("milestone.close", names, 32, 33), news("grown_up", names, 34)), 0,
                    IntStream.range(24, 33).boxed().toList(), List.of(List.of(0, 1), List.of(2, 4), List.of(12, 13), List.of(14, 15), List.of(16, 17),
                    List.of(18, 19), List.of(5, 6)), pairs(48), good, steps, today);
        };
        List<MayorBook.Day> holidays = new ArrayList<>(real.calendars().isEmpty() ? List.of() : real.calendars().get(0).holidays());
        int days = real.calendars().isEmpty() ? 24 : real.calendars().get(0).seasonDays();
        int autumn = 2 * days;
        // Those a new colony doesn't keep yet.
        for (MayorBook.Day day : List.of(new MayorBook.Day(0, "founding"), new MayorBook.Day(autumn + 18, "remembrance"))) {
            if (holidays.stream().noneMatch(one -> one.what().equals(day.what()))) {
                holidays.add(day);
            }
        }
        MayorBook.Year year = new MayorBook.Year(12, 3, 1, 9, 6, 4);
        int harvest = holidays.stream().filter(day -> day.what().equals("harvest")).mapToInt(MayorBook.Day::day).findFirst().orElse(autumn + 10);
        List<MayorBook.Birthday> birthdays = scene == Scene.EDGES ? List.of(new MayorBook.Birthday(autumn + 13, 0), new MayorBook.Birthday(autumn + 13, 1),
                new MayorBook.Birthday(autumn + 13, 2), new MayorBook.Birthday(harvest, 4), new MayorBook.Birthday(harvest, 5),
                new MayorBook.Birthday(autumn + 14, 6)) : List.of(new MayorBook.Birthday(autumn + 4, 1),
                new MayorBook.Birthday(autumn + 13, 0), new MayorBook.Birthday(autumn + 16, 2), new MayorBook.Birthday(autumn + 20, Math.min(7, size - 1)));
        MayorBook.Calendar calendar = new MayorBook.Calendar("Bytefox", COLONY, today, true, "", days, holidays, birthdays, year, year, names.subList(90, 94), null, List.of(), List.of());
        List<MayorBook.Letter> letters = new ArrayList<>();
        for (int i = 0; i < LETTERS.length; i++) {
            boolean gift = LETTERS[i].startsWith("gift");
            letters.add(new MayorBook.Letter(1_000_000 + i, i == 2 ? "" : names.get(i), "hearthvalley.line.letter." + LETTERS[i], "",
                    // The ninth's present has the longest name.
                    gift ? "{count:1,id:\"minecraft:" + (i == 8 ? "waxed_weathered_cut_copper_stairs" : "bread") + "\"}" : "", i > 1, !gift, new MayorBook.Date(2, 13 - i, 2), COLONY));
        }
        return new MayorBook.Contents(friends, album, 31, List.of(village),
                scene == Scene.EDGES ? List.of(calendar, calendar) : List.of(calendar), scene == Scene.EDGES ? List.of() : letters, new MayorBook.Board(2, 2, 14, requests(scene, names)),
                new MayorBook.Chronicle(1, -1));
    }

    /**
     * Full: one taken, seven free, three of other players. Few: two taken and nothing more. Hard: two taken, the term of one
     * nearly up, the other a hunt, and three free, two of them hunts: for monsters and for what they drop. Calm: none at all. Edges: one done, one with another day
     * for it, and three that ended today, a hunt without monsters among them.
     */
    private static List<MayorBook.Asked> requests(Scene scene, List<String> names) {
        Component builder = Component.translatable("com.minecolonies.job.builder");
        MayorBook.Asked lantern = thing(MayorBook.Standing.MINE, "bring", 2, names, 4, Items.LANTERN, 6, 2, 11, builder);
        return switch (scene) {
            case FULL -> List.of(lantern, about(MayorBook.Standing.FREE, "check_on", 3, names, 1, 4, 0),
                    thing(MayorBook.Standing.FREE, "bring", 0, names, 0, Items.APPLE, 6, 0, 0, builder), thing(MayorBook.Standing.FREE, "bring", 7, names, 1, Items.LAPIS_LAZULI, 16, 0, 14, null),
                    about(MayorBook.Standing.FREE, "reconcile", 8, names, 0, 11, 0, 9), about(MayorBook.Standing.FREE, "check_on", 13, names, 1, 5, 1),
                    thing(MayorBook.Standing.FREE, "bring", 14, names, 1, Items.WAXED_WEATHERED_CUT_COPPER_STAIRS, 64, 0, 32, builder),
                    thing(MayorBook.Standing.FREE, "bring", 21, names, 0, Items.COMPASS, 1, 0, 9, null),
                    taken(thing(MayorBook.Standing.OTHERS, "bring", 10, names, 3, Items.COMPASS, 1, 0, 0, null), "Sam"),
                    taken(about(MayorBook.Standing.OTHERS, "check_on", 11, names, 8, 0, 1), "WWWWWWWWWWWWWWWW"), taken(about(MayorBook.Standing.OTHERS, "reconcile", 12, names, 1, 0, 2, 3), "Alex"));
            case FEW -> List.of(lantern, apples(MayorBook.Standing.MINE, 1, names, 3, 3));
            case HARD -> List.of(about(MayorBook.Standing.MINE, "reconcile", 5, names, 1, 11, 5, 6), hunt(MayorBook.Standing.MINE, 2, names, 4, EntityType.ZOMBIE.getDescription(), 10, 7, 9),
                    hunt(MayorBook.Standing.FREE, 1, names, 1, Component.translatable("hearthvalley.request.hunt.hostile"), 25, 0, 26),
                    apples(MayorBook.Standing.FREE, 4, names, 1, 0), thing(MayorBook.Standing.FREE, "hunt", 3, names, 1, Items.BONE, 12, 0, 9, null));
            case CALM -> List.of();
            case EDGES -> List.of(about(MayorBook.Standing.DONE, "check_on", 1, names, 0, 4, 2), thing(MayorBook.Standing.MINE, "bring", 2, names, 0, Items.LANTERN, 6, 6, 11, builder),
                    thing(MayorBook.Standing.FAILED, "bring", 3, names, 0, Items.BREAD, 4, 0, 0, null), closed(about(MayorBook.Standing.CLOSED, "check_on", 0, names, 0, 0, 4), Ending.AUTHOR_GONE),
                    closed(hunt(MayorBook.Standing.CLOSED, 7, names, 0, EntityType.WITHER_SKELETON.getDescription(), 3, 0, 0), HuntErrand.NO_MONSTERS),
                    about(MayorBook.Standing.FREE, "check_on", 6, names, 1, 3, 5));
        };
    }

    private static MayorBook.Asked thing(MayorBook.Standing standing, String kind, int author, List<String> names, int due, Item item, int count, int have, int emeralds,
                                         Component whose) {
        ItemStack stack = new ItemStack(item, count);
        return new MayorBook.Asked(COLONY, standing, kind, author, names.get(author), due, stack.getHoverName(), count, stack, have, money(emeralds), whose, "", List.of(), 0, 0, "");
    }

    /** Monsters to kill, so many of them killed already. */
    private static MayorBook.Asked hunt(MayorBook.Standing standing, int author, List<String> names, int due, Component whom, int count, int killed, int emeralds) {
        return new MayorBook.Asked(COLONY, standing, "hunt", author, names.get(author), due, whom, count, ItemStack.EMPTY, killed, money(emeralds), null, "", List.of(), 0, 0, "");
    }

    /** About one colonist, or two at odds with one mistake made. */
    private static MayorBook.Asked about(MayorBook.Standing standing, String kind, int author, List<String> names, int due, int emeralds, int... who) {
        List<MayorBook.Side> sides = new ArrayList<>();
        for (int one : who) {
            sides.add(new MayorBook.Side(one, names.get(one), who.length > 1 && one != author, false));
        }
        String others = String.join(", ", sides.stream().filter(side -> side.citizenId() != author).map(MayorBook.Side::name).toList());
        return new MayorBook.Asked(COLONY, standing, kind, author, names.get(author), due, Component.literal(others), 1, ItemStack.EMPTY, 0, money(emeralds), null, "", sides,
                who.length > 1 ? 1 : 0, who.length > 1 ? 3 : 0, "");
    }

    /** Two apples for each of three; the player's are given to the first already. */
    private static MayorBook.Asked apples(MayorBook.Standing standing, int author, List<String> names, int due, int have) {
        boolean mine = standing == MayorBook.Standing.MINE;
        List<MayorBook.Side> sides = IntStream.of(5, 6, 8).mapToObj(one -> new MayorBook.Side(one, names.get(one), mine && one == 5, false)).toList();
        String waiting = String.join(", ", sides.stream().filter(side -> !side.done()).map(MayorBook.Side::name).toList());
        return new MayorBook.Asked(COLONY, standing, "deliver", author, names.get(author), due, Component.literal(waiting), mine ? 4 : 6, new ItemStack(Items.APPLE, 2), have, money(7), null, "",
                sides, 0, 0, "");
    }

    private static List<ItemStack> money(int emeralds) {
        return emeralds == 0 ? List.of() : List.of(new ItemStack(Items.EMERALD, emeralds));
    }

    private static MayorBook.Asked taken(MayorBook.Asked one, String taker) {
        return new MayorBook.Asked(one.colonyId(), one.standing(), one.kind(), one.author(), one.name(), one.due(), one.what(), one.count(), one.icon(), 0, List.of(), null, taker,
                List.of(), 0, 0, "");
    }

    private static MayorBook.Asked closed(MayorBook.Asked one, String reason) {
        return new MayorBook.Asked(one.colonyId(), one.standing(), one.kind(), one.author(), one.name(), 0, one.what(), one.count(), one.icon(), 0, List.of(), null, "",
                one.people(), 0, 0, reason);
    }

    /** Every fifth is outdoors, every seventh isn't in the world now. */
    private static MayorBook.Place place(int i) {
        if (i == 20) {
            return new MayorBook.Place("com.minecolonies.building.hospital", 40, 1);
        }
        return i % 7 == 6 ? null : new MayorBook.Place(i % 5 == 4 ? "" : "com.minecolonies.building." + HUTS[i % HUTS.length], 7 + i * 13 % 120, i % 8);
    }

    private static MayorBook.Needed need(String kind, int days, int speaker, String line, Integer... who) {
        return new MayorBook.Needed(kind, List.of(who), days, speaker, line, false);
    }

    private static MayorBook.Needed hidden(String kind, int who) {
        return new MayorBook.Needed(kind, List.of(who), 0, who, "alert." + kind + ".worrier.1", true);
    }

    /** Every kind, the widest names among them. */
    private static List<MayorBook.Needed> everyone() {
        List<MayorBook.Needed> all = new ArrayList<>(List.of(need("sick_no_healer", 0, 20, "alert.sick_no_healer.worrier.2", 20),
                need("sick_no_healer", 0, 21, "alert.sick_no_healer.caring.1", 21)));
        for (int i = 50; i < 71; i++) {
            all.add(need("hungry", 0, i, "bark.hungry.worrier.1", i));
        }
        all.add(need("grudge", 0, 1, "alert.grudge.proud.1", 1));
        all.add(need("grudge", 0, 49, "alert.grudge.caring.1", 49));
        all.add(need("request_waiting", 3, 22, "alert.request_waiting.worrier.1", 22));
        for (int i : new int[] {0, 23, 44, 45, 46}) {
            all.add(need("homeless", 0, i, "alert.homeless.worrier.1", i));
        }
        all.add(need("neighbor_grief", 0, 11, "alert.neighbor_grief.caring.1", 47));
        for (int[] pair : new int[][] {{0, 1}, {2, 4}, {12, 13}, {14, 15}, {16, 17}, {18, 19}, {5, 6}}) {
            all.add(need("neighbor_quarrel", 0, 11, "alert.neighbor_quarrel.caring.1", pair[0], pair[1]));
        }
        for (int i = 24; i < 33; i++) {
            all.add(need("neighbor_lonely", 0, 11, "alert.neighbor_lonely.caring.1", i));
        }
        all.add(need("birthday_tomorrow", 0, 11, "alert.birthday_tomorrow.caring.1", 48));
        return all;
    }

    private static List<List<Integer>> pairs(int count) {
        return IntStream.range(0, count).mapToObj(i -> List.of(i, 99 - i)).toList();
    }

    private static FeedEntry news(String kind, List<String> names, int... who) {
        return new FeedEntry(kind, 0, new ColonyKey(COLONY, net.minecraft.world.level.Level.OVERWORLD), java.util.Arrays.stream(who).boxed().toList(), java.util.Arrays.stream(who).mapToObj(names::get).toList());
    }

    /** The first is the widest of all the name packs, the second the widest of the default one. */
    private static List<String> names() throws IOException {
        JsonObject pack = JsonParser.parseString(Files.readString(ModList.get().getModFileById("minecolonies").getFile()
                .findResource("data", "minecolonies", "citizennames", "default.json"))).getAsJsonObject();
        List<String> first = strings(pack.getAsJsonArray("male_firstname"));
        first.addAll(strings(pack.getAsJsonArray("female_firstname")));
        List<String> last = strings(pack.getAsJsonArray("surnames"));
        var font = Minecraft.getInstance().font;
        java.util.Comparator<String> width = java.util.Comparator.comparingInt(font::width);
        List<String> names = new ArrayList<>(List.of("Dearbhfhorghaill Mac Giolla Mhochuda",
                first.stream().max(width).orElseThrow() + " M. " + last.stream().max(width).orElseThrow()));
        Random random = new Random(7);
        while (names.size() < PEOPLE) {
            String name = first.get(random.nextInt(first.size())) + " " + (char) ('A' + random.nextInt(23)) + ". " + last.get(random.nextInt(last.size()));
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    private static List<String> strings(JsonArray array) {
        List<String> strings = new ArrayList<>();
        array.forEach(one -> strings.add(one.getAsString()));
        return strings;
    }
}
