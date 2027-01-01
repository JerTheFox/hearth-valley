package me.bytefox.hearthvalley;

import java.util.Locale;

import net.minecraft.network.chat.Component;

/** What the values of a setting are called in the settings' window. */
public final class SettingNames {
    private SettingNames() {
    }

    /** The value's own words; a language without them has it as the config file does. */
    public static Component of(String setting, Enum<?> value) {
        return Component.translatableWithFallback("hearthvalley.configuration." + setting + "." + value.name().toLowerCase(Locale.ROOT), value.name());
    }
}
