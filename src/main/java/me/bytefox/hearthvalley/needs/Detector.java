package me.bytefox.hearthvalley.needs;

import java.util.List;

/** Finds the needs of one kind in a colony. A new kind is a new detector; nothing else changes. */
public interface Detector {
    List<Need> detect(NeedInput input);
}
