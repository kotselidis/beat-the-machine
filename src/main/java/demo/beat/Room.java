package demo.beat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.random.RandomGenerator;
import org.jboss.logging.Logger;

/** Everybody in the room draws the same round, against the clock and against the models. */
@ApplicationScoped
public class Room {

    private static final Logger LOG = Logger.getLogger("Beat");
    static final int SECONDS = 40;
    private static final int GRACE = 1500; // milliseconds, for drawings that are on their way when the clock stops
    private static final int MOST = 1000; // guests
    private static final int LINES = 200; // that the big screen shows
    private static final int NAME = 16; // letters

    public enum Phase { LOBBY, DRAW, THINK, REVEAL }

    /** What everybody knows. Never has the truth in it. */
    public record State(Phase phase, int number, GameApi.Card card, long left, int people, int locked, List<String> names) {
    }

    public record Best(String name, double error, int beaten) {
    }

    public record Total(String name, int beaten) {
    }

    /** For the big screen. @param crowd the lines that people drew @param behind for each model, how many people were closer */
    public record Result(int number, List<Arena.Player> players, float[] truth, float[][] crowd, int drawings, List<Best> best, List<Total> totals, Map<String, Integer> behind) {
    }

    /** For one phone. @param place 0 without a drawing */
    public record Mine(int number, String name, int place, int drawings, double error, List<String> beaten, int total) {
    }

    private static final class Guest {
        final String name;
        int here; // open pages
        float[] line;
        int total; // models beaten, in all rounds
        Mine last;

        Guest(String name) {
            this.name = name;
        }
    }

    private record Drawing(Guest guest, float[] line, double error) {
    }

    @Inject
    Arena arena;

    private final Map<String, Guest> guests = new LinkedHashMap<>();
    private final Map<String, Integer> pages = new LinkedHashMap<>(); // open pages of people who have not joined yet, or again
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private Phase phase = Phase.LOBBY;
    private int number;
    private Rounds.Round round;
    private GameApi.Card card;
    private long end;
    private Result result;

    void onChange(Runnable listener) {
        listeners.add(listener);
    }

    private void changed() {
        listeners.forEach(Runnable::run);
    }

    synchronized State state() {
        var here = guests.values().stream().filter(g -> g.here > 0).toList();
        int locked = (int) guests.values().stream().filter(g -> g.line != null).count();
        var names = here.stream().skip(Math.max(0, here.size() - 60)).map(g -> g.name).toList();
        return new State(phase, number, phase == Phase.LOBBY ? null : card, phase == Phase.DRAW ? Math.max(0, end - System.currentTimeMillis()) : 0, here.size(), locked, names);
    }

    /** @return the name that the guest got, or null when the room is full */
    String join(String id, String wish) {
        String name;
        synchronized (this) {
            var known = guests.get(id);
            if (known != null) {
                return known.name;
            }
            if (guests.size() >= MOST) {
                return null;
            }
            name = free(clean(wish));
            var guest = new Guest(name);
            guest.here = pages.getOrDefault(id, 0);
            guests.put(id, guest);
        }
        changed();
        return name;
    }

    static String clean(String wish) {
        String name = wish == null ? "" : wish.replaceAll("[\\p{C}\\s]+", " ").strip();
        int letters = name.codePointCount(0, name.length());
        name = letters > NAME ? name.substring(0, name.offsetByCodePoints(0, NAME)).strip() : name;
        return name.isEmpty() ? "Guest" : name;
    }

    private String free(String name) {
        var taken = guests.values().stream().map(g -> g.name.toLowerCase()).toList();
        String result = name;
        for (int i = 2; taken.contains(result.toLowerCase()); i++) {
            result = name + " " + i;
        }
        return result;
    }

    void arrive(String id) {
        synchronized (this) {
            pages.merge(id, 1, Integer::sum);
            if (guests.containsKey(id)) {
                guests.get(id).here = pages.get(id);
            }
        }
        changed();
    }

    void leave(String id) {
        synchronized (this) {
            pages.computeIfPresent(id, (key, open) -> open > 1 ? open - 1 : null);
            if (guests.containsKey(id)) {
                guests.get(id).here = pages.getOrDefault(id, 0);
            }
        }
        changed();
        closeIfAllAreDone();
    }

    /** A new round for everybody. Does nothing while one is on. */
    boolean start() {
        int mine;
        synchronized (this) {
            if (!arena.ready() || phase == Phase.DRAW || phase == Phase.THINK) {
                return false;
            }
            round = arena.rounds().pick(RandomGenerator.getDefault());
            mine = ++number;
            card = GameApi.Card.of("room-" + mine, round);
            guests.values().forEach(g -> g.line = null);
            result = null;
            phase = Phase.DRAW;
            end = System.currentTimeMillis() + SECONDS * 1000L;
        }
        changed();
        closeAfter(SECONDS * 1000L + GRACE, mine);
        return true;
    }

