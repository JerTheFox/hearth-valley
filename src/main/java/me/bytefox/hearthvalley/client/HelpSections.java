package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.bonus.ColonyEffects;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.letters.Letters;
import net.minecraft.network.chat.Component;

/**
 * What the mayor's book says when asked for help: a section for a beginner and one for each tab. Only a list: another
 * section or line is one more entry here with its words in the language files. A number is never in the words: it is put in
 * from the mod's own rules or from what the server sent.
 */
final class HelpSections {
    /** A picture that begins so is what a colonist needs, as on the Village page: {@code need.hungry}. */
    static final String NEED = "need.";

    /** Words for this game; null for none in it. */
    interface Words {
        Words NONE = facts -> null;

        Component of(HelpFacts facts);
    }

    /**
     * One thing said, any part of it missing: a picture before it, a title in bold, a faded note at the end of the title's
     * line, and the words. One that says nothing isn't drawn.
     */
    record Entry(String picture, Words title, Words note, Words words) {
        /** Said only where it holds. */
        Entry when(Predicate<HelpFacts> holds) {
            return new Entry(picture, title, note, facts -> holds.test(facts) ? words.of(facts) : null);
        }
    }

    /** {@code id} is the tab's {@link BookTab#help}, or {@link #START}. */
    record Section(String id, Component title, List<Entry> entries) {
    }

    static final String START = "start";

    static final List<Section> ALL = List.of(
            new Section(START, words("help.start"), List.of(
                    text("start.who"),
                    title("help.start.first"),
                    row("village_lonely", "start.meet", facts -> words("book.people")),
                    row("friendship_heart_empty", "start.talk", HelpFacts::click, facts -> words("menu.how"), facts -> words("menu.likes")),
                    row("person_gift", "start.gift", facts -> words("menu.gift")),
                    row("requests_mark", "start.request"),
                    text("start.book"))),
            new Section("village", words("book.village"), List.of(
                    row("hearth_calm", "village.mood"),
                    row("friendship_heart_full", "village.cohesion"),
                    row("person_praise", "village.bonuses", facts -> ColonyEffects.GOOD, facts -> ColonyEffects.TOP,
                            facts -> Component.translatable("com.hearthvalley.research.community.strong_community.name")).when(HelpFacts::bonuses),
                    row("bonus_walk", "village.slow", facts -> ColonyEffects.LOW).when(HelpFacts::bonuses),
                    title("book.village.need"),
                    text("village.need"),
                    row(NEED + "sick_no_healer", "village.sick"),
                    row(NEED + "hungry", "village.hungry"),
                    row(NEED + "grudge", "village.grudge"),
                    row(NEED + "request_waiting", "village.request"),
                    row(NEED + "homeless", "village.homeless"),
                    row(NEED + "neighbor_grief", "village.grief", facts -> words("menu.comfort")),
                    row(NEED + "neighbor_quarrel", "village.quarrel", facts -> words("holiday.flowers")),
                    row(NEED + "neighbor_lonely", "village.lonely"),
                    row(NEED + "birthday_tomorrow", "village.birthday"))),
            new Section("people", words("book.people"), List.of(
                    row("friendship_heart_full", "people.friendship"),
                    row("friendship_heart_empty", "people.cooling"),
                    row("person_praise", "people.praise", facts -> words("menu.praise")),
                    row("letter_read", "people.past", facts -> words("book.page.side.past")),
                    text("people.bonuses").when(HelpFacts::bonuses),
                    title("help.people.gifts"),
                    text("people.tastes", facts -> words("menu.likes"), facts -> words("menu.think")),
                    taste(Taste.LOVE), taste(Taste.LIKE), taste(Taste.NEUTRAL), taste(Taste.DISLIKE), taste(Taste.HATE),
                    row("taste_missed", "people.missed"),
                    row("person_gift", "people.limit", facts -> GiftService.COUNTED_A_WEEK, facts -> GiftService.WEEK_DAYS),
                    title("help.people.mourning"),
                    row("village_grief", "people.grief", facts -> Grief.FAMILY_DAYS, facts -> Grief.FRIEND_DAYS, facts -> words("menu.comfort")))),
            new Section("calendar", words("book.calendar"), List.of(
                    text("calendar.day", HelpFacts::seasonDays).when(facts -> facts.seasonDays() != null),
                    row("birthday_mark", "calendar.birthday", facts -> words("menu.likes"), facts -> words("menu.birthday")),
                    text("calendar.birthday_told", facts -> words("menu.think")),
                    title("help.calendar.holidays"),
                    text("calendar.page"),
                    holiday("founding"), holiday("flowers"), holiday("fair"), holiday("tournament"), holiday("harvest"),
                    // Its own words speak of the page they stand on.
                    holiday("remembrance", facts -> words("help.calendar.remembrance")),
                    holiday("gift_exchange"),
                    title("block.hearthvalley.present_box"),
                    row("person_gift", "calendar.box", facts -> words("holiday.gift_exchange")))),
            new Section("letters", words("book.letters"), List.of(
                    row("letter_unread", "letters.come"),
                    row("person_gift", "letters.first"),
                    row("holiday_gift_exchange", "letters.unsigned", facts -> words("holiday.gift_exchange")),
                    row("letter_read", "letters.take", facts -> words("book.letters.take")),
                    text("letters.pile", facts -> Letters.PILE),
                    text("letters.clear", facts -> words("book.letters.clear")))),
            new Section("requests", words("book.requests"), List.of(
                    row("requests_mark", "requests.come"),
                    text("requests.free", facts -> facts.requests().freeDays()),
                    text("requests.most", facts -> facts.requests().most()),
                    row("deadline_mark", "requests.term"),
                    row("person_gift", "requests.reward"),
                    row("friendship_heart_empty", "requests.failed", facts -> facts.requests().waryDays()),
                    text("requests.deliver"),
                    row("kind_hunt", "requests.hunt"),
                    row("village_quarrel", "requests.quarrel"))),
            new Section("chronicle", words("book.chronicle"), List.of(
                    row("letter_read", "chronicle.writes"),
                    text("chronicle.season", facts -> VillageChronicle.ROOM),
                    row("new_star", "chronicle.star"),
                    text("chronicle.years"),
                    text("chronicle.name"),
                    text("chronicle.choose"),
                    row("village_grief", "chronicle.former", facts -> words("book.chronicle.former")))));

