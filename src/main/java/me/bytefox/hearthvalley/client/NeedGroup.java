package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.book.MayorBook;

/**
 * A row of the village page: one who needs the mayor, or several with the same trouble under one heading. The ill and
 * those who wait for an order stand each on their own row while they are few: each is something else to do.
 */
record NeedGroup(String kind, List<MayorBook.Needed> needs) {
    private static final Set<String> APART = Set.of("sick_no_healer", "request_waiting");
    private static final int FEW = 3;

    boolean single() {
        return needs.size() == 1;
    }

    /** In the order the server put them in, without those the player hid. */
    static List<NeedGroup> of(List<MayorBook.Needed> needed, Predicate<MayorBook.Needed> hidden) {
        List<NeedGroup> groups = new ArrayList<>();
        List<MayorBook.Needed> left = needed.stream().filter(hidden.negate()).toList();
        for (String kind : left.stream().map(MayorBook.Needed::kind).distinct().toList()) {
            List<MayorBook.Needed> same = left.stream().filter(need -> need.kind().equals(kind)).toList();
            if (APART.contains(kind) && same.size() <= FEW) {
                same.forEach(need -> groups.add(new NeedGroup(kind, List.of(need))));
            } else {
                groups.add(new NeedGroup(kind, same));
            }
        }
        return groups;
    }
}
