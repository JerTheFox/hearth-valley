package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBook.Asked;
import me.bytefox.hearthvalley.book.MayorBook.Side;
import me.bytefox.hearthvalley.book.MayorBook.Standing;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

/** What the requests page puts where and says, apart from how it is drawn. */
class RequestListTest {
    private static final String KEY = "hearthvalley.book.request.";

    private static Asked asked(int author, Standing standing, int due) {
        return asked(author, standing, due, "check_on", 0, 0, 0, List.of(new Side(50, "Amy", false, false)));
    }

    private static Asked asked(int author, Standing standing, int due, String kind, int have, int mistakes, int allowed, List<Side> people) {
        boolean thing = people.isEmpty();
        return new Asked(1, standing, kind, author, "Author " + author, due, Component.literal(thing ? "Lantern" : "Amy"), thing ? 6 : 1,
                thing ? new ItemStack(Items.LANTERN) : ItemStack.EMPTY, have, List.of(), null, "", people, mistakes, allowed, "");
    }

    private static RequestList list(Map<Integer, Integer> away, Asked... all) {
        return RequestList.of(List.of(all), id -> away.containsKey(id) ? new MayorBook.Place("", away.get(id), 0) : null);
    }

    private static List<Integer> authors(List<Asked> all) {
        return all.stream().map(Asked::author).toList();
    }

    /** Everybody got theirs, so there is nobody to name any more. */
    @Test
    void aDeliveryThatIsDoneNamesTheThingWhoeversItIs() {
        for (Standing standing : List.of(Standing.DONE, Standing.OTHERS)) {
            var done = new Asked(1, standing, "deliver", 1, "Anna", Asked.NO_TERM, Component.empty(), 1, new ItemStack(Items.BREAD), 0, List.of(), null, "",
                    List.of(), 0, 0, "");
            var words = (net.minecraft.network.chat.contents.TranslatableContents) RequestList.what(done).getContents();
            assertEquals(KEY + "kind.deliver", words.getKey());
            assertEquals(new ItemStack(Items.BREAD).getHoverName(), words.getArgs()[0]);
        }
    }

    @Test
    void theFreeOnesStandTheNearestFirstAndTheUnknownLast() {
        RequestList list = list(Map.of(1, 90, 2, 5, 4, -1, 5, 40), asked(1, Standing.FREE, 1), asked(2, Standing.FREE, 1), asked(3, Standing.FREE, 1),
                asked(4, Standing.FREE, 1), asked(5, Standing.FREE, 0));
        assertEquals(List.of(2, 5, 1, 3, 4), authors(list.free()));
    }

    @Test
    void eachStandsWithItsOwnAndWhatCantWaitIsOnTop() {
        RequestList list = list(Map.of(), asked(1, Standing.FAILED, 0), asked(2, Standing.MINE, 3), asked(3, Standing.OTHERS, 2), asked(4, Standing.DONE, 0),
                asked(5, Standing.MINE, 1), asked(6, Standing.FREE, 1));
        assertEquals(List.of(5, 4, 2, 1), authors(list.mine()));
        assertEquals(List.of(3), authors(list.others()));
        assertEquals(3, list.taken(), "a failed one takes no place");
    }

    @Test
    void theBookWarnsADayBeforeTheTermIsUp() {
        assertFalse(RequestList.urgent(asked(1, Standing.MINE, 2)));
        assertTrue(RequestList.urgent(asked(1, Standing.MINE, 1)));
        assertTrue(RequestList.urgent(asked(1, Standing.MINE, 0)));
        assertFalse(RequestList.urgent(asked(1, Standing.DONE, 0)), "nothing is left to be late with");
        assertFalse(RequestList.urgent(asked(1, Standing.FREE, 0)));
        assertFalse(RequestList.urgent(asked(1, Standing.OTHERS, 0)));
    }

    @Test
    void theHomePageSaysTheMostPressingAlone() {
        assertEquals(null, list(Map.of()).home());
        assertEquals(null, list(Map.of(), asked(1, Standing.OTHERS, 2), asked(2, Standing.FAILED, 0)).home());
        RequestList.Home calm = list(Map.of(), asked(1, Standing.FREE, 1), asked(2, Standing.MINE, 3)).home();
        assertEquals(new RequestList.Home(1, 1, null, false), calm);
        RequestList.Home late = list(Map.of(), asked(1, Standing.DONE, 0), asked(2, Standing.MINE, 1)).home();
        assertEquals(new RequestList.Home(0, 2, Component.translatable("hearthvalley.book.requests.home.tomorrow"), true), late);
        assertEquals(Component.translatable("hearthvalley.book.requests.home.today"), list(Map.of(), asked(2, Standing.MINE, 0), asked(1, Standing.MINE, 1)).home().news());
        RequestList.Home done = list(Map.of(), asked(1, Standing.DONE, 0), asked(2, Standing.FREE, 1)).home();
        assertEquals(new RequestList.Home(1, 0, Component.translatable("hearthvalley.book.requests.home.done", 1), false), done);
    }

