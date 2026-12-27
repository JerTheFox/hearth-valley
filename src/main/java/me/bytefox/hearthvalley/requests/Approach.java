package me.bytefox.hearthvalley.requests;

import java.util.Locale;

/** A way to talk somebody into making up. Which is the right one depends on their character: {@link RequestTable#approach}. */
public enum Approach {
    CALM(Answer.LISTEN), JOKE(Answer.JOKE), PLAIN(Answer.PLAIN);

    private final Answer answer;

    Approach(Answer answer) {
        this.answer = answer;
    }

    /** The button for it. */
    Answer answer() {
        return answer;
    }

    /** As the lines and the files name it. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
