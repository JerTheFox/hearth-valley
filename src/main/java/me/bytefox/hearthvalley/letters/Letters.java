package me.bytefox.hearthvalley.letters;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.ColonistVoice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.LetterWritten;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Happening;
import me.bytefox.hearthvalley.gifts.GiftService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Letters from friends. On a new calendar day a colonist who is a close friend of a mayor now and then writes to them
 * (a best friend twice as often, a good friend seldom), at most a few letters a week to a mayor: just because, the day
 * after a holiday, thanks for a gift, or with a present (see {@link Drafts}): a good friend's rare letter always has one,
 * a best friend has three special ones and gives each once. A new friend's first present comes besides, one a day at
 * most. On the Gift Exchange the colonist who likes the mayor best sends a
 * present with no name on it. Letters wait in the mayor's book; a present is taken from there once. While ten wait
 * unread or with a present inside, nobody writes more. Not news for the feed: letters are personal. Server thread only.
 */
public final class Letters {
    /** The level whose first reaching brings the first present. */
    static final String FRIEND = "friend";
    /** The friendship levels that write: close friends, best friends twice as often, good friends now and then. */
    static final String GOOD = "good";
    static final String CLOSE = "close";
    static final String BEST = "best";
    /** From this friendship level a colonist may be the one behind the Gift Exchange present. */
    static final int EXCHANGE_FROM = 40;
    /** Letters unread or with a present inside past which friends wait before writing again. */
    public static final int PILE = 10;
    /** The letter with which a present for the Gift Exchange comes back; it says whom it was for. */
    public static final String BACK = "hearthvalley.letters.back";
    /** The longest present the book is sent as it is, in characters. */
    private static final int BRIEF = 4000;

    private final ColonyCalendar calendar;
    private final FriendshipService friendship;
    private final Drafts drafts;
    private final ColonistVoice voice;
    private final LetterPresents presents;
    private final Supplier<Collection<ServerPlayer>> players;
    private final ModEvents events;
    private LetterData data = new LetterData();
    /** Whether friends write (the server's switch). */
    private java.util.function.BooleanSupplier on = () -> true;