    @Test
    void howFarItIsGoesByItsKind() {
        Side amy = new Side(50, "Amy", false, false);
        Side bob = new Side(51, "Bob", true, false);
        Side cat = new Side(52, "Cat", false, true);
        assertEquals(List.of(KEY + "unmet"), keys(asked(1, Standing.MINE, 3)));
        assertEquals(List.of(KEY + "have"), keys(asked(1, Standing.MINE, 3, "bring", 2, 0, 0, List.of())));
        assertEquals(List.of(KEY + "side.unmet", KEY + "side.done"), keys(asked(1, Standing.MINE, 3, "reconcile", 0, 0, 3, List.of(amy, bob))));
        assertEquals(List.of(KEY + "side.left", KEY + "side.tomorrow", KEY + "mistakes"), keys(asked(1, Standing.MINE, 3, "reconcile", 0, 1, 3, List.of(amy, cat))));
        assertEquals(List.of(KEY + "side.owed", KEY + "side.done"), keys(asked(1, Standing.MINE, 3, "deliver", 0, 0, 0, List.of(amy, bob))));
        assertEquals(List.of(KEY + "done"), keys(asked(1, Standing.DONE, 0)));
        assertEquals(List.of(KEY + "failed"), keys(asked(1, Standing.FAILED, 0)));
        assertEquals(List.of(), keys(asked(1, Standing.FREE, 0)));
    }

    @Test
    void aHuntSaysHowManyWereKilledOrHowManySpoilsThereAre() {
        Asked zombies = new Asked(1, Standing.MINE, "hunt", 1, "Author", 3, Component.literal("Zombie"), 10, ItemStack.EMPTY, 4, List.of(), null, "", List.of(), 0, 0, "");
        assertEquals(List.of(new RequestList.Line(Component.translatable(KEY + "killed", 4, 10), false)), RequestList.progress(zombies));
        assertEquals(List.of(KEY + "have"), keys(asked(1, Standing.MINE, 3, "hunt", 2, 0, 0, List.of())));
        Asked off = new Asked(1, Standing.CLOSED, "hunt", 1, "Author", 0, Component.literal("Zombie"), 10, ItemStack.EMPTY, 0, List.of(), null, "", List.of(), 0, 0, "no_monsters");
        assertEquals(List.of(KEY + "closed.monsters"), keys(off));
    }

    @Test
    void whatIsTakenToOthersIsNamedAndCountedForThoseWhoStillWait() {
        List<Side> people = List.of(new Side(50, "Amy", false, false), new Side(51, "Bob", true, false), new Side(52, "Cat", false, false));
        Asked apples = new Asked(1, Standing.MINE, "deliver", 1, "Author", 3, Component.literal("Amy, Cat"), 1, new ItemStack(Items.APPLE, 2), 3, List.of(), null, "", people, 0, 0, "");
        assertEquals(List.of(KEY + "have", KEY + "each", KEY + "side.owed", KEY + "side.done", KEY + "side.owed"), keys(apples));
        assertEquals(Component.translatable(KEY + "have", 3, 4), RequestList.progress(apples).getFirst().words(), "two for each of the two");
        var words = (net.minecraft.network.chat.contents.TranslatableContents) RequestList.what(apples).getContents();
        assertEquals(new ItemStack(Items.APPLE).getHoverName(), words.getArgs()[0], "the lines under it name the people");
    }

    @Test
    void aThingForSeveralSaysHowManyInAllAndForEach() {
        Side amy = new Side(50, "Amy", false, false);
        Side bob = new Side(51, "Bob", false, false);
        Side cat = new Side(52, "Cat", false, false);
        Asked free = bowls(Standing.FREE, 6, List.of(amy, bob, cat));
        assertEquals(List.of(new RequestList.Line(Component.translatable(KEY + "all", 6, 2), false)), RequestList.progress(free));
        assertEquals("Names", args(RequestList.what(free))[0] instanceof Component names ? names.getString() : "", "no number after the names");
        assertEquals(Component.translatable(KEY + "each", 2), RequestList.progress(bowls(Standing.MINE, 6, List.of(amy, bob, cat))).get(1).words());
        assertEquals(List.of(), keys(bowls(Standing.FREE, 1, List.of(amy))), "one has it on the picture in the window");
        assertEquals(List.of(KEY + "have", KEY + "side.owed"), keys(bowls(Standing.MINE, 1, List.of(amy))));
        assertEquals(List.of(), keys(bowls(Standing.OTHERS, 6, List.of())));
    }

