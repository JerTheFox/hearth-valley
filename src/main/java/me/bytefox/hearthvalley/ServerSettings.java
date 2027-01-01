package me.bytefox.hearthvalley;

import me.bytefox.hearthvalley.requests.Payment;
import me.bytefox.hearthvalley.voice.Barks;
import net.neoforged.neoforge.common.ModConfigSpec;

/** The server's settings, in {@code config/hearthvalley-server.toml}. */
public final class ServerSettings {
    public static final ModConfigSpec SPEC;
    /** How often colonists say something in passing. */
    public static final ModConfigSpec.EnumValue<Barks.Frequency> BARKS;
    /** Whether colony life shows in the work: cohesion and friendship with the mayors. */
    public static final ModConfigSpec.BooleanValue BONUSES;
    /** How strong those effects are: 1 as is. */
    public static final ModConfigSpec.DoubleValue BONUS_STRENGTH;
    /** Whether a friend looks after a hurt player and a friend-guard goes for whoever hurts them. */
    public static final ModConfigSpec.BooleanValue CARE;
    /** Whether the colony calendar goes: birthdays, holidays and letters come with it. */
    public static final ModConfigSpec.BooleanValue CALENDAR;
    /** Whether friends write letters. */
    public static final ModConfigSpec.BooleanValue LETTERS;
    /** Whether holidays touch the game: a festive mood, their customs, its treats as gifts. */
    public static final ModConfigSpec.BooleanValue HOLIDAYS;

    /** What requests are paid in. */
    public static final ModConfigSpec.EnumValue<Payment.Currency> CURRENCY;
    /** What an emerald is worth in Create: Numismatics' smallest coin. */
    public static final ModConfigSpec.IntValue EMERALD_IN_SPURS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        BARKS = builder.comment("How often colonists say something in passing to a player walking by: OFF, RARE, NORMAL or OFTEN. "
                        + "NORMAL: about one a minute, by chance, so some walks bring several and some none; a colonist then keeps quiet 5 to 15 minutes.")
                .translation("hearthvalley.configuration.barks")
                .defineEnum("barks", Barks.Frequency.NORMAL);
        BONUSES = builder.comment("Whether colony life shows in the work: a close-knit colony's colonists walk faster, learn their "
                        + "main skill faster and its guards are tougher; below 40 cohesion they walk and learn slower. Friendship with the mayors adds to it for each colonist.")
                .translation("hearthvalley.configuration.bonuses")
                .define("bonuses", true);
        BONUS_STRENGTH = builder.comment("How strong those effects are: 1 as is, 0.5 half, 2 twice, 0 none, the slowdown at low cohesion included.")
                .translation("hearthvalley.configuration.bonusStrength")
                .defineInRange("bonusStrength", 1.0, 0.0, 2.0);
        CARE = builder.comment("Whether colonists look after a friend: back in the colony hurt or poisoned and the fight over, the player is "
                        + "treated on the spot by a friend nearby. After a fight with monsters a friend may give an effect that suits "
                        + "their job, and a close friend now and then gives one just because. "
                        + "A guard who is the player's friend goes for whatever hurts them. Numbers in content/care.json.")
                .translation("hearthvalley.configuration.care")
                .define("care", true);
        CALENDAR = builder.comment("Whether each colony has a calendar: a day passes when the colony's members spent a few minutes there; "
                        + "birthdays, holidays and letters go by it. Off: the date stands still and none of them come. Numbers in content/calendar.json.")
                .translation("hearthvalley.configuration.calendar")
                .define("calendar", true);
        LETTERS = builder.comment("Whether close friends write letters to the colony's mayors, some with a present (loot tables "
                        + "hearthvalley:letters/..., a datapack can change them).")
                .translation("hearthvalley.configuration.letters")
                .define("letters", true);
        HOLIDAYS = builder.comment("Whether holidays touch the game: a festive mood, their customs (colonists "
                        + "growing closer) and its treats warming more as gifts. Off: holidays are only a date, words and the bell.")
                .translation("hearthvalley.configuration.holidays")
                .define("holidays", true);
        CURRENCY = builder.comment("What colonists pay for requests with. AUTO: coins of Create: Numismatics if it is installed, "
                        + "emeralds otherwise. EMERALD: always emeralds. NUMISMATICS: coins; without that mod emeralds and a warning in the log. "
                        + "A request already asked keeps the pay it promised.")
                .translation("hearthvalley.configuration.currency")
                .defineEnum("currency", Payment.Currency.AUTO);
        EMERALD_IN_SPURS = builder.comment("How many spurs an emerald is worth when requests are paid in coins. 8 spurs are one bevel.")
                .translation("hearthvalley.configuration.emeraldInSpurs")
                .defineInRange("emeraldInSpurs", Payment.Settings.DEFAULT.spurs(), 1, 4096);
        SPEC = builder.build();
    }

    private ServerSettings() {
    }
}
