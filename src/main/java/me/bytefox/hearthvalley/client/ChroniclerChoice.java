package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.book.Chroniclers.Writer;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.network.ChroniclerAnswer;
import me.bytefox.hearthvalley.network.ChroniclerRequest;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** Who could write the chronicle, as the server told an open book, whom the player looks at, and what came of handing it to them. */
final class ChroniclerChoice {
    /** What the player can do about the one they look at. */
    enum End {
        HAND,
        /** They write it now. */
        NOW,
        /** The player may only read. */
        RIGHTS,
        /** They died or left while the player was looking. */
        GONE,
        CHILD
    }

    private final int colony;
    private final Consumer<ChroniclerRequest> server;
    private final IntConsumer writes;
    private Chroniclers.Page page;
    private boolean missing;
    /** Kept when the server no longer has them: the player still reads whom the answer is about. */
    private Writer picked;
    /** What came of handing it to the one picked, null for nothing yet. */
    private Handed handed;
    private boolean waiting;
    private boolean done;

    /**
     * @param server is asked who there is, and told whom to hand it to
     * @param writes hears who writes now, 0 for nobody, each time the server says so
     */
    ChroniclerChoice(int colony, Consumer<ChroniclerRequest> server, IntConsumer writes) {
        this.colony = colony;
        this.server = server;
        this.writes = writes;
    }

    /** The player turns to it: who there is may have changed since the last time. */
    void open() {
        page = null;
        missing = false;
        picked = null;
        handed = null;
        waiting = false;
        done = false;
        server.accept(new ChroniclerRequest(colony, 0));
    }

    /** What the server sent; one for another book, closed since, is let go. */
    void arrived(ChroniclerAnswer answer) {
        if (answer.colonyId() != colony) {
            return;
        }
        page = answer.page();
        missing = page == null;
        if (waiting && answer.number() != 0) {
            waiting = false;
            handed = answer.handed();
            done = handed == Handed.DONE;
        }
        if (page == null) {
            return;
        }
        int number = picked == null ? page.chronicler() : picked.number();
        picked = page.writers().stream().filter(one -> one.number() == number).findFirst()
                .orElse(picked != null || page.writers().isEmpty() ? picked : page.writers().getFirst());
        writes.accept(page.chronicler());
    }

    /** Null while it is on its way, and if there is none. */
    Chroniclers.Page page() {
        return page;
    }

    /** The server has none, or not for this player: the colony is gone, or their place in it. */
    boolean missing() {
        return missing;
    }

    /** The one the player looks at; null if there is nobody. */
    Writer picked() {
        return picked;
    }

    void pick(Writer writer) {
        if (!waiting) {
            picked = writer;
            handed = null;
        }
    }

    /** What stands under the one picked. */
    End end() {
        if (picked.number() == page.chronicler()) {
            return End.NOW;
        }
        if (handed == Handed.CHILD) {
            return End.CHILD;
        }
        if (page.writers().stream().noneMatch(one -> one.number() == picked.number())) {
            return End.GONE;
        }
        return page.may() ? End.HAND : End.RIGHTS;
    }

    /** The player hands the chronicle to the one picked; a second click waits for the answer to the first. */
    void hand() {
        if (!waiting && end() == End.HAND) {
            waiting = true;
            server.accept(new ChroniclerRequest(colony, picked.number()));
        }
    }

    boolean waiting() {
        return waiting;
    }

    /** Whether it was handed over: there is nothing left to choose. Said once. */
    boolean done() {
        boolean was = done;
        done = false;
        return was;
    }

    /** Those whose name, job or character has the words in it, in the order they are in. */
    static List<Writer> found(List<Writer> all, String query) {
        String words = PeopleList.plain(query.strip());
        return all.stream().filter(one -> PeopleList.plain(one.name()).contains(words)
                || !one.job().isEmpty() && PeopleList.plain(BookStyle.job(one.job()).getString()).contains(words)
                || PeopleList.plain(character(one).getString()).contains(words)).toList();
    }

    /** Their character's name; a server's own may have none, and then its id has to do. */
    static Component character(Writer one) {
        String key = "hearthvalley.character." + one.character();
        return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(one.character());
    }
}
