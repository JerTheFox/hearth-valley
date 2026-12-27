package me.bytefox.hearthvalley.colony;

/**
 * The mod's count of game days, for friendships and the week's gifts. It follows the world's days but never goes
 * back: when an operator sets the time back, the count waits and goes on from there, so nobody undoes a week of gifts
 * or a friendship's cooling with {@code /time set}. It starts at the world's day, as the mod counted before it. Server
 * thread only.
 */
public final class GameDays {
    private GameDaysData data = new GameDaysData();

    public void attach(GameDaysData data) {
        this.data = data;
    }

    GameDaysData data() {
        return data;
    }

    /** The day it is for the mod. */
    public long today() {
        return data.today();
    }

    /** The world has loaded: a count already begun waits for {@link #observe}, so a day the server stopped at isn't lost. */
    public void begin(long worldDay) {
        if (!data.started()) {
            observe(worldDay);
        }
    }

    /** The world's day number now (its day time / 24000); whether a new day has begun for the mod. */
    public boolean observe(long worldDay) {
        if (!data.started()) {
            data.set(worldDay, worldDay);
            return false;
        }
        long last = data.lastWorldDay();
        if (worldDay > last) {
            data.set(data.today() + worldDay - last, worldDay);
            return true;
        }
        if (worldDay < last) {
            data.set(data.today(), worldDay);
        }
        return false;
    }
}
