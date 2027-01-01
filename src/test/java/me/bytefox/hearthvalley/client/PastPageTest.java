package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The dates of a colonist's past: drawing the book must not stop the game, whatever the server sent. */
class PastPageTest {
    @Test
    void aDateIsSaidWithItsSeason() {
        MayorBook.Date date = new MayorBook.Date(1, 5, 3);
        assertEquals(BookStyle.capital(Component.translatable("hearthvalley.date.summer", 5)), PastPage.day(date));
        assertEquals(Component.translatable("hearthvalley.date.summer", 5).append(", ").append(Component.translatable("hearthvalley.book.calendar.year", 3)),
                PastPage.date(date));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 4, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void aSeasonThereIsNotIsLeftOut(int season) {
        MayorBook.Date date = new MayorBook.Date(season, 5, 3);
        assertEquals(Component.empty(), PastPage.day(date));
        assertEquals(Component.translatable("hearthvalley.book.calendar.year", 3), PastPage.date(date));
    }
}
