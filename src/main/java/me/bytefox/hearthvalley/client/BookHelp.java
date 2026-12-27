package me.bytefox.hearthvalley.client;

/**
 * The help behind the question mark of the mayor's book: over the open tab, which stays as it is underneath. Until the
 * player first opens it the mark glows, and that first time it begins at the start whatever the tab.
 */
final class BookHelp {
    private final Runnable save;
    private final Scroll scroll = new Scroll();
    private boolean seen;
    /** The section open; null while the book itself is. */
    private HelpSections.Section section;

    /**
     * @param seen whether the player has ever opened it
     * @param save remembers that they have
     */
    BookHelp(boolean seen, Runnable save) {
        this.seen = seen;
        this.save = save;
    }

    boolean open() {
        return section != null;
    }

    HelpSections.Section section() {
        return section;
    }

    Scroll scroll() {
        return scroll;
    }

    boolean glows() {
        return !seen;
    }

    /** The question mark: opens the help at the section of the tab, or closes it. */
    void press(String tab) {
        if (close()) {
            return;
        }
        turnTo(HelpSections.of(seen ? tab : HelpSections.START));
        if (!seen) {
            seen = true;
            save.run();
        }
    }

    void turnTo(HelpSections.Section to) {
        section = to;
        scroll.toTop();
    }

    /** Back to the tab; whether there was anything to close. */
    boolean close() {
        boolean open = open();
        section = null;
        return open;
    }
}