    private static Asked bowls(Standing standing, int count, List<Side> people) {
        return new Asked(1, standing, "deliver", 1, "Author", 3, Component.literal("Names"), count, new ItemStack(Items.BOWL, 2), 0, List.of(), null, "", people, 0, 0, "");
    }

    private static Object[] args(Component words) {
        return ((net.minecraft.network.chat.contents.TranslatableContents) words.getContents()).getArgs();
    }

    @Test
    void aHuntForSpoilsIsNamedApartFromOneForMonsters() {
        assertEquals(KEY + "kind.loot", key(RequestList.what(asked(1, Standing.FREE, 1, "hunt", 0, 0, 0, List.of()))));
        Asked zombies = new Asked(1, Standing.FREE, "hunt", 1, "Author", 3, Component.literal("Zombie"), 10, ItemStack.EMPTY, 0, List.of(), null, "", List.of(), 0, 0, "");
        assertEquals(KEY + "kind.hunt", key(RequestList.what(zombies)));
    }

    private static String key(Component words) {
        return ((net.minecraft.network.chat.contents.TranslatableContents) words.getContents()).getKey();
    }

    private static List<String> keys(Asked asked) {
        return RequestList.progress(asked).stream().map(line -> ((net.minecraft.network.chat.contents.TranslatableContents) line.words().getContents()).getKey()).toList();
    }

    @Test
    void whatIsAskedNamesTheThingOnOneLine() {
        var words = (net.minecraft.network.chat.contents.TranslatableContents) RequestList.what(asked(1, Standing.FREE, 1, "bring", 0, 0, 0, List.of())).getContents();
        assertEquals(KEY + "kind.bring", words.getKey());
        assertEquals("Lantern\u00a0×6", ((Component) words.getArgs()[0]).getString());
        assertEquals("Lantern\u00a0×6", RequestList.what(asked(1, Standing.FREE, 1, "practice", 0, 0, 0, List.of())).getString(), "a kind without words of its own");
        var two = asked(1, Standing.MINE, 1, "reconcile", 0, 0, 3, List.of(new Side(1, "A", false, false), new Side(2, "B", false, false)));
        assertEquals(KEY + "two", ((net.minecraft.network.chat.contents.TranslatableContents) RequestList.what(two).getContents()).getKey());
    }

    /** Where the first line has the least room: half of the least page of two columns, 159 pixels of words. */
    @Test
    void theShortWordsFitTheirLines() throws IOException {
        List<String> wide = new ArrayList<>();
        for (String code : new String[] {"en_us", "ru_ru"}) {
            JsonObject lang = FontWidths.lang(code);
            for (String key : List.of("unmet", "done", "failed", "mistakes", "have", "all", "each", "two", "place.none")) {
                check(lang, code, KEY + key, 159, wide);
            }
            // The home page's row on the least screen: 252 with a mark.
            // How many are the player's own is left out there if it must be.
            String title = text(lang, "hearthvalley.book.requests.home");
            int row = 12 + 5 + 8 + FontWidths.width(title) + title.length() + FontWidths.width(text(lang, "hearthvalley.book.requests.home.free"));
            for (String news : List.of("tomorrow", "today", "done")) {
                int all = row + FontWidths.width(text(lang, "hearthvalley.book.requests.home." + news));
                if (all > 252) {
                    wide.add(code + " home, " + news + ": " + all);
                }
            }
        }
        assertEquals(List.of(), wide);
    }

    private static String text(JsonObject lang, String key) {
        return lang.get(key).getAsString().replaceAll("%(\\d\\$)?s", "12");
    }

    private static void check(JsonObject lang, String code, String key, int room, List<String> wide) {
        int width = FontWidths.width(text(lang, key));
        if (width > room) {
            wide.add(code + " " + key + ": " + width);
        }
    }

    /** Under a colonist's character stands how they are in a quarrel, on two lines at most in the narrowest column. */
    @Test
    void theQuarrelWordsTakeTwoLines() throws IOException {
        List<String> wide = new ArrayList<>();
        for (String code : new String[] {"en_us", "ru_ru"}) {
            JsonObject lang = FontWidths.lang(code);
            List<String> keys = lang.keySet().stream().filter(key -> key.matches("hearthvalley\\.character\\.\\w+\\.quarrel")).toList();
            assertEquals(17, keys.size());
            for (String key : keys) {
                int lines = 1;
                String line = "";
                for (String word : lang.get(key).getAsString().split(" ")) {
                    String longer = line.isEmpty() ? word : line + " " + word;
                    if (FontWidths.width(longer) > 193) {
                        lines++;
                        line = word;
                    } else {
                        line = longer;
                    }
                }
                if (lines > 2) {
                    wide.add(code + " " + key + ": " + lines);
                }
            }
        }
        assertEquals(List.of(), wide);
    }
}
