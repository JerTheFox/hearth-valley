package me.bytefox.hearthvalley.requests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.item.ItemStack;

/**
 * What a request is for, in the mod's own words after the colonist's: "Needed: Lantern ×6".
 *
 * @param key  the words, with places for what and how many: {@link #THING} or a kind's own
 * @param what the thing's or the person's name
 * @param icon shown in the window; empty for none
 */
public record Need(String key, Component what, int count, ItemStack icon) {
    /** "Needed: %s ×%s". */
    public static final String THING = "hearthvalley.request.need.thing";
    /** "Target: %s ×%s". */
    public static final String TARGET = "hearthvalley.request.need.target";
    /** "Who: %s". */
    static final String WHO = "hearthvalley.request.need.who";
    /** "To: %s". */
    static final String TO = "hearthvalley.request.need.to";
    /** "To: %s. Total: %s, %s each". */
    static final String TO_EACH = "hearthvalley.request.need.to_each";
    /** "With: %s". */
    static final String WITH = "hearthvalley.request.need.with";
    private static final char UNBROKEN = '\u00a0';

    static final Codec<Need> CODEC = RecordCodecBuilder.create(need -> need.group(
            Codec.STRING.fieldOf("key").forGetter(Need::key),
            ComponentSerialization.CODEC.fieldOf("what").forGetter(Need::what),
            Codec.INT.fieldOf("count").forGetter(Need::count),
            ItemStack.OPTIONAL_CODEC.fieldOf("icon").forGetter(Need::icon)).apply(need, Need::new));

    public static Need thing(ItemStack thing) {
        return new Need(THING, thing.getHoverName(), thing.getCount(), thing);
    }

    /** What to kill. */
    static Need target(Component what, int count) {
        return new Need(TARGET, what, count, ItemStack.EMPTY);
    }

    /** Whom to see: a name, or several with commas between. */
    static Need who(String names) {
        return new Need(WHO, Component.literal(names), 1, ItemStack.EMPTY);
    }

    /** A thing for somebody. */
    static Need to(String name, ItemStack thing) {
        return new Need(TO, Component.literal(name), 1, thing);
    }

    /** The same for each of several: {@code total} is what they get together. */
    static Need toEach(String names, int total, ItemStack thing) {
        return new Need(TO_EACH, Component.literal(names), total, thing);
    }

    /** With whom something is the matter. */
    static Need with(String name) {
        return new Need(WITH, Component.literal(name), 1, ItemStack.EMPTY);
    }

    /** In the reader's language: the name and the number stay on one line, whatever its words; of several names each does. */
    public Component words() {
        return Component.translatable(key, what.getString().replace(' ', UNBROKEN).replace("," + UNBROKEN, ", "), count, icon.getCount());
    }
}
