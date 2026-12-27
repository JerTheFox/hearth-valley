package me.bytefox.hearthvalley.advancements;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.requests.RequestKind;
import net.minecraft.resources.ResourceLocation;

/**
 * The mod's advancements, {@code data/hearthvalley/advancement/<id>.json}: their place in the tree, frames and icons are
 * there. The game itself never grants them, their criteria are the mod's to give; it keeps the progress of each player.
 */
public enum Achievement {
    ROOT, FIRST_TALK, FIRST_FRIEND, BEST_FRIEND, FAMILY, FRIEND_LETTER, CARE, LEARN_TASTE, LOVED_GIFT, BIRTHDAY, TAKE_REQUEST, BE_THERE,
    MAKE_PEACE,
    /** One of each kind, in any order. */
    ALL_REQUESTS(Arrays.stream(RequestKind.values()).map(RequestKind::id).toList()),
    BOUQUET,
    /** Something done on a holiday of each season, in any order and any years. */
    ALL_SEASONS(List.of(CalendarDate.SEASONS));

    /** The one criterion of an advancement got at once. */
    public static final String DONE = "done";

    private final List<String> criteria;

    Achievement() {
        this(List.of(DONE));
    }

    Achievement(List<String> criteria) {
        this.criteria = criteria;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public ResourceLocation location() {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, id());
    }

    /** What it takes, as the file names it. */
    public List<String> criteria() {
        return criteria;
    }

    /** One thing toward an advancement: all of it, or one of the things it counts. */
    public record Step(Achievement achievement, String criterion) {
    }

    Step step() {
        return new Step(this, DONE);
    }

    Step step(String criterion) {
        return new Step(this, criterion);
    }
}
