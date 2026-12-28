package me.bytefox.hearthvalley.client;

import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.systems.RenderSystem;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The look of the mod's paper windows in one place: the ink colours, the
 * hearts, a status dot, the star of something new, the bar of how well the player knows someone, and the thin rule
 * between blocks.
 */
final class BookStyle {
    /** All text. */
    static final int INK = 0x3B2A1A;
    /** Names and page titles; a link under the mouse. */
    static final int TITLE = 0x8A2F22;
    /** What is second: a job, a count, a hint. */
    static final int FADED = 0x8A7556;
    /** Something new the player hasn't looked at yet: the gold of the book's bookmark, and its shade. */
    static final int NEW = 0xCE9729;
    static final int NEW_SHADE = 0x8A6420;
    /** A button that can't be pressed now. */
    static final int INACTIVE = 0x7A6A55;
    /** A paper sheet's frame and the paper itself. */
    static final int FRAME = 0xFF5A2A1A;
    static final int PAPER = 0xFFF3E9D2;
    static final int RULE = 0xFFC5A67E;
    static final int SLOT_EDGE = 0xFFC5A67E;
    static final int SLOT_INSIDE = 0xFFE8D9B8;
    /** Calendar cells: a day gone by this year, paler than the paper's slots, and today, warm like a candle. */
    static final int DAY_PAST = 0xFFEFE4CB;
    static final int DAY_TODAY = 0xFFF2D98E;
    /** The row under the mouse, between the paper and a slot. */
    static final int HOVER = 0xFFECDEBF;
    /** Someone who needs the mayor now. Red is for that alone. */
    static final int URGENT = 0xB5452F;
    /** What colony life gives. */
    static final int BONUS = 0x3E6B2A;
    static final int HEART = 9;
    /** Status dots: in mourning, lonely, at odds with someone. */
    static final int GRIEF = 0xFF5B4A6B;
    static final int LONELY = 0xFF4A6B8A;
    static final int ODDS = 0xFFB0303A;

    private BookStyle() {
    }

    /** A sheet of paper in its frame, {@code border} pixels wide. */
    static void paper(GuiGraphics graphics, int left, int top, int width, int height, int border) {
        graphics.fill(left, top, left + width, top + height, FRAME);
        graphics.fill(left + border, top + border, left + width - border, top + height - border, PAPER);
    }

    /** A colonist's job by its translation key; "no job" for none. */
    static Component job(String jobKey) {
        return jobKey.isEmpty() ? Component.translatable("hearthvalley.chat.no_job") : Component.translatable(jobKey);
    }

    /** The height of a colonist's header: the name line and the job line. */
    static final int HEADER_HEIGHT = 22;

    /**
     * A colonist's header, the same on every window: the name in the title colour; under it the job, paler, and five
     * hearts on the right. Each cut short with "…" if it doesn't fit {@code width}.
     */
    static void header(GuiGraphics graphics, Font font, String name, String jobKey, int halfHearts, int x, int y, int width) {
        graphics.drawString(font, fit(font, Component.literal(name), width), x, y, TITLE, false);
        int heartsX = x + width - heartsWidth();
        graphics.drawString(font, fit(font, job(jobKey), heartsX - 4 - x), x, y + 11, FADED, false);
        hearts(graphics, halfHearts, heartsX, y + 10);
    }

    /** A colonist's title from a holiday, under their job. */
    static Component title(String holiday) {
        return Component.translatable("hearthvalley.holiday." + holiday + ".title");
    }

    /** The picture of a title, or null: those a whole group has go by their words alone. */
    static ResourceLocation titlePicture(String holiday) {
        return holiday.equals("fair") || holiday.equals("tournament") ? picture("title_" + holiday) : null;
    }

    /** The text, cut short with "…" to fit the width. */
    static Component fit(Font font, Component text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        // With its style: bold letters are wider.
        return Component.literal(font.substrByWidth(text, width - font.width(Component.literal("\u2026").withStyle(text.getStyle()))).getString() + "\u2026")
                .withStyle(text.getStyle());
    }

    /** Five hearts for a friendship in half hearts, 0 to 10. */
    static void hearts(GuiGraphics graphics, int halfHearts, int x, int y) {
        RenderSystem.enableBlend();
        for (int i = 0; i < 5; i++) {
            int half = Math.max(0, Math.min(2, halfHearts - 2 * i));
            graphics.blit(heart("empty"), x + i * (HEART + 1), y, 0, 0, HEART, HEART, HEART, HEART);
            if (half > 0) {
                graphics.blit(heart(half == 2 ? "full" : "half"), x + i * (HEART + 1), y, 0, 0, HEART, HEART, HEART, HEART);
            }
        }
        RenderSystem.disableBlend();
    }

    private static ResourceLocation heart(String kind) {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/friendship_heart_" + kind + ".png");
    }

    /** The width the five hearts take. */
    static int heartsWidth() {
        return 5 * (HEART + 1) - 1;
    }

    /** The dot's colour for a status ({@code grief}, {@code lonely}, {@code odds}); 0 for none. */
    static int statusColor(String status) {
        return switch (status) {
            case "grief" -> GRIEF;
            case "lonely" -> LONELY;
            case "odds" -> ODDS;
            default -> 0;
        };
    }

