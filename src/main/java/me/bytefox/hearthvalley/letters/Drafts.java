package me.bytefox.hearthvalley.letters;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.friendship.Happening;
import me.bytefox.hearthvalley.gifts.GiftService;
import net.minecraft.world.item.ItemStack;

/** What a colonist writes about and what they send with it. */
final class Drafts {
    /** The chance a letter is a thank-you when the mayor gave a gift this week, and one with a present. */
    static final double THANKS = 0.5;
    static final double PRESENT = 0.5;
    /** The chance a common present is of the colonist's trade; else it's after their character. */
    static final double TRADE = 0.7;
    /** The presents group of a Gift Exchange giver whose job sends none. */
    static final String FALLBACK_GROUP = "florist";

    /**
     * What a letter is and what comes with it.
     *
     * @param occasions what it is about, as the lines are called; the first with any words is taken
     * @param holiday   the holiday it speaks of, by id, or ""
     * @param sent      done once the letter is on its way
     */
    record Draft(List<String> occasions, String holiday, ItemStack present, Runnable sent) {
        private static Draft of(ItemStack present, String... occasions) {
            return new Draft(List.of(occasions), "", present, () -> {
            });
        }
    }

    private final ColonyCalendar calendar;
    private final GiftService gifts;
    private final LetterPresents presents;
    /** What happened of late to a colonist that concerns a player, the latest first. */
    private BiFunction<ICitizenData, UUID, List<Happening>> lately = (citizen, player) -> List.of();

    Drafts(ColonyCalendar calendar, GiftService gifts, LetterPresents presents) {
        this.calendar = calendar;
        this.gifts = gifts;
        this.presents = presents;
    }

    void lately(BiFunction<ICitizenData, UUID, List<Happening>> lately) {
        this.lately = lately;
    }

    /** A friend's letter, by their friendship level. */
    Draft letter(LetterData data, ICitizenData citizen, UUID mayor, String level, CalendarDate date, Optional<Holiday> yesterday) {
        // A good friend's letter is rare: it always comes with a present.
        if (level.equals(Letters.GOOD)) {
            return common(data, citizen, mayor, level);
        }
        if (yesterday.isPresent()) {
            return holiday(citizen, yesterday.get().id());
        }
        if (gifts.countedThisWeek(citizen, mayor) > 0 && Dice.random().nextDouble() < THANKS) {
            return Draft.of(ItemStack.EMPTY, "thanks");
        }
        if (Dice.random().nextDouble() >= PRESENT) {
            return note();
        }
        CalendarTable table = calendar.table();
        // A best friend's special present, at most once in a while; a good one from a writer in a grown building.
        Integer last = data.special(mayor, ColonyKey.of(citizen.getColony()));
        if (level.equals(Letters.BEST) && (last == null || date.day() - last >= table.specialEvery())) {
            Optional<Draft> special = special(data, citizen, mayor, date);
            if (special.isPresent()) {
                return special.get();
            }
        }
        if (LetterPresents.building(citizen) >= table.goodFromLevel() && Dice.random().nextDouble() < table.goodChance()) {
            Optional<ItemStack> good = presents.trade(citizen, "good");
            if (good.isPresent()) {
                return Draft.of(good.get(), "gift");
            }
        }
        return common(data, citizen, mayor, level);
    }

    /** The day after a holiday: its own present, or a good one of the colonist's if it has none. */
    Draft holiday(ICitizenData citizen, String holiday) {
        return new Draft(List.of("holiday"), holiday, presents.holiday(holiday).or(() -> good(citizen)).orElse(ItemStack.EMPTY), () -> {
        });
    }

    static Draft note() {
        return Draft.of(ItemStack.EMPTY, "note");
    }

