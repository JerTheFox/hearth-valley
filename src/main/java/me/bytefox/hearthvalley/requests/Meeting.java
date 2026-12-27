package me.bytefox.hearthvalley.requests;

import java.util.List;

/**
 * What a colonist says to the taker of a request they are part of, and what the taker can answer: the same window as the
 * author's, by their own words.
 *
 * @param occasion of the line, after {@code request.}
 * @param answers  the buttons
 * @param tells    whether seeing it is already something: the errand hears {@link Answer#SHOWN}
 */
public record Meeting(String occasion, List<Answer> answers, boolean tells) {
    static Meeting of(String occasion, Answer... answers) {
        return new Meeting(occasion, List.of(answers), false);
    }
}
