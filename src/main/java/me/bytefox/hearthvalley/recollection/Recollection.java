package me.bytefox.hearthvalley.recollection;

import java.util.List;

/**
 * Something a colonist may remember aloud.
 *
 * @param occasion the occasion of the set line
 * @param names    what goes into it
 * @param mark     what is noted once it is told: the same isn't told again for a year
 */
public record Recollection(String occasion, List<String> names, String mark) {
}
