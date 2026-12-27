package me.bytefox.hearthvalley.talk;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which click on a colonist opens the talk menu: Shift by default, a plain click for players who swap them. */
class TalkClickTest {
    @Test
    void byDefaultShiftOpensTheMenuAndAPlainClickMineColoniesWindow() {
        assertTrue(TalkClick.opensMenu(true, false));
        assertFalse(TalkClick.opensMenu(false, false));
    }

    @Test
    void aPlayerWhoSwapsThemGetsTheMenuOnAPlainClick() {
        assertTrue(TalkClick.opensMenu(false, true));
        assertFalse(TalkClick.opensMenu(true, true));
    }

    @Test
    void aTalkStartsCloseButGoesOnWhileTheColonistWalksAboutTheirWork() {
        assertTrue(TalkClick.inReach(8, false));
        assertFalse(TalkClick.inReach(9, false));
        assertTrue(TalkClick.inReach(20, true));
        assertFalse(TalkClick.inReach(25, true));
    }
}