    private HelpSections() {
    }

    /** The section of a tab; the start for one that has none. */
    static Section of(String id) {
        return ALL.stream().filter(section -> section.id().equals(id)).findFirst().orElse(ALL.getFirst());
    }

    private static Component words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args);
    }

    private static Entry title(String key) {
        Component title = key.startsWith("block.") ? Component.translatable(key) : words(key);
        return new Entry(null, facts -> title, Words.NONE, Words.NONE);
    }

    @SafeVarargs
    private static Entry text(String key, Function<HelpFacts, Object>... args) {
        return row(null, key, args);
    }

    @SafeVarargs
    private static Entry row(String picture, String key, Function<HelpFacts, Object>... args) {
        return new Entry(picture, Words.NONE, Words.NONE, facts -> words("help." + key, List.of(args).stream().map(arg -> arg.apply(facts)).toArray()));
    }

    /** What a gift of this taste does to the friendship. */
    private static Entry taste(Taste taste) {
        String name = taste.name().toLowerCase(Locale.ROOT);
        String warmth = (taste.warmth() < 0 ? "\u2212" : "+") + Math.abs(taste.warmth());
        return row("taste_" + name, "people.taste", facts -> words("book.taste." + name), facts -> warmth);
    }

    /** A holiday, its day in this colony and what to do on it, in the words of its own page. */
    private static Entry holiday(String id) {
        return holiday(id, facts -> HolidayPage.todo(id));
    }

    private static Entry holiday(String id, Words todo) {
        return new Entry("holiday_" + id, facts -> words("holiday." + id), facts -> facts.date(id), todo);
    }
}
