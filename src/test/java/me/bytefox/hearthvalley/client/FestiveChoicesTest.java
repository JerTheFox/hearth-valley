package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import me.bytefox.hearthvalley.calendar.HolidayActivities;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** How the talk menu shows what a holiday adds to it. */
class FestiveChoicesTest {
    private static net.minecraft.network.chat.MutableComponent words(String key, Object... args) {
        return Component.translatable("hearthvalley.menu." + key, args);
    }

    private static Component two(Component first, Component more) {
        return first.copy().append("\n").append(more.copy().withStyle(ChatFormatting.GRAY));
    }

    private static void shown(String option, boolean waits, Component label, Component hint, Component over) {
        assertTrue(TalkMenuScreen.wide(option), option);
        assertEquals(waits, TalkMenuScreen.waits(option), option);
        assertEquals(label, TalkMenuScreen.label(option), option);
        assertEquals(hint, TalkMenuScreen.hint(option), option);
        assertEquals(over, TalkMenuScreen.over(option), option);
    }

    @Test
    void theBouquetsChoices() {
        shown("bouquet", false, words("bouquet"), two(words("bouquet.tip"), words("bouquet.tip.more")), null);
        shown("bouquet.give:Ann: Lee", false, words("bouquet.give"), words("bouquet.give.from", "Ann: Lee"), null);
        shown("bouquet.missing:Ann", true, words("bouquet.give"), two(words("bouquet.missing"), words("bouquet.missing.from", "Ann")), null);
        shown("bouquet.missing:", true, words("bouquet.give"), two(words("bouquet.missing"), words("bouquet.missing.anyone", "")), null);
        shown("bouquet.lost", false, words("bouquet.lost"), words("bouquet.lost.tip"), null);
        for (String kind : List.of("warm", "stranger")) {
            shown("bouquet.for:4:" + kind + ":Ann: Lee", false, Component.literal("Ann: Lee"), words("bouquet.for." + kind + ".tip"),
                    words("bouquet.for." + kind).withColor(BookStyle.FADED));
        }
        shown("bouquet.for:4:quarrel:Ann", false, Component.literal("Ann"), words("bouquet.for.quarrel.tip"),
                words("bouquet.for.quarrel").withColor(BookStyle.URGENT));
        shown("bouquet.for:4", false, Component.literal("bouquet.for:4"), null, null);
    }

    @Test
    void theFairsChoice() {
        Component more = words("fair.best.tip.more");
        shown("fair.best:15", false, words("fair.best"), two(words("fair.best.tip", "15"), more), null);
        shown("fair.best:15:jobless", false, words("fair.best"), two(words("fair.best.tip.jobless", "15"), more), null);
        shown("fair.best:0", false, words("fair.best"), two(words("fair.best.tip.title", "0"), more), null);
        shown("fair.best:0:jobless", false, words("fair.best"), two(words("fair.best.tip.title", "0"), more), null);
    }

    @Test
    void theRibbonsChoices() {
        shown("ribbon.give", false, words("ribbon.give"), two(words("ribbon.give.tip"), words("ribbon.give.tip.more")), null);
        shown("ribbon.back", false, words("ribbon.back"), words("ribbon.back.tip"), null);
    }

    @Test
    void aGuardsChancesAreInTheNote() {
        assertEquals(Component.translatable("hearthvalley.holiday.tournament.guard.strongest", "3", "12"),
                HolidayActivities.words("tournament").note("hearthvalley.holiday.tournament.guard.strongest|3|12"));
        // The sentence over their name has said it.
        assertNull(HolidayActivities.words("tournament").note("hearthvalley.holiday.tournament.guard.yours"));
    }

    @Test
    void theOtherHolidaysNotesAreShownAsTheyWere() {
        for (String holiday : List.of("flowers", "fair", "harvest")) {
            String note = "hearthvalley.holiday." + holiday + ".kind.any";
            assertEquals(Component.translatable(note), HolidayActivities.words(holiday).note(note));
        }
    }

    @Test
    void theOnlyGuardIsntOneOfSeveral() {
        var one = new me.bytefox.hearthvalley.book.MayorBook.Somebody(1, "Ann", "hearthvalley.holiday.tournament.guard.only|2|2");
        assertEquals(Component.translatable("hearthvalley.holiday.tournament.choose.only", "Ann"), HolidayActivities.words("tournament")
                .task(new me.bytefox.hearthvalley.book.MayorBook.Festivity("choose", List.of(one))));
    }

    @Test
    void theHarvestsChoices() {
        Component bread = words("harvest.to", Component.translatable("item.minecraft.bread"));
        shown("harvest:item.minecraft.bread", false, bread, two(words("harvest.tip"), words("harvest.tip.more")), null);
        shown("harvest.nobody:item.minecraft.bread", true, bread, words("harvest.nobody"), null);
        shown("harvest.food", true, words("harvest"), words("harvest.food"), null);
        shown("harvest.already", true, words("harvest"), words("harvest.already"), null);
        for (String kind : List.of("stranger", "warm", "friends", "quarrel")) {
            shown("harvest.with:4:" + kind + ":Ann: Lee", false, Component.literal("Ann: Lee"), null,
                    words("harvest.with." + kind).withColor(kind.equals("quarrel") ? BookStyle.URGENT : BookStyle.FADED));
        }
        shown("harvest.with:4", false, Component.literal("harvest.with:4"), null, null);
    }

