package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.client.ClientSettings;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.feed.ColonyNews;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * What a newcomer sees first: the village's news of what MineColonies did ({@link NewsSetup}) and why the village feels as
 * it does, the names of the tabs beside the page, the bar of known tastes, and the line in the chat about the book while
 * MineColonies' window is open. The second run, after a restart: nothing is told again, who died on the server's first
 * tick is in the news with a count of those left out, and the line about the book comes that was lost with the
 * colonist's words. Screenshots {@code live-news-*.png}.
 */
final class NewsCheck {
    private static final int STEP = 8;
    private static final int PATIENCE = 250;
    /** Width, height and interface scale: the name of a tab fits beside the sheet, or doesn't. */
    private static final Map<String, int[]> SCREENS = new TreeMap<>(Map.of("wide", new int[] {1280, 800, 1}, "usual", new int[] {960, 540, 2},
            "small", new int[] {640, 480, 2}));
    private static final Map<String, Long> EXPECTED = new TreeMap<>(Map.of("death", 2L, "birth", 1L, "newcomer.many", 1L, "building_built.many", 1L,
            "building_upgraded", 1L, "raid.many", 1L, "raid_over", 1L));

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private final int colony;
    private final boolean again;
    /** Lines about the book in the chat before the first scene. */
    private int hints = -1;
    /** And on how to talk to people. */
    private int talks;

    NewsCheck(int colony, boolean again) {
        this.colony = colony;
        this.again = again;
        if (again) {
            // The scenes clear the chat, so the line of the login is looked for from the start.
            steps.scene("still-told", () -> {
                steps.add(() -> {
                    if (hints != 1 || talks != 1) {
                        steps.fail("the line about the book came " + hints + " times, the one about talking " + talks);
                    }
                    return true;
                });
                open();
                told();
                SCREENS.forEach((name, screen) -> {
                    screen(screen);
                    steps.shot(name + "-top", () -> scrolled(0));
                    steps.shot(name + "-end", () -> scrolled(10_000));
                });
            });
            return;
        }
        steps.scene("village", () -> {
            steps.add(() -> steps.chat().stream().anyMatch(NewsSetup.TOLD::equals));
            open();
            told();
            SCREENS.forEach((name, screen) -> {
                screen(screen);
                steps.shot(name, () -> hover(BookDriver.sheet(minecraft, "bodyWidth") - 5, 4));
            });
        });
        steps.scene("tabs", () -> {
            open();
            SCREENS.forEach((name, screen) -> {
                screen(screen);
                for (int tab : new int[] {BookDriver.VILLAGE, BookDriver.REQUESTS}) {
                    steps.shot(name + "-" + tab, () -> {
                        BookDriver.point(minecraft, BookDriver.sheet(minecraft, "left") + 15, BookDriver.sheet(minecraft, "top") + 8 + tab * 29 + 13);
                        return true;
                    });
                }
            });
        });
        steps.scene("tastes", () -> {
            steps.add(() -> {
                minecraft.player.connection.sendCommand("hvdebug learn 1 all");
                return true;
            });
            open();
            SCREENS.forEach((name, screen) -> {
                screen(screen);
                steps.add(() -> {
                    BookDriver.tab(minecraft, BookDriver.PEOPLE);
                    return true;
                });
                steps.shot(name + "-list", () -> {
                    BookDriver.noMouse(minecraft);
                    return true;
                });
                steps.add(() -> {
                    BookDriver.person(minecraft, 1);
                    return true;
                });
                steps.shot(name + "-page");
            });
        });
        steps.scene("handover", () -> {
            steps.add(() -> {
                IBuildingView hall = IColonyManager.getInstance().getColonyView(colony, minecraft.level.dimension()).getClientBuildingManager()
                        .getBuildings().values().stream().filter(one -> one.getBuildingType().getRegistryName().getPath().equals("townhall")).findFirst().orElseThrow();
                hall.openGui(false);
                minecraft.player.connection.sendCommand("hvdebug book handover");
                return true;
            });
            steps.add(() -> steps.chat().stream().anyMatch(line -> line.contains("Mayor's Book") && !line.startsWith("<")));
            steps.add(() -> steps.chat().stream().anyMatch(line -> line.startsWith("To talk to a citizen: Shift + right-click")));
            steps.shot("chat");
            steps.add(() -> {
                LiveRunsClient.report("the chat, the last first: {}", steps.chat());
                ClientSettings.SWAP_TALK_CLICK.set(true);
                minecraft.player.connection.sendCommand("hvdebug book handover");
                return true;
            });
            steps.add(() -> steps.chat().stream().anyMatch(line -> line.startsWith("To talk to a citizen: right-click")));
            steps.shot("chat-plain");
            steps.add(() -> {
                ClientSettings.SWAP_TALK_CLICK.set(false);
                return true;
            });
        });
        steps.scene("left", () -> {
            int[] books = {0};
            steps.add(() -> {
                books[0] = minecraft.player.getInventory().countItem(MayorBookItem.BOOK.get());
                minecraft.player.connection.sendChat(NewsSetup.LEAVE);
                minecraft.player.connection.sendCommand("hvdebug book handover");
                return true;
            });
            steps.add(() -> minecraft.player.getInventory().countItem(MayorBookItem.BOOK.get()) > books[0]);
        });
    }

