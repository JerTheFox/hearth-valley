package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ScrollTest {
    @Test
    void itStaysBetweenTheTopAndTheEnd() {
        Scroll scroll = new Scroll();
        scroll.within(500, 200);
        scroll.by(-30);
        assertEquals(0, scroll.offset());
        scroll.by(1000);
        assertEquals(300, scroll.offset());
    }

    @Test
    void whatFitsDoesNotScroll() {
        Scroll scroll = new Scroll();
        scroll.within(150, 200);
        scroll.by(30);
        assertEquals(0, scroll.offset());
    }

    @Test
    void aShorterListPullsItBack() {
        Scroll scroll = new Scroll();
        scroll.within(500, 200);
        scroll.by(300);
        scroll.within(260, 200);
        assertEquals(60, scroll.offset());
    }

    @Test
    void revealingBringsARowIntoView() {
        Scroll scroll = new Scroll();
        scroll.reveal(0, 1000, 200);
        assertEquals(0, scroll.offset());
        scroll.reveal(400, 1000, 200);
        assertEquals(350, scroll.offset());
        scroll.reveal(990, 1000, 200);
        assertEquals(800, scroll.offset());
    }
}