    @Test
    void foundingDaysChoices() {
        for (String option : List.of("founding.help", "founding.friends")) {
            shown(option, false, words(option), two(words(option + ".tip"), words("founding.tip.more")), null);
        }
        for (String how : List.of("craft", "elder", "close")) {
            shown("founding.ask:4:" + how + ":Ann: Lee", false, Component.literal("Ann: Lee"), words("founding.ask." + how + ".tip"),
                    words("founding.ask." + how).withColor(BookStyle.FADED));
        }
        shown("founding.ask:4", false, Component.literal("founding.ask:4"), null, null);
        shown("founding.agree:Ann: Lee", false, words("founding.agree", "Ann: Lee"), words("founding.agree.tip"), null);
        shown("founding.introduce:Ann", false, words("founding.introduce", "Ann"), words("founding.agree.tip"), null);
    }

    @Test
    void aNewcomersNoteSaysSinceWhenAndHowManyFriends() {
        String who = "hearthvalley.holiday.founding.who.";
        assertEquals(Component.translatable(who + "came.autumn", Component.translatable("hearthvalley.holiday.founding.friends.none")),
                HolidayActivities.words("founding").note(who + "came.autumn|0"));
        assertEquals(Component.translatable(who + "lonely", Component.translatable("hearthvalley.holiday.founding.friends", "2")),
                HolidayActivities.words("founding").note(who + "lonely|2"));
        assertEquals(Component.translatable(who + "again"), HolidayActivities.words("founding").note(who + "again"));
    }

    @Test
    void theOtherChoicesStayAsTheyAre() {
        for (String option : List.of("how", "gift", "think", "think:4:Ann", "birthday", "praise:fair", "praise.none", "gift.wait:3", "bye", "back")) {
            assertFalse(TalkMenuScreen.wide(option), option);
            assertNull(TalkMenuScreen.over(option), option);
        }
        assertEquals(words("how"), TalkMenuScreen.label("how"));
        assertNull(TalkMenuScreen.hint("how"));
        assertEquals(Component.literal("Ann"), TalkMenuScreen.label("think:4:Ann"));
        assertEquals(words("praise.for", words("praise.for.fair")), TalkMenuScreen.hint("praise:fair"));
        assertTrue(TalkMenuScreen.waits("gift.wait:3"));
    }

    /** What stands in the way, and under it how long or what would do. */
    @Test
    void whatWaitsSaysWhyAndHowLong() {
        assertEquals(two(words("gift.wait"), words("again", "3")), TalkMenuScreen.hint("gift.wait:3"));
        assertEquals(two(words("gift.wait"), words("again.tomorrow")), TalkMenuScreen.hint("gift.wait:1"));
        assertEquals(two(words("praise.wait"), words("again", "7")), TalkMenuScreen.hint("praise.wait:7"));
        assertEquals(two(words("praise.wait"), words("again.tomorrow")), TalkMenuScreen.hint("praise.wait:1"));
        assertEquals(two(words("praise.none"), words("praise.none.more")), TalkMenuScreen.hint("praise.none"));
        assertEquals(two(words("gift.tomorrow"), words("again.tomorrow")), TalkMenuScreen.hint("gift.tomorrow"));
        assertEquals(two(words("think.wait"), words("again.tomorrow")), TalkMenuScreen.hint("think.wait"));
    }

    /** Only then does the menu keep the line and the options to come back to. */
    @Test
    void onlyWhatNeedsSomebodyElseLeadsToAChoice() {
        assertTrue(HolidayActivities.choice("bouquet").leads());
        assertTrue(HolidayActivities.choice("harvest:item.minecraft.bread").leads());
        assertTrue(HolidayActivities.choice("founding.help").leads() && HolidayActivities.choice("founding.friends").leads());
        for (String option : List.of("bouquet.give:Ann", "bouquet.missing:Ann", "bouquet.lost", "bouquet.for:2:stranger:Ann", "fair.best:15",
                "harvest.food", "harvest.nobody:item.minecraft.bread", "harvest.already", "harvest.with:2:stranger:Ann", "founding.ask:2:elder:Ann",
                "founding.agree:Ann", "founding.introduce:Ann")) {
            assertFalse(HolidayActivities.choice(option).leads(), option);
        }
    }

    /** Five neighbors to treat on a screen of 320 by 240: the sheet ends with what is in it. */
    @Test
    void theMenuFitsASmallScreen() {
        assertEquals(240, TalkMenuScreen.sheetHeight(263, 234, 240));
        assertEquals(250, TalkMenuScreen.sheetHeight(263, 250, 240), "all of it is still there");
        assertEquals(150, TalkMenuScreen.sheetHeight(150, 120, 480), "roomy as ever where there is room");
    }
}
