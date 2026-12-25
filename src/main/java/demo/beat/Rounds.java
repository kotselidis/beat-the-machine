package demo.beat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.jboss.logging.Logger;

/** Real recordings, and the pieces of them that people play. */
final class Rounds {

    private static final Logger LOG = Logger.getLogger("Beat");

    /** @param values NaN where nothing was measured */
    record Recording(String title, String unit, String step, boolean positive, String start, float[] values) {

        boolean hourly() {
            return step.equals("hour");
        }

        /** Steps that everyone sees. */
        int past() {
            return hourly() ? 5 * 24 : 12 * 7;
        }

        /** Steps to forecast. */
        int next() {
            return hourly() ? 48 : 28;
        }

        /** Steps after which things tend to repeat. */
        int season() {
            return hourly() ? 24 : 7;
        }
    }

    /** One piece of a recording. Its truth stays on the server until the player has drawn. */
    record Round(Recording of, int from) {

        float[] history() {
            return Arrays.copyOfRange(of.values, from, from + of.past());
        }

        float[] truth() {
            return Arrays.copyOfRange(of.values, from + of.past(), from + of.past() + of.next());
        }

        LocalDateTime begins() {
            var start = LocalDateTime.parse(of.start);
            return of.hourly() ? start.plusHours(from) : start.plusDays(from);
        }
    }

    private static final int FEWEST = 30; // pieces, or the same ones would come again and again

    private final List<List<Round>> pieces = new ArrayList<>(); // for each recording
    private int last = -1;

    Rounds(List<Recording> recordings) {
        for (var recording : recordings) {
            var playable = IntStream.rangeClosed(0, recording.values.length - recording.past() - recording.next())
                    .mapToObj(from -> new Round(recording, from)).filter(Rounds::playable).toList();
            if (playable.size() >= FEWEST) {
                pieces.add(playable);
            } else {
                LOG.infof("Left out, too many gaps: %s", recording.title);
            }
        }
        if (pieces.size() < 2) {
            throw new IllegalArgumentException("Not enough recordings");
        }
    }

    /** A random piece without gaps in which something happens, from another recording than the last. */
    synchronized Round pick(RandomGenerator random) {
        int next = random.nextInt(pieces.size() - (last < 0 ? 0 : 1));
        last = last >= 0 && next >= last ? next + 1 : next;
        var from = pieces.get(last);
        return from.get(random.nextInt(from.size()));
    }

    static boolean playable(Round round) {
        float[] all = Arrays.copyOfRange(round.of.values, round.from, round.from + round.of.past() + round.of.next());
        float low = Float.POSITIVE_INFINITY;
        float high = Float.NEGATIVE_INFINITY;
        int still = 0;
        int longest = 0;
        for (int i = 0; i < all.length; i++) {
            if (Float.isNaN(all[i])) {
                return false;
            }
            low = Math.min(low, all[i]);
            high = Math.max(high, all[i]);
            still = i > 0 && all[i] == all[i - 1] ? still + 1 : 0;
            longest = Math.max(longest, still);
        }
        return high > low && longest < round.of.season();
    }
}
