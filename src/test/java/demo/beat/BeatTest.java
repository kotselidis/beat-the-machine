package demo.beat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class BeatTest {

    static {
        Gpu.prepare();
    }

    /** The kernel against the same sums on the CPU, with a number of shops that does not fill the last team of threads. */
    @Test
    void theGpuGradesLikeTheCpu() throws Exception {
        int shops = 131;
        int days = 28;
        var random = new Random(1);
        try (var grader = new Grader(shops, days)) {
            for (int i = 0; i < shops * days; i++) {
                grader.truth.set(i, i % 11 == 0 ? Grader.NOTHING : random.nextFloat(100));
            }
            for (int i = 0; i < shops * Grader.LINES * days; i++) {
                grader.forecasts.set(i, random.nextFloat(100));
            }
            grader.run();
            for (int s = 0; s < shops; s++) {
                float[] sums = new float[Grader.GRADES];
                for (int d = 0; d < days; d++) {
                    float real = grader.truth.get(s * days + d);
                    int at = s * Grader.LINES * days + d;
                    if (real != Grader.NOTHING) {
                        sums[0] += Math.abs(grader.forecasts.get(at + days) - real);
                        sums[1] += Math.abs(grader.forecasts.get(at + 3 * days) - real);
                        sums[2] += real;
                        sums[3] += real >= grader.forecasts.get(at) && real <= grader.forecasts.get(at + 2 * days) ? 1 : 0;
                        sums[4]++;
                    }
                }
                for (int g = 0; g < Grader.GRADES; g++) {
                    assertEquals(sums[g], grader.grades.get(s * Grader.GRADES + g), 0.01f, "shop " + s + " grade " + g);
                }
            }
        }
    }

    @Test
    void repeatsTheLastSeason() {
        assertArrayEquals(new float[] {3, 4, 5, 3, 4}, Arena.again(new float[] {1, 2, 3, 4, 5}, 3, 5));
        assertEquals(1, Arena.error(new float[] {1, 2}, new float[] {2, 1}));
    }

    @Test
    void piecesWithGapsAreNotPlayed() {
        float[] values = new float[140];
        for (int i = 0; i < values.length; i++) {
            values[i] = i % 7;
        }
        var recording = new Rounds.Recording("", "", "day", true, "2020-01-01T00:00", values);
        assertTrue(Rounds.playable(new Rounds.Round(recording, 0)));
        values[100] = Float.NaN;
        assertFalse(Rounds.playable(new Rounds.Round(recording, 0)));
    }

    @Test
    void phonesReachOnlyWhatTheyNeed() {
        for (var path : new String[] {"/join.html", "/api/room/join", "/api/room/line", "/api/room/me/abc-1", "/room/guest/abc-1"}) {
            assertTrue(Gate.open(path), path);
        }
        for (var path : new String[] {"/", "/index.html", "/wall", "/api/round", "/api/room/start", "/api/room/close", "/api/room/result", "/room/stage", "/api/room/me/a/../../start"}) {
            assertFalse(Gate.open(path), path);
        }
        assertTrue(Gate.here("127.0.0.1"));
        assertTrue(Gate.here("::1"));
        assertFalse(Gate.here("192.168.1.20"));
        assertFalse(Gate.here(null));
    }

    @Test
    void oneJokerDoesNotMoveTheRoom() {
        assertArrayEquals(new float[] {2, 5}, Room.middle(java.util.List.of(new float[] {1, 5}, new float[] {2, 4}, new float[] {900, 6})));
        assertArrayEquals(new float[] {1.5f}, Room.middle(java.util.List.of(new float[] {1}, new float[] {2})));
    }

    @Test
    void namesAreShortAndClean() {
        assertEquals("Guest", Room.clean(" \n\t "));
        assertEquals("Ana Maria", Room.clean(" Ana \n Maria "));
        assertEquals(16, Room.clean("x".repeat(500)).length());
    }
}
