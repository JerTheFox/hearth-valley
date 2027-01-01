package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.bonus.Effect;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** What the village's cohesion gives or takes: a picture and a number each in a row, and the same in words for a tooltip. */
final class BonusRow {
    private static final int PICTURE = 11;
    private static final int GAP = 6;

    /** @param less it is taken, however little: the share may be rounded to nothing */
    record Part(String id, String share, boolean less) {
        int color() {
            return less ? BookStyle.URGENT : BookStyle.BONUS;
        }

        ResourceLocation picture() {
            return BookStyle.picture("bonus_" + switch (id) {
                case "xp" -> "skill";
                case "guards" -> "guard";
                default -> id;
            });
        }
    }

    private BonusRow() {
    }

    static List<Part> parts(Effect effect) {
        List<Part> parts = new ArrayList<>();
        add(parts, "walk", effect.walk());
        add(parts, "xp", effect.xp());
        add(parts, "guards", effect.guardHealth());
        return parts;
    }

    private static void add(List<Part> parts, String id, double share) {
        if (share != 0) {
            parts.add(new Part(id, (share < 0 ? "-" : "+") + Math.abs(Math.round(share * 100)) + "%", share < 0));
        }
    }

    /** "speed +5%, XP +10%, guard HP +5%". */
    static MutableComponent words(Effect effect) {
        MutableComponent words = Component.empty();
        for (Part part : parts(effect)) {
            words.append(words.getSiblings().isEmpty() ? "" : ", ").append(Component.translatable("hearthvalley.book.village.effect." + part.id(), part.share()));
        }
        return words;
    }

    static int width(BookCanvas canvas, Effect effect) {
        return parts(effect).stream().mapToInt(part -> PICTURE + canvas.font.width(part.share()) + GAP).sum() - GAP;
    }

    static void draw(BookCanvas canvas, Effect effect, int x, int y) {
        for (Part part : parts(effect)) {
            BookStyle.mark(canvas.graphics, part.picture(), x, y - 1);
            canvas.text(Component.literal(part.share()), x + PICTURE, y, part.color());
            x += PICTURE + canvas.font.width(part.share()) + GAP;
        }
    }
}
