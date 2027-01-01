package me.bytefox.hearthvalley.book;

import java.util.List;
import java.util.function.IntFunction;

import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** What an entry of the chronicle says in the book's own words, for the village and for one of those it happened to. */
final class ChronicleFacts {
    private ChronicleFacts() {
    }

    /** A name that leads to that colonist's past, if they have one: the page knows a click on it by the number. */
    static Component name(Person person) {
        MutableComponent name = Component.literal(person.name());
        return person.nameOnly() ? name : name.withStyle(style -> style.withInsertion(Integer.toString(person.number())));
    }

    /** For the village's page, where the chronicler has no words of their own. */
    static Component ofVillage(Entry entry, IntFunction<Component> name) {
        List<Component> names = entry.people().stream().map(name::apply).toList();
        return Component.translatable("hearthvalley.chronicle.fact." + (entry.kind() == Kind.SUCCESSOR ? Kind.HANDED : entry.kind()).id(), switch (entry.kind()) {
            case FOUNDED -> new Object[0];
            case PEOPLE -> new Object[] {entry.number()};
            case BORN_FIRST -> new Object[] {names.getFirst()};
            case DIED_RAID -> new Object[] {VillageChronicle.together(names)};
            default -> names.toArray();
        });
    }

    /** For the past of the one with this number. */
    static Component ofPerson(Entry entry, int number, IntFunction<Component> name) {
        String kind = entry.kind() == Kind.BORN_FIRST ? Kind.BORN.id() : entry.kind() == Kind.SUCCESSOR ? Kind.HANDED.id() : entry.kind().id();
        boolean first = entry.people().indexOf(number) == 0;
        return switch (entry.kind()) {
            case PEOPLE -> past(kind, entry.number());
            // The child, then the parents.
            case BORN, BORN_FIRST -> first ? past(kind) : past("child", name.apply(entry.people().getFirst()));
            // Who helped, then whom.
            case HELPED -> past(first ? kind : "settled", name.apply(entry.people().get(first ? 1 : 0)));
            // The chronicler before, then the one after.
            case HANDED, SUCCESSOR -> past(first ? kind : "took_over", name.apply(entry.people().get(first ? 1 : 0)));
            case QUARREL, RECONCILED -> past(kind, name.apply(entry.people().get(first ? 1 : 0)));
            default -> past(kind);
        };
    }

    private static Component past(String what, Object... args) {
        return Component.translatable("hearthvalley.chronicle.past." + what, args);
    }
}
