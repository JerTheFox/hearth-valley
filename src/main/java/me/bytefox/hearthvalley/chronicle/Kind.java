package me.bytefox.hearthvalley.chronicle;

import java.util.Arrays;
import java.util.Optional;

/** What the chronicle writes down, and where it is shown. The ids are saved, and the chronicler's words go by them. */
public enum Kind {
    /** The village was founded, with its first settlers. */
    FOUNDED("founded", Place.MILESTONE, 1),
    /** A village older than its chronicle: the day somebody began to write. */
    OLD_VILLAGE("old_village", Place.ALWAYS, 1),
    /** 25, 50 or 100 colonists for the first time, by {@link Entry#number}. */
    PEOPLE("people", Place.MILESTONE, 1),
    /** The first child born in the village, then the parents. */
    BORN_FIRST("born_first", Place.MILESTONE, 1),
    BORN("born", Place.PERSON, 0),
    ARRIVED("arrived", Place.PERSON, 0),
    GREW_UP("grew_up", Place.PERSON, 0),
    DIED("died", Place.ALWAYS, 3),
    /** Everyone who fell to the raiders of one raid, by {@link Entry#number}. */
    DIED_RAID("died_raid", Place.ALWAYS, 3),
    RETURNED("returned", Place.ALWAYS, 3),
    /** Whose candle was put down on the Night of Remembrance. */
    CANDLE("candle", Place.HONOR, 3),
    /** The Craftsperson and the Champion of the Year. */
    FAIR("fair", Place.HONOR, 3),
    TOURNAMENT("tournament", Place.HONOR, 3),
    /** Who helped a newcomer settle in, and the newcomer. */
    HELPED("helped", Place.HONOR, 3),
    /** Two at odds fell out for real. */
    QUARREL("quarrel", Place.PERSON, 0),
    /** Two made up with a mayor's help. */
    RECONCILED("reconciled", Place.PEACE, 3),
    /** Of one mayor and one colonist: nobody else is told. */
    BEST_FRIEND("best_friend", Place.PRIVATE, 0),
    DEFENDED("defended", Place.PRIVATE, 0),
    HARD_REQUEST("hard_request", Place.PRIVATE, 0),
    /** The chronicler before and the one after: handed over, or taken up after the first one's death. */
    HANDED("handed", Place.ALWAYS, 3),
    SUCCESSOR("successor", Place.ALWAYS, 3),
    /** A season is over; its numbers are counted from the entries, see {@link VillageChronicle#season}. */
    SEASON("season", Place.SEASON, 3);

    /** Where an entry is shown; of the village's, those named first go first when a season has too many. */
    enum Place {
        /** The village's, however many there are. */
        ALWAYS,
        MILESTONE,
        PEACE,
        HONOR,
        /** The end of a season's page, apart from its entries. */
        SEASON,
        /** In the past of those it happened to, for everyone. */
        PERSON,
        /** There too, but only for its mayor. */
        PRIVATE
    }

    private final String id;
    final Place place;
    /** How many ways a chronicler has to put it. */
    final int variants;

    Kind(String id, Place place, int variants) {
        this.id = id;
        this.place = place;
        this.variants = variants;
    }

    public String id() {
        return id;
    }

    /** Whether the village's chronicle tells of it, if the season has room. */
    public boolean ofVillage() {
        return place.ordinal() < Place.SEASON.ordinal();
    }

    /** Whether it is between one mayor and one colonist, and nobody else's business. */
    public boolean personal() {
        return place == Place.PRIVATE;
    }

    /** Whether the chronicler has words for it. */
    public boolean written() {
        return variants > 0;
    }

    static Optional<Kind> of(String id) {
        return Arrays.stream(values()).filter(kind -> kind.id.equals(id)).findFirst();
    }
}
