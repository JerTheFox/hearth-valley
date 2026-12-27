package me.bytefox.hearthvalley.dev;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.world.InteractionHand;

/**
 * HV-17 check, client side ({@link GenderSetup} is the server's part): a man and a woman of the colony say the same line and write the same letter, in Russian each in their own
 * form, in English alike. Screenshots {@code live-gender-*.png}.
 */
final class GenderCheck {
    private static final int STEP = 20;
    private static final int TIMEOUT = 3600;
    private static final String LETTER = LineBook.PREFIX + "letter.note.quiet.1";

    private interface Step {
        /** Whether it is done; tried again a second later if not. */
        boolean run() throws ReflectiveOperationException;
    }

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Queue<Step> steps = new ArrayDeque<>();
    private final List<String> failures = new ArrayList<>();
    private int ticks;

    /** @param couple the man's id and name, the woman's id and name */
    GenderCheck(String[] couple) {
        String man = couple[0];
        String woman = couple[2];
        for (String id : List.of(man, woman)) {
            steps.add(() -> command("friendship " + id + " 65"));
            steps.add(() -> command("character " + id + " thinker"));
        }
        says("ru_ru", couple,
                List.of("Как раз хотел обсудить с тобой одну мысль.", "Ура, это ты! Зачем мы машем, когда рукой подать?", "Я уж заждался! Рассудишь меня? Я тут с собой спорю."),
                List.of("Как раз хотела обсудить с тобой одну мысль.", "Ура, это ты! Зачем мы машем, когда рукой подать?", "Я уж заждалась! Рассудишь меня? Я тут с собой спорю."));
        List<String> english = List.of("Just the mind I hoped to bounce an idea off.", "Good, it's you! Why do we wave even at arm's length?",
                "There's my friend. Help me settle an argument with myself?");
        says("en_us", couple, english, english);
        for (String id : List.of(man, woman)) {
            steps.add(() -> command("character " + id + " quiet"));
            // A tier nobody has: a letter without a present, one of three.
            for (int i = 0; i < 8; i++) {
                steps.add(() -> command("letter " + id + " none"));
            }
        }
        steps.add(() -> {
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen != null);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.LETTERS);
            return true;
        });
        for (String code : List.of("ru_ru", "en_us")) {
            steps.add(() -> language(code));
            letter(code + "-letter-man", couple[1], LETTER);
            letter(code + "-letter-woman", couple[3], LETTER + LineBook.FEMININE);
        }
    }

    /** @param his the lines he may greet with, {@code greet.warm.thinker}
     *  @param hers the same as she says them */
    private void says(String code, String[] couple, List<String> his, List<String> hers) {
        steps.add(() -> language(code));
        steps.add(() -> command("airtime reset"));
        steps.add(() -> command("say " + couple[0] + " greet") && command("say " + couple[2] + " greet"));
        steps.add(() -> {
            List<String> chat = chat();
            if (his.stream().noneMatch(line -> chat.contains("<" + couple[1] + "> " + line))
                    || hers.stream().noneMatch(line -> chat.contains("<" + couple[3] + "> " + line))) {
                return false;
            }
            LiveRunsClient.report("{}: {}", code, chat.stream().filter(line -> line.startsWith("<")).toList());
            return true;
        });
        // A second later: the words came this tick and aren't drawn yet.
        steps.add(() -> {
            LiveRunsClient.shot(minecraft, "live-gender-" + code + "-say");
            return true;
        });
    }

    private void letter(String name, String author, String key) {
        steps.add(() -> {
            MayorBook.Letter letter = BookDriver.contents(minecraft).letters().stream()
                    .filter(one -> one.author().equals(author) && one.key().equals(key)).findFirst().orElse(null);
            if (letter == null) {
                failures.add("no letter " + key + " from " + author);
                return true;
            }
            LiveRunsClient.report("{}: {}", name, LineBook.read(letter.key()).getString());
            BookDriver.letter(minecraft, letter);
            return true;
        });
        steps.add(() -> true);
        steps.add(() -> {
            LiveRunsClient.shot(minecraft, "live-gender-" + name);
            return true;
        });
    }

    private boolean command(String command) {
        minecraft.player.connection.sendCommand("hvdebug " + command);
        return true;
    }

    private boolean language(String code) {
        minecraft.options.languageCode = code;
        minecraft.getLanguageManager().setSelected(code);
        minecraft.reloadResourcePacks();
        return true;
    }

    /** Client side: one client tick; true when the check is over. */
    boolean tick(Minecraft game) {
        if (++ticks > TIMEOUT) {
            LiveRunsClient.report("FAIL, {} steps left, chat {}", steps.size(), chat());
            return true;
        }
        // A language loading covers the screen.
        if (game.getOverlay() != null || ticks % STEP != 0) {
            return false;
        }
        Step step = steps.peek();
        if (step != null) {
            try {
                if (step.run()) {
                    steps.poll();
                }
                return false;
            } catch (ReflectiveOperationException | RuntimeException e) {
                failures.add("step failed: " + e);
                steps.clear();
            }
        }
        LiveRunsClient.report(failures.isEmpty() ? "PASS, a man and a woman speak and write each in their own form" : "FAIL, " + failures);
        return true;
    }

    @SuppressWarnings("unchecked")
    private List<String> chat() {
        try {
            var field = ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            return ((List<GuiMessage>) field.get(minecraft.gui.getChat())).stream().limit(12).map(message -> message.content().getString()).toList();
        } catch (ReflectiveOperationException e) {
            return List.of();
        }
    }
}
