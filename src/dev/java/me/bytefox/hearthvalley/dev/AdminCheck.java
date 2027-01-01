package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.bytefox.hearthvalley.book.MayorBookItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * {@code admin}: {@code /hearthvalley} typed by the operator {@code Dev}, for themselves and for {@code Sam}, who is in
 * the game without the permission. With {@code --public} the mod is the published jar and has no {@code /hvdebug}.
 * The replies are in English in every language, so the pictures are taken once.
 */
final class AdminCheck {
    private static final Pattern FIRST = Pattern.compile("\n (\\d+) ");
    /** More than a message could carry before the list was cut. */
    private static final int MANY = 200;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(20, 400, () -> { });
    private final boolean admin = minecraft.getUser().getName().equals(PairSetup.OWNER);
    /** Two who live in the colony, by id. */
    private String one = "";
    private String two = "";

    AdminCheck() {
        scene("refused", () -> { }, this::refused);
        scene("help", this::help, () -> { });
        scene("colonists", this::colonists, () -> { });
        scene("village", this::village, () -> { });
        scene("calendar", this::calendar, () -> { });
        scene("chronicle", this::chronicle, () -> { });
        scene("requests", this::requests, () -> { });
        scene("another", this::another, this::given);
    }

    private void scene(String name, Runnable admins, Runnable players) {
        steps.scene(name, () -> {
            steps.add(() -> {
                // Tall enough for all of the chat that can be seen at once.
                BookDriver.screen(minecraft, 1280, 720, 2);
                minecraft.options.chatWidth().set(1.0);
                minecraft.options.chatHeightFocused().set(1.0);
                minecraft.gui.getChat().rescaleChat();
                return true;
            });
            (admin ? admins : players).run();
        });
    }

    boolean tick() {
        return steps.tick();
    }

    /** Types it and waits for an answer with these words. */
    private void type(String command, String answer) {
        steps.add(() -> {
            minecraft.player.connection.sendCommand(named(command));
            return true;
        });
        steps.add(() -> steps.chat().stream().anyMatch(line -> line.contains(named(answer))));
    }

    private String named(String words) {
        return words.replace("<one>", one).replace("<two>", two);
    }

    /** All of the chat, as when it is opened to be read; from so many lines up. */
    private void read(String name, int up) {
        steps.add(() -> {
            minecraft.setScreen(new ChatScreen(""));
            minecraft.gui.getChat().scrollChat(up);
            return true;
        });
        steps.add(() -> true);
        steps.snap(name);
        steps.add(() -> {
            minecraft.setScreen(null);
            return true;
        });
    }

    private void clear() {
        steps.add(() -> {
            minecraft.gui.getChat().clearMessages(false);
            return true;
        });
    }

    private void people() {
        type("hearthvalley colonists", ", friendship ");
        steps.add(() -> {
            Matcher ids = FIRST.matcher(steps.chat().stream().filter(line -> line.contains(", friendship ")).findFirst().orElseThrow());
            one = ids.find() ? ids.group(1) : "";
            two = ids.find() ? ids.group(1) : "";
            return !two.isEmpty();
        });
    }

    private void help() {
        steps.add(() -> {
            var commands = minecraft.player.connection.getCommands().getRoot();
            if (commands.getChild("hearthvalley") == null) {
                steps.fail("no /hearthvalley");
            }
            boolean published = Boolean.getBoolean("hearthvalley.liveRun.public");
            if (published != (commands.getChild("hvdebug") == null)) {
                steps.fail("/hvdebug: " + commands.getChild("hvdebug"));
            }
            LiveRunsClient.report("published {}, /hvdebug {}", published, commands.getChild("hvdebug") == null ? "is not there" : "is there");
            return true;
        });
        type("hearthvalley", "reload reads config");
        clear();
        type("hearthvalley help", "reload reads config");
        read("end", 0);
        read("middle", 17);
        read("start", 100);
    }

    private void colonists() {
        people();
        type("hearthvalley character <one> grumbler", " is now grumbler");
        type("hearthvalley friendship <one> 45", ": friendship 45, ");
        type("hearthvalley bond <one> <two> 40", ": now 40");
        type("hearthvalley bonds <one>", " gets along with:");
        read("first", 0);
        clear();
        type("hearthvalley tastes <one> learn", "tastes learned");
        type("hearthvalley tastes <one>", "Would tell, in this order:");
        type("hearthvalley gifts reset <one>", "this week's gifts start over");
        type("hearthvalley memory <one>", " remembers ");
        type("hearthvalley grief <one>", " mourns ");
        read("second", 0);
    }

    private void village() {
        for (List<String> one : List.of(List.of("village", ", village pages: "), List.of("cohesion", ", cohesion "), List.of("mood", ", mood "),
                List.of("lonely", ", lonely:"), List.of("needs", " needs in "), List.of("feed", ", feed of the last 7 days:"))) {
            type("hearthvalley " + one.get(0), one.get(1));
        }
        read("all", 0);
    }

    private void calendar() {
        people();
        clear();
        type("hearthvalley calendar", "; holiday ");
        type("hearthvalley calendar set autumn 3", "autumn 3");
        type("hearthvalley birthday <one> today", ", today true,");
        type("hearthvalley holiday fair", "; holiday fair;");
        type("hearthvalley festival", "nominees: ");
        type("hearthvalley festival reset", "today's holiday begins anew");
        type("hearthvalley title give <one> fair", "has the title fair now");
        type("hearthvalley title", ", titles:");
        type("hearthvalley title take <one> fair", "has the title fair no more");
        type("hearthvalley holiday gift_exchange", "; holiday gift_exchange;");
        type("hearthvalley festival box", "The box is yours");
        read("all", 0);
    }

