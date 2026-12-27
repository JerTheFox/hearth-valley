package me.bytefox.hearthvalley.client;

/** How far a part of the book is scrolled, in pixels; remembered while its tab is away. */
final class Scroll {
    private int offset;
    /** The furthest it goes, as of the last frame. */
    private int end;

    int offset() {
        return offset;
    }

    void toTop() {
        offset = 0;
    }

    void by(int pixels) {
        offset = Math.clamp(offset + pixels, 0, end);
    }

    /** Never past the end of {@code content} pixels seen {@code view} at a time. */
    void within(int content, int view) {
        end = Math.max(0, content - view);
        offset = Math.min(offset, end);
    }

    /** Scrolled so that what is {@code y} down the content is in view, a little below the top. */
    void reveal(int y, int content, int view) {
        offset = Math.max(0, y - view / 4);
        within(content, view);
    }
}
