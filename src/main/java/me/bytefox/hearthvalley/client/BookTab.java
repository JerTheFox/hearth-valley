package me.bytefox.hearthvalley.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** A tab of the mayor's book: its name, its picture and what it draws on the sheet. */
interface BookTab {
    Component title();

    /** The section of the help that is about it, a {@link HelpSections.Section#id}. */
    String help();

    /** 20 pixels square. */
    ResourceLocation icon();

    /** Whether it has something the player hasn't looked at: a star on the tab. */
    boolean fresh();

    /** Picked on the strip: it begins at its beginning. */
    void open();

    void draw(BookCanvas canvas, SheetLayout sheet);

    /** Esc; whether the tab used it, or else the book closes. */
    default boolean escape() {
        return false;
    }
}
