package me.bytefox.hearthvalley.gifts;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One colonist's tastes: the things they love, like, don't mind, dislike and hate, item ids by taste. Anything else
 * means nothing to them: not a gift at all.
 */
public record GiftSet(Map<Taste, List<String>> items) {
    public static final GiftSet EMPTY = new GiftSet(Map.of());

    public GiftSet {
        Map<Taste, List<String>> copy = new EnumMap<>(Taste.class);
        items.forEach((taste, ids) -> copy.put(taste, List.copyOf(ids)));
        items = java.util.Collections.unmodifiableMap(copy);
    }

    /** What they think of the item; empty if it means nothing to them. */
    public Optional<Taste> taste(String id) {
        for (Map.Entry<Taste, List<String>> entry : items.entrySet()) {
            if (entry.getValue().contains(id)) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }

    public List<String> of(Taste taste) {
        return items.getOrDefault(taste, List.of());
    }

    /** Every item in the set, loves first. */
    public List<String> all() {
        List<String> all = new ArrayList<>();
        for (Taste taste : Taste.values()) {
            all.addAll(of(taste));
        }
        return all;
    }

    public int size() {
        return all().size();
    }
}
