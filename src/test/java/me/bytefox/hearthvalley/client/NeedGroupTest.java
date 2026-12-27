package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import me.bytefox.hearthvalley.book.MayorBook;
import org.junit.jupiter.api.Test;

class NeedGroupTest {
    private static MayorBook.Needed need(String kind, Integer... who) {
        return new MayorBook.Needed(kind, List.of(who), 0, -1, "", false);
    }

    private static List<String> rows(List<MayorBook.Needed> needed, Set<String> hidden) {
        return NeedGroup.of(needed, need -> hidden.contains(need.id())).stream().map(one -> one.kind() + " " + one.needs().size()).toList();
    }

    @Test
    void oneStandsAloneAndSeveralOfAKindGoTogetherInTheServersOrder() {
        var groups = NeedGroup.of(List.of(need("homeless", 3), need("homeless", 4), need("neighbor_quarrel", 1, 2), need("neighbor_lonely", 5)), need -> false);
        assertEquals(List.of("homeless", "neighbor_quarrel", "neighbor_lonely"), groups.stream().map(NeedGroup::kind).toList());
        assertFalse(groups.get(0).single());
        assertEquals(List.of(3), groups.get(0).needs().get(0).who());
        assertTrue(groups.get(1).single());
    }

    @Test
    void aFewIllAndWaitingStandApartManyTogether() {
        List<MayorBook.Needed> needed = new ArrayList<>(List.of(need("sick_no_healer", 1), need("sick_no_healer", 2), need("sick_no_healer", 3)));
        assertEquals(List.of("sick_no_healer 1", "sick_no_healer 1", "sick_no_healer 1"), rows(needed, Set.of()));
        needed.add(need("sick_no_healer", 4));
        assertEquals(List.of("sick_no_healer 4"), rows(needed, Set.of()));
    }

    @Test
    void theHiddenAreGoneAndTheRestOfAGroupStays() {
        var needed = List.of(need("homeless", 3), need("homeless", 4), need("neighbor_quarrel", 1, 2));
        assertEquals(List.of("homeless 1", "neighbor_quarrel 1"), rows(needed, Set.of("homeless|citizen:3")));
        assertEquals(List.of("homeless 2"), rows(needed, Set.of("neighbor_quarrel|pair:1,2")));
        assertEquals(List.of(), rows(List.of(), Set.of()));
    }
}