    /**
     * A common present: for something of late if there was anything and no present came for it, else of their trade or
     * after their character. A best friend sends twice as much of what comes by the handful.
     */
    Draft common(LetterData data, ICitizenData citizen, UUID mayor, String level) {
        String bond = bond(citizen, mayor);
        for (Happening happening : lately.apply(citizen, mayor)) {
            Optional<Draft> event = data.isMarked(bond, happening.kind(), happening.day()) ? Optional.empty()
                    : event(citizen, happening.kind(), level, () -> data.marked(bond, happening.kind(), happening.day()));
            if (event.isPresent()) {
                return event.get();
            }
        }
        Optional<ItemStack> trade = presents.group(citizen).isEmpty() || Dice.random().nextDouble() >= TRADE ? Optional.empty()
                : presents.trade(citizen, "common");
        if (trade.isPresent()) {
            return Draft.of(ofLevel(trade.get(), level), "gift");
        }
        return presents.own(citizen).map(own -> Draft.of(ofLevel(own, level), citizen.isChild() ? "gift" : "gift_own", "gift")).orElseGet(Drafts::note);
    }

    /** A present for something that happened to them; empty if nothing is sent for such a thing. */
    Optional<Draft> event(ICitizenData citizen, String kind, String level, Runnable sent) {
        // The words are a grown-up's, but for getting well: of the rest a child writes as with any present.
        List<String> occasions = citizen.isChild() && !kind.equals("well") ? List.of("gift") : List.of("gift_event." + kind, "gift");
        // A good present, as for a new level, comes as it is.
        return presents.event(citizen, kind).map(stack -> new Draft(occasions, "",
                kind.equals("level") ? stack : ofLevel(stack, level), sent));
    }

    private static ItemStack ofLevel(ItemStack stack, String level) {
        return level.equals(Letters.BEST) ? LetterPresents.doubled(stack) : stack;
    }

    /** The next of the three special presents the colonist has for this player, if there is one left. */
    Optional<Draft> special(LetterData data, ICitizenData citizen, UUID mayor, CalendarDate date) {
        for (int number = data.specials(bond(citizen, mayor)) + 1; number <= LetterPresents.SPECIALS; number++) {
            Optional<Draft> special = special(data, citizen, mayor, date, number);
            if (special.isPresent()) {
                return special;
            }
        }
        return Optional.empty();
    }

    Optional<Draft> special(LetterData data, ICitizenData citizen, UUID mayor, CalendarDate date, int number) {
        // Only the first is their own work; a book, a saddle or a record is something they kept.
        List<String> occasions = number > 1 ? List.of("gift_rare", "gift_special", "gift") : List.of("gift_special", "gift");
        return presents.special(citizen, number, date).map(stack -> new Draft(occasions, "", stack, () -> {
            // /hvdebug can send an earlier one again: the later ones stay given.
            data.specials(bond(citizen, mayor), Math.max(number, data.specials(bond(citizen, mayor))));
            data.special(mayor, ColonyKey.of(citizen.getColony()), date.day());
        }));
    }

    /** A new friend's first present: a good one of their trade, whatever their building. */
    Draft first(ICitizenData citizen) {
        return good(citizen, "gift_first", "gift");
    }

    Draft good(ICitizenData citizen, String... occasions) {
        return good(citizen).map(stack -> Draft.of(stack, occasions)).orElseGet(Drafts::note);
    }

    /** For {@code /hvdebug}: a present from an installed mod, if any mod adds to what the colonist sends. */
    Optional<Draft> ofMods(ICitizenData citizen) {
        return presents.ofMods(citizen).map(stack -> Draft.of(stack, "gift"));
    }

    /** The Gift Exchange present. */
    ItemStack exchange(ICitizenData giver) {
        return presents.roll((presents.group(giver).isEmpty() ? FALLBACK_GROUP : presents.group(giver)) + "/good").orElse(ItemStack.EMPTY);
    }

    /** A good present of their trade, or their own for one without a trade. */
    private Optional<ItemStack> good(ICitizenData citizen) {
        return presents.trade(citizen, "good").or(() -> presents.own(citizen));
    }

    /** The colonist and the player, as {@link LetterData} knows them. */
    static String bond(ICitizenData citizen, UUID player) {
        return Citizens.key(citizen, player);
    }
}
