package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Optional;

import net.minecraft.world.item.Item;

/**
 * How far a request is, for the book.
 *
 * @param people   whom it is about, besides an author who only asks
 * @param mistakes made so far, of {@code allowed}, the last of which fails it; 0 of 0 where there are none to make
 * @param goods    the thing to bring or to carry, if it is about one
 * @param kills    how many monsters there are to kill, if it is about them
 */
public record Progress(List<Person> people, int mistakes, int allowed, Optional<Goods> goods, Optional<Kills> kills) {
    public static final Progress NONE = new Progress(List.of(), 0, 0);

    public Progress(List<Person> people, int mistakes, int allowed) {
        this(people, mistakes, allowed, Optional.empty());
    }

    public Progress(List<Person> people, int mistakes, int allowed, Optional<Goods> goods) {
        this(people, mistakes, allowed, goods, Optional.empty());
    }

    static Progress of(Goods goods) {
        return new Progress(List.of(), 0, 0, Optional.of(goods), Optional.empty());
    }

    static Progress of(Kills kills) {
        return new Progress(List.of(), 0, 0, Optional.empty(), Optional.of(kills));
    }

    /**
     * @param done     nothing more is needed of them
     * @param tomorrow they won't talk of it again today
     */
    public record Person(int citizen, String name, boolean done, boolean tomorrow) {
    }

    /**
     * @param have  how many of those still wanted its taker has with them
     * @param count how many are wanted: all that is to be brought, or what hasn't been taken to anybody yet
     */
    public record Goods(Item item, int have, int count) {
    }

    /** @param done how many have been killed since it was taken */
    public record Kills(int done, int count) {
    }
}
