package me.bytefox.hearthvalley.parts;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.friendship.FriendshipLevels;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.mood.MoodTable;
import me.bytefox.hearthvalley.needs.NeedsTable;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.Archetypes;
import me.bytefox.hearthvalley.requests.HuntTargets;
import me.bytefox.hearthvalley.requests.RequestTable;
import me.bytefox.hearthvalley.requests.RequestThings;
import me.bytefox.hearthvalley.village.CohesionTable;
import me.bytefox.hearthvalley.voice.Catchphrases;
import net.neoforged.fml.ModList;

/** The tables read from {@code config/hearthvalley/content/}: when the server starts, and again on command. */
public final class ContentTables implements Tables {
    private final ContentLibrary content;
    private volatile List<Archetype> archetypes = List.of();
    private volatile FriendshipLevels friendship = FriendshipLevels.NONE;
    private volatile GiftTastes tastes = GiftTastes.NONE;
    private volatile Catchphrases catchphrases = Catchphrases.NONE;
    private volatile CohesionTable cohesion = CohesionTable.DEFAULT;
    private volatile MoodTable moods = MoodTable.NONE;
    private volatile CareTable care = CareTable.DEFAULT;
    private volatile CalendarTable calendar = CalendarTable.DEFAULT;
    private volatile NeedsTable needs = NeedsTable.DEFAULT;
    private volatile RequestTable requests = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE));
    private volatile RequestThings requestThings = RequestThings.parse(ContentLibrary.bundled(RequestThings.FILE));
    private volatile HuntTargets huntTargets = HuntTargets.parse(ContentLibrary.bundled(HuntTargets.FILE));

    public ContentTables(Path config) {
        content = new ContentLibrary(config, files());
        content.onReload(this::read);
    }

    /** The content files laid out in {@code config/hearthvalley/content/}, other mods' tastes among them. */
    private static List<String> files() {
        List<String> files = new ArrayList<>(List.of(Archetypes.FILE, FriendshipLevels.FILE, GiftTastes.FILE, Catchphrases.FILE,
                CohesionTable.FILE, MoodTable.FILE, CareTable.FILE, CalendarTable.FILE, NeedsTable.FILE, RequestTable.FILE,
                RequestThings.FILE, HuntTargets.FILE));
        files.addAll(GiftTastes.INTEGRATIONS);
        return List.copyOf(files);
    }

    public void reload() {
        content.reload();
    }

    private void read() {
        archetypes = List.copyOf(Archetypes.parse(content.text(Archetypes.FILE)));
        friendship = FriendshipLevels.parse(content.text(FriendshipLevels.FILE));
        // Other mods' tastes only where the mod is installed.
        tastes = GiftTastes.parse(content.text(GiftTastes.FILE), GiftTastes.INTEGRATIONS.stream().map(content::text)
                .filter(json -> ModList.get().isLoaded(GiftTastes.modOf(json))).toList());
        catchphrases = Catchphrases.parse(content.text(Catchphrases.FILE));
        cohesion = CohesionTable.parse(content.text(CohesionTable.FILE));
        moods = MoodTable.parse(content.text(MoodTable.FILE));
        care = CareTable.parse(content.text(CareTable.FILE));
        needs = NeedsTable.parse(content.text(NeedsTable.FILE));
        requests = RequestTable.parse(content.text(RequestTable.FILE));
        requestThings = RequestThings.parse(content.text(RequestThings.FILE));
        huntTargets = HuntTargets.parse(content.text(HuntTargets.FILE));
        CalendarTable read = CalendarTable.parse(content.text(CalendarTable.FILE));
        calendar = content.unread(CalendarTable.FILE) ? read.guessed() : read;
    }

    @Override
    public List<Archetype> archetypes() {
        return archetypes;
    }

    @Override
    public FriendshipLevels friendship() {
        return friendship;
    }

    @Override
    public GiftTastes tastes() {
        return tastes;
    }

    @Override
    public Catchphrases catchphrases() {
        return catchphrases;
    }

    @Override
    public CohesionTable cohesion() {
        return cohesion;
    }

    @Override
    public MoodTable moods() {
        return moods;
    }

    @Override
    public CareTable care() {
        return care;
    }

    @Override
    public CalendarTable calendar() {
        return calendar;
    }

    @Override
    public NeedsTable needs() {
        return needs;
    }

    @Override
    public RequestTable requests() {
        return requests;
    }

    @Override
    public RequestThings requestThings() {
        return requestThings;
    }

    @Override
    public HuntTargets huntTargets() {
        return huntTargets;
    }
}
