package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Whose place it is when the book knows that of one of a pair only. */
class ColonyPeopleTest {
    private static final MayorBook.Place FARM = new MayorBook.Place("com.minecolonies.building.farmer", 30, 2);

    private static MayorBook.Friend friend(int id, String name, MayorBook.Place place) {
        return new MayorBook.Friend("Bytefox", 1, id, name, "", 0, 0, "", false, false, false, false, place);
    }

    private static List<String> distances(MayorBook.Place first, MayorBook.Place second) {
        return people(first, second).distances(List.of(1, 2)).stream().map(Component::getString).toList();
    }

    private static ColonyPeople people(MayorBook.Place first, MayorBook.Place second) {
        var contents = new MayorBook.Contents(List.of(friend(1, "Luana", first), friend(2, "Kamilah", second)), List.of(), 0, List.of(), List.of(), List.of(), MayorBook.Board.NONE, MayorBook.Chronicle.NONE);
        return new ColonyPeople(null, new BookState(contents), 1, key -> { });
    }

    @Test
    void theRowIsSilentAndTheTooltipNamesTheOne() {
        assertEquals(0, people(null, FARM).placesWidth(List.of(1, 2)));
        List<String> lines = distances(null, FARM);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).startsWith("Kamilah: com.minecolonies.building.farmer, "), lines.get(0));
    }

    @Test
    void outdoorsTheTooltipSaysHowFar() {
        List<String> lines = distances(new MayorBook.Place("", 30, 2), null);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).startsWith("Luana: hearthvalley.book.place.away.2"), lines.get(0));
    }

    @Test
    void theTooltipOfBothSaysOnlyTheDistances() {
        assertTrue(distances(FARM, FARM).get(1).startsWith("Kamilah: hearthvalley.book.place.away.2"));
    }
}
