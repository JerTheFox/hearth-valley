package me.bytefox.hearthvalley.calendar;

import java.util.Arrays;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;

/** How the Guards' Tournament looks in the talk menu and the mayor's book. */
final class TournamentWords implements HolidayWords {
    @Override
    public String holiday() {
        return TournamentDay.HOLIDAY;
    }

    /** With the names of those it is about: the champion, whoever has the ribbon. */
    @Override
    public Component task(MayorBook.Festivity today) {
        String state = today.state().equals("choose") && today.people().size() == 1 ? "choose.only" : today.state();
        return Component.translatable("hearthvalley.holiday.tournament." + state, today.people().stream().map(MayorBook.Somebody::name).toArray());
    }

    /** "The strongest, 3 chances in 12"; null for the mayor's own, the sentence above says it. */
    @Override
    public Component note(String note) {
        if (note.equals(TournamentDay.YOURS)) {
            return null;
        }
        String[] parts = note.split(java.util.regex.Pattern.quote(TournamentDay.WITH));
        return Component.translatable(parts[0], (Object[]) Arrays.copyOfRange(parts, 1, parts.length));
    }

    @Override
    public Choice choice(String option) {
        return switch (option) {
            case TournamentDay.GIVE -> Choice.of(Component.translatable("hearthvalley.menu.ribbon.give"),
                    HolidayWords.hint(Component.translatable("hearthvalley.menu.ribbon.give.tip"), "hearthvalley.menu.ribbon.give.tip.more"));
            case TournamentDay.BACK -> Choice.of(Component.translatable("hearthvalley.menu.ribbon.back"), Component.translatable("hearthvalley.menu.ribbon.back.tip"));
            default -> null;
        };
    }
}
