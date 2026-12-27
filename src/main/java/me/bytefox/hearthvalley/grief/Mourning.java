package me.bytefox.hearthvalley.grief;

/**
 * A colonist's grief for someone close: who ({@code colony:citizen} and name), until which game day, and the day the
 * mayor last comforted them (-1 never).
 */
record Mourning(String deceased, String name, long until, long comforted) {
    Mourning comfortedOn(long day) {
        return new Mourning(deceased, name, until - 1, day);
    }
}
