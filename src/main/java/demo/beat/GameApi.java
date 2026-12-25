package demo.beat;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.WebApplicationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

@Path("/api")
public class GameApi {

    public record Status(boolean ready, String doing, String problem) {
    }

    public record Card(String id, String title, String unit, String step, String begins, boolean positive, int next, float[] history) {

        /** All that a player may know. */
        static Card of(String id, Rounds.Round round) {
            var of = round.of();
            return new Card(id, of.title(), of.unit(), of.step(), round.begins().toString(), of.positive(), of.next(), round.history());
        }
    }

    public record Drawing(float[] line) {
    }

    public record Result(List<Arena.Player> players, float[] truth) {
    }

    @Inject
    Arena arena;

    /** Rounds that were dealt and not yet played. The oldest go when there are too many. */
    private static final Map<String, Rounds.Round> OPEN = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Rounds.Round> eldest) {
            return size() > 1000;
        }
    };

    @GET
    @Path("status")
    public Status status() {
        return new Status(arena.ready(), arena.doing(), arena.problem());
    }

    @POST
    @Path("round")
    public Card deal() {
        if (!arena.ready()) {
            throw new WebApplicationException("The models are still waking up", 503);
        }
        var round = arena.rounds().pick(RandomGenerator.getDefault());
        var id = UUID.randomUUID().toString();
        synchronized (OPEN) {
            OPEN.put(id, round);
        }
        return Card.of(id, round);
    }

    @POST
    @Path("round/{id}")
    public Result play(@PathParam("id") String id, Drawing drawing) throws Exception {
        Rounds.Round round;
        synchronized (OPEN) {
            round = OPEN.get(id);
            if (round == null) {
                throw new WebApplicationException("This round is over", 404);
            }
            if (drawing == null || drawing.line == null || drawing.line.length != round.of().next()) {
                throw new WebApplicationException("The drawing needs " + round.of().next() + " values", 400);
            }
            for (float value : drawing.line) {
                if (!Float.isFinite(value)) {
                    throw new WebApplicationException("The drawing has a gap", 400);
                }
            }
            OPEN.remove(id); // one try for each round
        }
        return new Result(arena.play(round, drawing.line), round.truth());
    }
}