    /** What the dot means, for its tooltip. */
    static Component statusWords(String status) {
        return Component.translatable("hearthvalley.book.status." + status.toLowerCase(Locale.ROOT));
    }

    /** A round-ish dot, 5 pixels, a line's height tall at {@code y}. */
    static void dot(GuiGraphics graphics, int color, int x, int y) {
        graphics.fill(x + 1, y + 2, x + 4, y + 7, color);
        graphics.fill(x, y + 3, x + 5, y + 6, color);
    }

    private static final ResourceLocation NEW_STAR = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/new_star.png");
    private static final ResourceLocation NEW_STAR_GLINT = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/new_star_glint.png");
    /** The star's width and height with its outline: a spark of four rays. */
    static final int STAR = 9;
    /** How high it hops. */
    static final int HOP = 3;

    /** The star of something new, a spark of four rays, in a slot's or a tab's top right corner. */
    static void star(GuiGraphics graphics, int right, int top) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        // Once a second it hops: up three pixels, down, a little rebound, and rests; it glints at the top of the hop.
        long t = net.minecraft.Util.getMillis() % 1000;
        double lift = t < 200 ? Math.sin(Math.PI * t / 200) * HOP : t < 320 ? Math.sin(Math.PI * (t - 200) / 120) : 0;
        int hop = (int) Math.round(lift);
        mark(graphics, hop >= HOP ? NEW_STAR_GLINT : NEW_STAR, right - STAR, top - hop, STAR);
        graphics.pose().popPose();
    }

    /**
     * How well the player knows someone, as Minecraft's experience bar: the empty bar, the full one over it as far as
     * known. Five pixels tall, at most {@link #BAR_WIDTH} wide.
     */
    static void knownBar(GuiGraphics graphics, int known, int size, int x, int y, int width) {
        int drawn = Math.min(width, BAR_WIDTH);
        RenderSystem.enableBlend();
        graphics.blit(BAR_EMPTY, x, y, 0, 0, drawn, 5, BAR_WIDTH, 5);
        int filled = size <= 0 ? 0 : Math.round((float) drawn * known / size);
        graphics.blit(BAR_FULL, x, y, 0, 0, filled, 5, BAR_WIDTH, 5);
        RenderSystem.disableBlend();
    }

    /** Words that begin a line, with a capital: the same words stand in the middle of others elsewhere. */
    static Component capital(Component text) {
        String words = text.getString();
        return words.isEmpty() ? text : Component.literal(Character.toUpperCase(words.charAt(0)) + words.substring(1));
    }

    /** A heading in bold if it fits on a line that way. */
    static Component heading(Font font, Component text, int width) {
        Component bold = text.copy().withStyle(net.minecraft.ChatFormatting.BOLD);
        return font.width(bold) <= width ? bold : text;
    }

    /** A 9-pixel mark (holiday, cake) at {@code x, y}; text drawn just before turns blending off, so it's turned on here. */
    static void mark(GuiGraphics graphics, ResourceLocation mark, int x, int y) {
        mark(graphics, mark, x, y, HEART);
    }

    /** A square picture of {@code size} pixels (a mark, a tab's icon), drawn with its transparency. */
    static void mark(GuiGraphics graphics, ResourceLocation mark, int x, int y, int size) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        graphics.blit(mark, x, y, 0, 0, size, size, size, size);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** The game's own drumsticks: the empty one has the outline, the half one lies over it. */
    private static final ResourceLocation FOOD_EMPTY = ResourceLocation.withDefaultNamespace("hud/food_empty");
    private static final ResourceLocation FOOD_HALF = ResourceLocation.withDefaultNamespace("hud/food_half");

    /** The cake before a friend's name on their birthday. */
    static final ResourceLocation BIRTHDAY = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/birthday_mark.png");
    private static final ResourceLocation BAR_EMPTY = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/known_bar_empty.png");
    private static final ResourceLocation BAR_FULL = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/known_bar_full.png");
    static final int BAR_WIDTH = 121;

    /** A season's picture, 9 pixels square: 0 spring … 3 winter. */
    static ResourceLocation season(int season) {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID,
                "textures/gui/season_" + me.bytefox.hearthvalley.calendar.CalendarDate.SEASONS[season] + ".png");
    }

    /** The calm fire, the only one a holiday of the real world changes. */
    static final ResourceLocation CALM = picture("hearth_calm");

    /** The village's mood is a hearth: one picture for moods much alike, told apart by their word. A holiday has its garland. */
    static ResourceLocation mood(String mood) {
        return switch (mood) {
            case "festive" -> CalendarTab.HOLIDAY;
            case "pride" -> picture("hearth_joy");
            case "relief" -> CALM;
            default -> picture("hearth_" + mood);
        };
    }

    /** The fire of this mood, or of the holiday shown instead of it; null for none. */
    static void hearth(GuiGraphics graphics, String mood, RealHoliday holiday, int x, int y) {
        if (holiday != RealHoliday.FOOLS) {
            mark(graphics, holiday == null ? mood(mood) : holiday.picture(), x, y);
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(holiday.picture(), x, y, HEART, HEART, 0, HEART, HEART, -HEART, HEART, HEART);
        RenderSystem.disableBlend();
    }

    /** One of the book's own 9-pixel pictures: {@code village_sick}, {@code hearth_joy}. */
    static ResourceLocation picture(String name) {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/" + name + ".png");
    }

    private static final java.util.Set<String> HOLIDAYS = java.util.Set.of("founding", "flowers", "fair", "tournament", "harvest", "remembrance", "gift_exchange");

    /** A holiday's own picture; the garland for a day a server has added. */
    static ResourceLocation holiday(String id) {
        return HOLIDAYS.contains(id) ? picture("holiday_" + id) : CalendarTab.HOLIDAY;
    }

    /** The picture in a small frame before a row. */
    static void framed(GuiGraphics graphics, ResourceLocation picture, int x, int y) {
        slot(graphics, x, y);
        mark(graphics, picture, x + 4, y + 4);
    }

    /** What a colonist needs, in the same frame, red for what can't wait. */
    static void framedNeed(GuiGraphics graphics, String kind, int x, int y) {
        slot(graphics, x, y);
        if (VillageTab.urgent(kind)) {
            graphics.renderOutline(x, y, 17, 17, 0xFF000000 | URGENT);
        }
        need(graphics, kind, x + 4, y + 4);
    }

    /** The 9-pixel picture of what a colonist needs; hunger is the game's own half-empty drumstick, as over the hotbar. */
    static void need(GuiGraphics graphics, String kind, int x, int y) {
        if (!kind.equals("hungry")) {
            mark(graphics, VillageTab.picture(kind), x, y);
            return;
        }
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        graphics.blitSprite(FOOD_EMPTY, x, y, HEART, HEART);
        graphics.blitSprite(FOOD_HALF, x, y, HEART, HEART);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** A small cross, five pixels: clears the search, hides a row. */
    static void cross(GuiGraphics graphics, int x, int y, int color) {
        for (int i = 0; i < 5; i++) {
            graphics.fill(x + i, y + i, x + i + 1, y + i + 1, 0xFF000000 | color);
            graphics.fill(x + 4 - i, y + i, x + 5 - i, y + i + 1, 0xFF000000 | color);
        }
    }

    /** A small triangle where something opens: {@code >}, {@code v} or {@code ^}. */
    static void opener(GuiGraphics graphics, int x, int y, char way) {
        int color = 0xFF000000 | FADED;
        for (int i = 0; i < 3; i++) {
            switch (way) {
                case '>' -> graphics.fill(x + i, y + i, x + i + 1, y + 5 - i, color);
                case 'v' -> graphics.fill(x + i, y + i, x + 5 - i, y + i + 1, color);
                default -> graphics.fill(x + i, y + 2 - i, x + 5 - i, y + 3 - i, color);
            }
        }
    }

    /** Where someone is: a pin before the words, five pixels by seven. */
    static void pin(GuiGraphics graphics, int x, int y) {
        int color = 0xFF000000 | FADED;
        graphics.fill(x + 1, y, x + 4, y + 6, color);
        graphics.fill(x, y + 1, x + 5, y + 4, color);
        graphics.fill(x + 2, y + 6, x + 3, y + 7, color);
        graphics.fill(x + 2, y + 2, x + 3, y + 3, SLOT_INSIDE);
    }

    /** A thin rule across a page, between blocks. */
    static void rule(GuiGraphics graphics, int x, int y, int width) {
        graphics.fill(x, y, x + width, y + 1, RULE);
    }

    /** A sunken slot for the player's things, 18 pixels square: dark top left, light bottom right. */
    static void sunkenSlot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 18, y + 18, 0xFFFFFBF0);
        graphics.fill(x, y, x + 17, y + 17, 0xFF836949);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, SLOT_INSIDE);
    }

    /** An empty slot, 17 pixels square. */
    static void slot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 17, y + 17, SLOT_EDGE);
        graphics.fill(x + 1, y + 1, x + 16, y + 16, SLOT_INSIDE);
    }

    /** The width a taste's mark takes: one face. */
    static final int MARK_WIDTH = HEART;

    /**
     * The mark of a taste, the same on the gift window and the album: a round face from a green grin for love to a red
     * scowl for hate, a cross for something already brought for nothing ({@code MISSED}); {@code taste_<taste>.png}.
     */
    static void tasteMark(GuiGraphics graphics, String taste, int x, int y) {
        RenderSystem.enableBlend();
        graphics.blit(MARKS.getOrDefault(taste, MARKS.get("MISSED")), x, y, 0, 0, HEART, HEART, HEART, HEART);
        RenderSystem.disableBlend();
    }

    private static final Map<String, ResourceLocation> MARKS = Map.of("LOVE", mark("love"), "LIKE", mark("like"),
            "NEUTRAL", mark("neutral"), "DISLIKE", mark("dislike"), "HATE", mark("hate"), "MISSED", mark("missed"));

    private static ResourceLocation mark(String taste) {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/taste_" + taste + ".png");
    }
}