    private void open() {
        steps.add(() -> {
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
    }

    private void screen(int[] screen) {
        steps.add(() -> {
            BookDriver.screen(minecraft, screen[0], screen[1], screen[2]);
            minecraft.getToasts().clear();
            return true;
        });
    }

    private boolean hover(int x, int y) throws ReflectiveOperationException {
        BookDriver.hover(minecraft, x, y);
        return true;
    }

    /** Midnight may have passed: what happened is today's or yesterday's. */
    private void told() {
        steps.add(() -> {
            MayorBook.Village village = BookDriver.contents(minecraft).villages().getFirst();
            Map<String, Long> kinds = new TreeMap<>();
            Stream.of(village.yesterday(), village.today()).flatMap(List::stream).filter(entry -> ColonyNews.tells(entry.kind())).forEach(entry -> {
                LiveRunsClient.report("news: {} {}", entry.kind(), entry.names());
                kinds.merge(entry.kind(), 1L, Long::sum);
            });
            LiveRunsClient.report("the village is {} for {}", village.mood(), village.why());
            Map<String, Long> expected = new TreeMap<>(EXPECTED);
            if (again) {
                kinds.merge("death", (long) village.yesterdayMore() + village.todayMore(), Long::sum);
                expected.merge("death", (long) NewsSetup.LOST, Long::sum);
                LiveRunsClient.report("left out: yesterday {}, today {}", village.yesterdayMore(), village.todayMore());
            }
            if (!kinds.equals(expected)) {
                steps.fail("the news are " + kinds + ", not " + expected);
            }
            return true;
        });
    }

    /** The news have a scroll of their own, on a narrow sheet they share the page's. */
    private boolean scrolled(int to) throws ReflectiveOperationException {
        for (String part : List.of("news", "cards")) {
            Object scroll = BookDriver.of(minecraft, part);
            BookDriver.scroll(minecraft, part);
            // As the wheel does it: never past the end, or the frame of the picture is an empty one.
            var by = scroll.getClass().getDeclaredMethod("by", int.class);
            by.setAccessible(true);
            by.invoke(scroll, to);
        }
        BookDriver.noMouse(minecraft);
        return true;
    }

    boolean tick() {
        if (hints < 0) {
            hints = (int) steps.chat().stream().filter(line -> (line.contains("Mayor's Book") || line.contains("Книгу старосты")) && !line.startsWith("<")).count();
            talks = (int) steps.chat().stream().filter(line -> line.startsWith("To talk to a citizen") || line.startsWith("Чтобы поговорить с жителем")).count();
        }
        return steps.tick();
    }
}