    /** What is between a colonist and the player is left out, and it is there: a friendship of 100 writes it down. */
    private void chronicle() {
        people();
        type("hearthvalley friendship <one> 100", ": friendship 100, ");
        type("hearthvalley chronicler", " writes the chronicle");
        type("hearthvalley chronicler <two>", " writes the chronicle now");
        type("hearthvalley chronicler <one>", " writes the chronicle now");
        type("hearthvalley chronicler <one>", " writes the chronicle already");
        // Whichever of the two had it to begin with, another day the change is told.
        type("hearthvalley calendar set winter 1", "winter 1");
        clear();
        type("hearthvalley chronicler <two>", " writes the chronicle now");
        type("hearthvalley calendar set winter 2", "winter 2");
        clear();
        type("hearthvalley chronicle past <one>", "'s past:");
        type("hearthvalley chronicle", ", the chronicle of year 1");
        type("hearthvalley chronicle 50", ": nothing of year 50, the chronicle has years 1 to 1");
        steps.add(() -> {
            steps.chat().forEach(line -> LiveRunsClient.report("chronicle: {}", line.replace('\n', '|')));
            if (steps.chat().stream().noneMatch(line -> line.contains("'s past:") && line.contains(" took over the chronicle"))
                    || steps.chat().stream().noneMatch(line -> line.contains(" as chronicler. "))) {
                steps.fail("the new chronicler isn't told of: " + steps.chat());
            }
            if (steps.chat().stream().anyMatch(line -> line.contains("best friends") || line.contains("hearthvalley."))) {
                steps.fail("private or without words: " + steps.chat());
            }
            return true;
        });
        read("all", 0);
        read("start", 100);
    }

    private void requests() {
        people();
        type("hearthvalley request give <one> check_on", "easy check_on, free");
        type("hearthvalley request close <one>", "easy check_on, closed (command)");
        for (int done = 0; done < MANY; done += 10) {
            steps.add(() -> {
                for (int i = 0; i < 10; i++) {
                    minecraft.player.connection.sendCommand(named("hearthvalley request give <one> check_on"));
                    minecraft.player.connection.sendCommand(named("hearthvalley request close <one>"));
                }
                return true;
            });
        }
        clear();
        type("hearthvalley request give <one> check_on medium", "medium check_on, free");
        type("hearthvalley request give <two> hunt hard", "hard hunt, free");
        clear();
        type("hearthvalley request", " more over");
        steps.add(() -> {
            String list = steps.chat().getFirst();
            LiveRunsClient.report("the list: {}", list.replace('\n', '|'));
            if (!list.contains(": 2 open, " + (MANY + 1) + " over") || !list.contains("and " + (MANY - 4) + " more over")) {
                steps.fail(list);
            }
            return true;
        });
        read("list", 0);
        clear();
        type("hearthvalley request give <one> practice", "No kind");
        type("hearthvalley request done <one>", "Nothing changed: ");
        type("hearthvalley request close <one>", "medium check_on, closed (command)");
        type("hearthvalley request close <two>", "hard hunt, closed (command)");
        read("closed", 0);
    }

    private void another() {
        people();
        clear();
        type("hearthvalley friendship <one> 60 Sam", "Sam: ");
        type("hearthvalley friendship <one> Sam", ": friendship 60, ");
        type("hearthvalley friendship <one>", ": friendship ");
        type("hearthvalley tastes <one> learn Sam", "tastes learned");
        type("hearthvalley gifts reset <one> Sam", "this week's gifts start over");
        type("hearthvalley memory <one> Sam", " remembers ");
        type("hearthvalley book Sam", "Sam: a mayor's book of ");
        type("hearthvalley advancements give best_friend Sam", "Sam: best_friend: ");
        type("hearthvalley friendship <one> 60 Nobody", "No player was found");
        type("hearthvalley reload", "Content files read again");
        read("all", 0);
        clear();
        type("hearthvalley advancements Sam", "best_friend: done");
        read("advancements", 0);
    }

    private void given() {
        steps.add(() -> minecraft.player.getInventory().contains(stack -> stack.is(MayorBookItem.BOOK.get())));
        steps.add(() -> steps.chat().stream().anyMatch(line -> line.contains("has made the advancement") || line.contains("has completed the challenge")
                || line.contains("has reached the goal")));
        read("sam", 0);
    }

    /** The client isn't told of the command, and the server doesn't know it either. */
    private void refused() {
        steps.add(() -> {
            for (String name : List.of("hearthvalley", "hvdebug")) {
                if (minecraft.player.connection.getCommands().getRoot().getChild(name) != null) {
                    steps.fail("/" + name + " is offered");
                }
            }
            return true;
        });
        type("hearthvalley", "Unknown or incomplete command");
        type("hearthvalley friendship 1 100", "<--[HERE]");
        steps.add(() -> {
            LiveRunsClient.report("refused: {}", steps.chat());
            if (steps.chat().stream().anyMatch(line -> line.contains("rapport"))) {
                steps.fail("it was done");
            }
            return true;
        });
        read("sam", 0);
    }
}
