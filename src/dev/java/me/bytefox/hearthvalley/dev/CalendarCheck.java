package me.bytefox.hearthvalley.dev;

import me.bytefox.hearthvalley.client.MayorBookScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * Version 0.3 check, client side: the harvest festival rings the bell; a close friend's letters and a known birthday
 * show in the book on the calendar and letters tabs; a letter opens and its present is taken. Screenshots
 * {@code live-calendar-*.png}.
 */
final class CalendarCheck {
    private static final int STEP = 40;

    private int ticks;
    private boolean opened;
    private boolean letterOpen;
    private boolean holidayOpen;
    private boolean taken;

    /** One client tick; true when the check is over. */
    boolean tick(Minecraft minecraft) {
        ticks++;
        if (ticks % STEP != 0) {
            return false;
        }
        try {
            switch (ticks / STEP) {
                case 1 -> {
                    minecraft.player.connection.sendCommand("hvdebug friendship 1 70");
                    minecraft.player.connection.sendCommand("hvdebug calendar next");
                    minecraft.player.connection.sendCommand("hvdebug letter 1 common");
                    minecraft.player.connection.sendCommand("hvdebug letter 1 special");
                }
                case 2 -> {
                    minecraft.player.connection.sendCommand("hvdebug holiday harvest");
                    // On the festival itself, so the cake shows by their name in the list.
                    minecraft.player.connection.sendCommand("hvdebug birthday 2 today");
                    minecraft.player.connection.sendCommand("hvdebug birthday 2 learn");
                }
                case 3 -> LiveRunsClient.shot(minecraft, "live-calendar-1-bell");
                case 4 -> {
                    // Wide enough for a letter's present to stand beside its text.
                    BookDriver.screen(minecraft, 960, 540, 2);
                    minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
                }
                case 5 -> {
                    opened = minecraft.screen instanceof MayorBookScreen;
                    LiveRunsClient.report("book open: {}", opened);
                    if (!opened) {
                        LiveRunsClient.report("FAIL, the book didn't open");
                        return true;
                    }
                    BookDriver.tab(minecraft, BookDriver.CALENDAR);
                }
                case 6 -> {
                    LiveRunsClient.shot(minecraft, "live-calendar-2-calendar");
                    // Today is the Harvest Festival: its name under the date opens its page.
                    BookDriver.body(minecraft, 20, 18);
                }
                case 7 -> {
                    holidayOpen = BookDriver.of(minecraft, "holiday") != null;
                    LiveRunsClient.report("the holiday's page open: {}", holidayOpen);
                    LiveRunsClient.shot(minecraft, "live-calendar-2b-holiday");
                    BookDriver.tab(minecraft, BookDriver.LETTERS);
                }
                case 8 -> {
                    LiveRunsClient.shot(minecraft, "live-calendar-3-letters");
                    BookDriver.body(minecraft, 20, 18);
                }
                case 9 -> {
                    letterOpen = (int) BookDriver.of(minecraft, "open") >= 0;
                    LiveRunsClient.report("a letter open: {}", letterOpen);
                    if (BookDriver.tall(minecraft, 17) == null) {
                        // Someone wrote just now without a present: on to a letter that came with one.
                        BookDriver.letter(minecraft, BookDriver.contents(minecraft).letters().stream()
                                .filter(letter -> !letter.present().isEmpty() && !letter.taken()).findFirst().orElseThrow());
                    }
                }
                case 10 -> {
                    LiveRunsClient.shot(minecraft, "live-calendar-4-letter");
                    int[] take = BookDriver.tall(minecraft, 17);
                    BookDriver.body(minecraft, take[0], take[1]);
                }
                case 11 -> {
                    taken = BookDriver.tall(minecraft, 17) == null;
                    LiveRunsClient.report("the present taken: {}", taken);
                    LiveRunsClient.shot(minecraft, "live-calendar-5-taken");
                    BookDriver.tab(minecraft, BookDriver.LETTERS);
                }
                case 12 -> {
                    // The letter is read and emptied: "Clear read" in the corner.
                    LiveRunsClient.shot(minecraft, "live-calendar-6-clearable");
                    BookDriver.body(minecraft, BookDriver.sheet(minecraft, "bodyWidth") - 5, 3);
                }
                case 13 -> {
                    LiveRunsClient.shot(minecraft, "live-calendar-7-cleared");
                    BookDriver.tab(minecraft, BookDriver.PEOPLE);
                }
                case 14 -> {
                    LiveRunsClient.shot(minecraft, "live-calendar-8-people");
                    minecraft.setScreen(null);
                    LiveRunsClient.report(letterOpen && holidayOpen && taken ? "PASS, the bell, the calendar, a holiday page, the letters tab, a letter opened, its present taken"
                            : "FAIL, the holiday or the letter didn't open, or its present wasn't taken");
                    return true;
                }
                default -> {
                }
            }
        } catch (ReflectiveOperationException e) {
            LiveRunsClient.report("FAIL, can't drive the book: {}", e);
            return true;
        }
        return false;
    }
}