    /** @return whether the drawing counts */
    boolean draw(String id, int number, float[] line) {
        synchronized (this) {
            var guest = guests.get(id);
            if (guest == null || phase != Phase.DRAW || number != this.number || line == null || line.length != round.of().next()) {
                return false;
            }
            float low = Float.POSITIVE_INFINITY;
            float high = Float.NEGATIVE_INFINITY;
            for (float value : card.history()) {
                low = Math.min(low, value);
                high = Math.max(high, value);
            }
            float room = 2 * (high - low); // nobody may squeeze the picture for the others
            float[] kept = new float[line.length];
            for (int i = 0; i < line.length; i++) {
                if (!Float.isFinite(line[i])) {
                    return false;
                }
                kept[i] = Math.clamp(line[i], round.of().positive() ? Math.max(0, low - room) : low - room, high + room);
            }
            guest.line = kept;
        }
        changed();
        closeIfAllAreDone();
        return true;
    }

    private void closeIfAllAreDone() {
        int mine;
        synchronized (this) {
            boolean anyone = guests.values().stream().anyMatch(g -> g.line != null);
            if (phase != Phase.DRAW || !anyone || guests.values().stream().anyMatch(g -> g.here > 0 && g.line == null)) {
                return;
            }
            mine = number;
        }
        Thread.ofVirtual().start(() -> close(mine));
    }

    /** Stops the clock. The phones send what they have, as they do when the time is over. */
    void close() {
        int mine;
        synchronized (this) {
            if (phase != Phase.DRAW || end <= System.currentTimeMillis()) {
                return;
            }
            mine = number;
            end = System.currentTimeMillis();
        }
        changed();
        closeAfter(GRACE, mine);
    }

    private void closeAfter(long millis, int mine) {
        Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(millis);
                close(mine);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void close(int mine) {
        Rounds.Round played;
        var drawings = new ArrayList<Drawing>();
        synchronized (this) {
            if (phase != Phase.DRAW || number != mine) {
                return;
            }
            phase = Phase.THINK;
            played = round;
            float[] truth = played.truth();
            for (var guest : guests.values()) {
                guest.last = new Mine(mine, guest.name, 0, 0, 0, List.of(), guest.total);
                if (guest.line != null) {
                    drawings.add(new Drawing(guest, guest.line, Arena.error(guest.line, truth)));
                }
            }
        }
        changed();
        try {
            var rivals = arena.rivals(played);
            synchronized (this) {
                result = grade(mine, played, drawings, rivals);
                phase = Phase.REVEAL;
            }
        } catch (Exception e) {
            LOG.error("The round failed", e);
            synchronized (this) {
                phase = Phase.LOBBY;
            }
        }
        changed();
    }

    private Result grade(int mine, Rounds.Round played, List<Drawing> drawings, List<Arena.Player> players) {
        drawings.sort(Comparator.comparingDouble(Drawing::error));
        var models = players.stream().filter(p -> p.low() != null).toList();
        var behind = new LinkedHashMap<String, Integer>();
        for (var model : models) {
            behind.put(model.name(), (int) drawings.stream().filter(d -> d.error < model.error()).count());
        }
        var best = new ArrayList<Best>();
        for (int i = 0; i < drawings.size(); i++) {
            var d = drawings.get(i);
            var beaten = models.stream().filter(m -> d.error < m.error()).map(Arena.Player::name).toList();
            d.guest.total += beaten.size();
            d.guest.last = new Mine(mine, d.guest.name, i + 1, drawings.size(), d.error, beaten, d.guest.total);
            if (i < 5) {
                best.add(new Best(d.guest.name, d.error, beaten.size()));
            }
        }
        float[] truth = played.truth();
        if (!drawings.isEmpty()) {
            float[] middle = middle(drawings.stream().map(Drawing::line).toList());
            players.add(new Arena.Player("The room", drawings.size() == 1 ? "1 drawing" : drawings.size() + " drawings", middle, null, null, Arena.error(middle, truth), 0));
        }
        players.sort(Comparator.comparingDouble(Arena.Player::error));
        var totals = guests.values().stream().filter(g -> g.total > 0).sorted(Comparator.comparingInt((Guest g) -> -g.total)).limit(5).map(g -> new Total(g.name, g.total)).toList();
        // evenly from best to worst, if there are too many
        int shown = Math.min(LINES, drawings.size());
        float[][] crowd = new float[shown][];
        for (int i = 0; i < shown; i++) {
            crowd[i] = drawings.get((int) ((long) i * drawings.size() / shown)).line;
        }
        return new Result(mine, players, truth, crowd, drawings.size(), best, totals, behind);
    }

    /** At each step, half of the lines are above and half below. One joker does not move it. */
    static float[] middle(List<float[]> lines) {
        float[] result = new float[lines.getFirst().length];
        float[] values = new float[lines.size()];
        for (int step = 0; step < result.length; step++) {
            for (int i = 0; i < values.length; i++) {
                values[i] = lines.get(i)[step];
            }
            Arrays.sort(values);
            result[step] = (values[(values.length - 1) / 2] + values[values.length / 2]) / 2;
        }
        return result;
    }

    synchronized Result result() {
        return phase == Phase.REVEAL ? result : null;
    }

    synchronized Mine mine(String id) {
        var guest = guests.get(id);
        return guest == null || phase != Phase.REVEAL ? null : guest.last;
    }
}