    /** @param players the players in the game, to tell them a letter came */
    public Letters(ColonyCalendar calendar, FriendshipService friendship, GiftService gifts, ColonistVoice voice, LetterPresents presents,
                   ModEvents events, Afterlife afterlife, Supplier<Collection<ServerPlayer>> players) {
        this.calendar = calendar;
        this.friendship = friendship;
        this.drafts = new Drafts(calendar, gifts, presents);
        this.voice = voice;
        this.presents = presents;
        this.players = players;
        this.events = events;
        events.on(CalendarDayStarted.class, started -> {
            newDay(started.colony(), started.date());
            firstPresents(started.colony(), started.date());
        });
        // Reached once ever, so nobody who was a friend before the mod sent first presents sends one now.
        events.on(FriendshipLevelReached.class, reached -> {
            if (reached.level().equals(FRIEND)) {
                data.waits(Drafts.bond(reached.citizen(), reached.player()));
            }
        });
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.move(from, to));
        events.on(me.bytefox.hearthvalley.api.event.ColonyDeleted.class, deleted -> forget(deleted.colony()));
    }

    public void attach(LetterData data) {
        this.data = data;
    }

    /** The server's switch: off, nobody writes. */
    public void on(java.util.function.BooleanSupplier on) {
        this.on = on;
    }

    /** What happened of late to a colonist that concerns a player, the latest first: a common present can be for it. */
    public void lately(BiFunction<ICitizenData, UUID, List<Happening>> lately) {
        drafts.lately(lately);
    }

    private void newDay(IColony colony, CalendarDate date) {
        if (!on.getAsBoolean()) {
            return;
        }
        boolean exchange = calendar.holiday(ColonyKey.of(colony), date).map(h -> h.id().equals("gift_exchange")).orElse(false);
        Optional<Holiday> yesterday = date.day() == 0 ? Optional.empty()
                : calendar.holiday(ColonyKey.of(colony), new CalendarDate(date.day() - 1, date.seasonDays())).filter(Holiday::festive);
        for (UUID mayor : Colonies.mayors(colony)) {
            try {
                if (exchange) {
                    exchange(colony, mayor, date);
                } else if (data.thisWeek(mayor, ColonyKey.of(colony), date.day()) < calendar.table().lettersAWeek() && pile(mayor) < PILE) {
                    write(colony, mayor, date, yesterday);
                }
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Could not write letters in colony {}", colony.getName(), e);
            }
        }
    }

    /**
     * Letters the mayor hasn't opened or emptied yet: a pile of them and friends stop writing, so the book doesn't grow
     * without end. Those of a colony the player has no part in now are out of their reach and don't count.
     */
    private long pile(UUID mayor) {
        List<LetterData.Letter> piled = data.of(mayor).stream().filter(LetterData.Letter::piled).toList();
        if (piled.isEmpty()) {
            return 0;
        }
        java.util.Set<ColonyKey> theirs = Colonies.all().stream().filter(colony -> Colonies.member(colony, mayor)).map(ColonyKey::of)
                .collect(java.util.stream.Collectors.toSet());
        return piled.stream().filter(letter -> theirs.contains(letter.colony())).count();
    }

    /** Of the new friends whose first present is on its way, one a day: besides the few letters a week, but not onto a pile. */
    private void firstPresents(IColony colony, CalendarDate date) {
        if (!on.getAsBoolean()) {
            return;
        }
        for (UUID mayor : Colonies.mayors(colony)) {
            if (pile(mayor) >= PILE) {
                continue;
            }
            try {
                for (String bond : data.waiting()) {
                    ICitizenData friend = friend(colony, bond, mayor);
                    // One who was hurt since keeps it until they make up.
                    if (friend != null && friendship.rapport(friend, mayor) > 0) {
                        data.waitsNoMore(bond);
                        send(friend, mayor, drafts.first(friend), date, false);
                        break;
                    }
                }
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Could not send a new friend's present in colony {}", colony.getName(), e);
            }
        }
    }

    /** The colonist of a bond with this player, if they live in this colony now. */
    private static ICitizenData friend(IColony colony, String bond, UUID player) {
        if (!Citizens.isIn(bond, ColonyKey.of(colony)) || !Citizens.isFor(bond, player)) {
            return null;
        }
        return colony.getCitizenManager().getCivilian(Citizens.numberOf(Citizens.citizenOf(bond))) instanceof ICitizenData citizen ? citizen : null;
    }

    /** Puts the letter in the mayor's book, in the first words the colonist has for it; false if they have none. */
    private boolean send(ICitizenData citizen, UUID mayor, Drafts.Draft draft, CalendarDate date, boolean counts) {
        Object[] args = draft.holiday().isEmpty() ? new Object[0] : new Object[] {Component.translatable("hearthvalley.holiday." + draft.holiday())};
        Optional<String> key = draft.occasions().stream().flatMap(occasion -> voice.line(citizen, mayor, "letter." + occasion, args).stream())
                .findFirst().map(Letters::key);
        key.ifPresent(words -> {
            draft.sent().run();
            deliver(mayor, ColonyKey.of(citizen.getColony()), citizen.getName(), words, draft.holiday(), draft.present(), date, counts);
        });
        return key.isPresent();
    }

    /** At most one letter a day: the first friend whose dice say so. */
    private void write(IColony colony, UUID mayor, CalendarDate date, Optional<Holiday> yesterday) {
        CalendarTable table = calendar.table();
        List<ICitizenData> friends = new ArrayList<>(colony.getCitizenManager().getCitizens());
        java.util.Collections.shuffle(friends, Dice.random());
        for (ICitizenData citizen : friends) {
            String level = friendship.level(citizen, mayor).id();
            double odds = level.equals(BEST) ? 2 * table.letterChance() : level.equals(CLOSE) ? table.letterChance()
                    : level.equals(GOOD) ? table.rareLetter() : 0;
            if (Dice.random().nextDouble() >= odds) {
                continue;
            }
            send(citizen, mayor, drafts.letter(data, citizen, mayor, level, date, yesterday), date, true);
            return;
        }
    }

    /** The Gift Exchange: the colonist who likes the mayor best sends a present with no name on it, once a year. */
    private void exchange(IColony colony, UUID mayor, CalendarDate date) {
        boolean sent = data.of(mayor).stream().anyMatch(letter -> letter.colony().equals(ColonyKey.of(colony)) && letter.author().isEmpty()
                && !letter.key().equals(BACK) && letter.calendarDay() == date.day());
        if (sent) {
            return;
        }
        colony.getCitizenManager().getCitizens().stream()
                .filter(citizen -> friendship.rapport(citizen, mayor) >= EXCHANGE_FROM)
                .max(Comparator.comparingInt(citizen -> friendship.rapport(citizen, mayor)))
                .ifPresent(giver -> voice.line(giver, mayor, "letter.gift_exchange").map(Letters::key)
                        .ifPresent(key -> deliver(mayor, ColonyKey.of(colony), "", key, "", drafts.exchange(giver), date, false)));
    }

    private static String key(Component line) {
        return line.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : line.getString();
    }

    private void deliver(UUID mayor, ColonyKey colony, String author, String key, String holiday, ItemStack present, CalendarDate date,
                         boolean counts) {
        deliver(mayor, colony, author, key, holiday, presents.encode(present), present, date, counts);
    }

    /**
     * What the player had hidden for a colonist comes back, whatever it is and even if the game doesn't know it now; false
     * if the colony has no calendar to date the letter by.
     */
    public boolean back(UUID mayor, ColonyKey colony, String to, String present) {
        Optional<CalendarDate> date = calendar.date(colony);
        if (date.isEmpty()) {
            return false;
        }
        deliver(mayor, colony, "", BACK, to, present, presents.decode(present), date.get(), false);
        return true;
    }

    private void deliver(UUID mayor, ColonyKey colony, String author, String key, String holiday, String saved, ItemStack present, CalendarDate date,
                         boolean counts) {
        data.add(mayor, colony, author, key, holiday, saved, date.day(), counts);
        events.post(new LetterWritten(colony, author, mayor, key,
                present.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(present.getItem()).toString()));
        for (ServerPlayer player : players.get()) {
            if (player.getUUID().equals(mayor)) {
                player.displayClientMessage(key.equals(BACK) ? Component.translatable("hearthvalley.letters.arrived.back")
                        : author.isEmpty() ? Component.translatable("hearthvalley.letters.arrived.unsigned")
                        : Component.translatable("hearthvalley.letters.arrived", author), false);
                // The rustle of a page, so a letter isn't lost in the chat.
                player.playNotifySound(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, net.minecraft.sounds.SoundSource.PLAYERS, 1, 1);
            }
        }
    }

    /** The player's letters, newest first. */
    public List<LetterData.Letter> of(UUID player) {
        List<LetterData.Letter> letters = new ArrayList<>(data.of(player));
        java.util.Collections.reverse(letters);
        return letters;
    }

    /** What the player's book shows, newest first: the letters from these colonies, and what is owed to them wherever from. */
    public List<LetterData.Letter> inBook(UUID player, java.util.Set<ColonyKey> colonies) {
        return of(player).stream().filter(letter -> colonies.contains(letter.colony()) || letter.owed()).toList();
    }

    /** The player opened a letter in the book; old read letters beyond the kept few go. */
    public void read(UUID player, int id) {
        data.of(player).stream().filter(letter -> letter.id() == id && !letter.read()).findFirst()
                .ifPresent(letter -> data.replace(player, letter.opened()));
        data.prune(player, calendar.table().keptLetters());
    }

    /**
     * The player takes a letter's present: once; it goes into their inventory, or at their feet if it's full. One that
     * can't be read now, as a thing of a mod that is gone, stays in the letter.
     */
    public boolean take(ServerPlayer player, int id) {
        Optional<LetterData.Letter> letter = data.of(player.getUUID()).stream().filter(l -> l.id() == id && !l.taken()).findFirst();
        if (letter.isEmpty()) {
            return false;
        }
        ItemStack stack = presents.decode(letter.get().present());
        if (stack.isEmpty()) {
            player.displayClientMessage(Component.translatable("hearthvalley.letters.unreadable"), false);
            return false;
        }
        data.replace(player.getUUID(), letter.get().emptied());
        HandOver.give(player, stack);
        data.prune(player.getUUID(), calendar.table().keptLetters());
        return true;
    }

    /** On login: how many letters wait unread in the books of the player's colonies, if any. */
    public void welcome(ServerPlayer player) {
        long unread = data.of(player.getUUID()).stream().filter(letter -> !letter.read()).filter(letter -> {
            IColony colony = me.bytefox.hearthvalley.colony.Citizens.colony(letter.colony());
            return colony != null && Colonies.role(player, colony) != Colonies.Role.OTHER;
        }).count();
        if (unread > 0) {
            player.displayClientMessage(Component.translatable(unread == 1 ? "hearthvalley.letters.waiting.one" : "hearthvalley.letters.waiting",
                    (int) unread), false);
        }
    }

    /** The player throws away the colony's read letters with nothing left to take; how many went. */
    public int clearRead(UUID player, ColonyKey colony) {
        return data.clearRead(player, colony);
    }

    /** A deleted colony's letters go, but for the player's own things that came back. */
    public void forget(ColonyKey colony) {
        data.forget(colony);
    }

    /**
     * What came with a letter, for the book to show: a thing with a great deal in it only by its kind, number and name, or
     * the book would be too big to send. It is taken whole.
     */
    public String brief(LetterData.Letter letter) {
        return letter.present().length() <= BRIEF ? letter.present() : presents.brief(letter.present(), BRIEF);
    }

    /** What came with a letter. */
    public ItemStack present(LetterData.Letter letter) {
        return presents.decode(letter.present());
    }

    /** The tiers {@link #writeNow} knows, besides {@link #HOLIDAY} and {@link #EVENT} with what they are for. */
    public static final List<String> TIERS = List.of("none", "common", "good", "first", "special", "special_1", "special_2", "special_3", "mod");
    /** {@code holiday_harvest}: the present of the day after a holiday. */
    public static final String HOLIDAY = "holiday_";
    /** {@code event_raid}: a present for something that happened to the colonist. */
    public static final String EVENT = "event_";

    /**
     * For {@code /hvdebug}: the colonist writes to the player now, whatever the dice say, with a present of one of the
     * {@link #TIERS}, for a holiday or for an event; without one if there is none of that kind. The next {@code special}
     * counts as given.
     */
    public boolean writeNow(ICitizenData citizen, UUID mayor, String tier) {
        CalendarDate date = calendar.date(ColonyKey.of(citizen.getColony())).orElse(null);
        if (date == null) {
            return false;
        }
        String level = friendship.level(citizen, mayor).id();
        Drafts.Draft draft = switch (tier) {
            case "common" -> drafts.common(data, citizen, mayor, level);
            case "good" -> drafts.good(citizen, "gift");
            case "first" -> drafts.first(citizen);
            case "special" -> drafts.special(data, citizen, mayor, date).orElseGet(Drafts::note);
            case "special_1", "special_2", "special_3" ->
                    drafts.special(data, citizen, mayor, date, tier.charAt(tier.length() - 1) - '0').orElseGet(Drafts::note);
            case "mod" -> drafts.ofMods(citizen).orElseGet(Drafts::note);
            default -> tier.startsWith(HOLIDAY) ? drafts.holiday(citizen, tier.substring(HOLIDAY.length()))
                    : tier.startsWith(EVENT) ? drafts.event(citizen, tier.substring(EVENT.length()), level, () -> {
                    }).orElseGet(Drafts::note) : Drafts.note();
        };
        return send(citizen, mayor, draft, date, true);
    }

    /** For {@code /hvdebug}: the letters in the player's books, newest first, each with the colony it is from. */
    public List<String> state(UUID player) {
        return of(player).stream().map(letter -> {
            ItemStack present = present(letter);
            return "#" + letter.id() + " " + letter.colony() + ", " + (letter.author().isEmpty() ? "unsigned" : letter.author()) + ", day "
                    + letter.calendarDay() + ", " + (letter.read() ? "read" : "unread") + ", " + letter.key() + ", "
                    + (letter.present().isEmpty() ? "no present" : (present.isEmpty() ? "a present this game can't read"
                    : present.getCount() + " " + BuiltInRegistries.ITEM.getKey(present.getItem())) + (letter.taken() ? " taken" : ""));
        }).toList();
    }

    /** For {@code /hvdebug}: what the colonist has sent the player and may send, list by list with the chances. */
    public List<String> presentsOf(ICitizenData citizen, UUID mayor) {
        String bond = Drafts.bond(citizen, mayor);
        List<String> lines = new ArrayList<>();
        lines.add("special presents given " + data.specials(bond) + " of " + LetterPresents.SPECIALS
                + (data.waiting().contains(bond) ? ", the first present is on its way" : ""));
        presents.listsOf(citizen).forEach(list -> lines.add(list + ": " + presents.shown(list)));
        return lines;
    }
}
