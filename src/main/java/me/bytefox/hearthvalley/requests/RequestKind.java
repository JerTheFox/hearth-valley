package me.bytefox.hearthvalley.requests;

import java.util.Locale;

/** What a colonist may ask for: to look in on someone, take a thing to someone, bring a thing, reconcile two people, hunt. */
public enum RequestKind {
    CHECK_ON, DELIVER, BRING, RECONCILE, HUNT;

    /** As the settings and the saved data write it. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
