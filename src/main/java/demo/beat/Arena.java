package demo.beat;

import ai.beestream.jitcast.api.ForecastEngine;
import ai.beestream.jitcast.api.TimeSeries;
import ai.beestream.jitcast.chronos2.tornado.TornadoChronos2Engine;
import ai.beestream.jitcast.timesfm.tornado.TornadoTimesFmEngine;
import ai.beestream.jitcast.timestral.tornado.TornadoTimestralEngine;
import ai.beestream.jitcast.toto.tornado.TornadoTotoEngine;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** The rivals. All of them share one GPU, and one thread that talks to it. */
@ApplicationScoped
public class Arena {

    private static final Logger LOG = Logger.getLogger("Beat");

    /** One line on the board. @param low and high null if the player gives only one line @param error average distance from the truth */
    public record Player(String name, String maker, float[] line, float[] low, float[] high, double error, double millis) {
    }

    private interface Load {
        ForecastEngine from(Path folder) throws Exception;
    }

    private record Rival(String name, String maker, ForecastEngine engine) {
    }

    @ConfigProperty(name = "beat.store")
    Path folder;

    @ConfigProperty(name = "quarkus.http.port")
    int port;

    private final ExecutorService gpu = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("gpu").factory());
    private final List<Rival> rivals = new ArrayList<>();
    private Store store;
    private volatile Rounds rounds;
    private Wall wall;
    private ForecastEngine crowd;
    private volatile String doing = "Starting";
    private long told;
    private volatile boolean ready;
    private volatile String problem = "";

    void start(@Observes StartupEvent event) {
        gpu.submit(() -> {
            try {
                store = new Store(folder);
                store.fill(this::tell);
                long begin = System.nanoTime();
                rounds = new Rounds(Recordings.all(store));
                join("Toto 2.0", "Datadog", "toto-22m", TornadoTotoEngine::load);
                join("Timestral", "Mistral AI", "timestral-28m", TornadoTimestralEngine::load);
                join("Chronos-2", "Amazon", "chronos-2-small", TornadoChronos2Engine::load);
                join("TimesFM 2.5", "Google", "timesfm-2.5", TornadoTimesFmEngine::load);
                doing = "Opening 1,115 shops";
                crowd = TornadoTotoEngine.load(store.model("toto-4m"));
                wall = new Wall(Recordings.shops(store), crowd);
                wall.step();
                ready = true;
                LOG.infof("Ready in %.1f s", (System.nanoTime() - begin) / 1e9);
                System.out.printf("%nOpen http://localhost:%d in your browser%n%n", port);
            } catch (Throwable t) {
                problem = String.valueOf(t.getMessage());
                LOG.error("The models did not start", t);
            }
        });
    }

    /** The page shows every word; the terminal gets one now and then. */
    private void tell(String now) {
        doing = now;
        if (System.nanoTime() - told > 3e9) {
            told = System.nanoTime();
            LOG.info(now);
        }
    }

    /** Loads a model and lets it warm up on both kinds of round. */
    private void join(String name, String maker, String folder, Load load) throws Exception {
        doing = "Waking " + name;
        var engine = load.from(store.model(folder));
        rivals.add(new Rival(name, maker, engine));
        for (int[] shape : new int[][] {{5 * 24, 48}, {12 * 7, 28}}) {
            float[] wave = new float[shape[0]];
            for (int i = 0; i < wave.length; i++) {
                wave[i] = (float) (10 + Math.sin(i / 3.8));
            }
            for (int i = 0; i < 3; i++) {
                engine.forecast(List.of(TimeSeries.univariate(wave)), shape[1]);
            }
        }
    }

    void stop(@Observes ShutdownEvent event) throws Exception {
        gpu.submit(() -> {
            if (wall != null) {
                wall.close();
            }
            if (crowd != null) {
                crowd.close();
            }
            for (var rival : rivals) {
                rival.engine.close();
            }
            return null;
        });
        gpu.shutdown();
        gpu.awaitTermination(10, TimeUnit.SECONDS);
    }

    boolean ready() {
        return ready;
    }

    String doing() {
        return doing;
    }

    String problem() {
        return problem;
    }

    Rounds rounds() {
        return rounds;
    }

    <T> T onGpu(Callable<T> work) throws Exception {
        return gpu.submit(work).get();
    }

    byte[] nextDay() throws Exception {
        return onGpu(wall::step);
    }

    /** Everyone forecasts the round; the models see the same history as the player. @return best first */
    List<Player> play(Rounds.Round round, float[] drawn) throws Exception {
        var players = rivals(round);
        players.add(new Player("You", "", drawn, null, null, error(drawn, round.truth()), 0));
        players.sort(Comparator.comparingDouble(Player::error));
        return players;
    }

    /** The models, and the one that needs no model. Only the models have a band. */
    List<Player> rivals(Rounds.Round round) throws Exception {
        float[] truth = round.truth();
        float[] history = round.history();
        boolean positive = round.of().positive();
        var players = new ArrayList<Player>();
        float[] again = again(history, round.of().season(), truth.length);
        players.add(new Player(round.of().hourly() ? "Same as yesterday" : "Same as last week", "no model", again, null, null, error(again, truth), 0));
        players.addAll(onGpu(() -> {
            var answers = new ArrayList<Player>();
            for (var rival : rivals) {
                long start = System.nanoTime();
                var forecast = rival.engine.forecast(List.of(TimeSeries.univariate(history)), truth.length).getFirst();
                double millis = (System.nanoTime() - start) / 1e6;
                float[] line = floor(forecast.median(0), positive);
                answers.add(new Player(rival.name, rival.maker, line, floor(Wall.line(forecast, 0.1f), positive), floor(Wall.line(forecast, 0.9f), positive),
                        error(line, truth), millis));
            }
            return answers;
        }));
        return players;
    }

    /** Repeats the last season. */
    static float[] again(float[] history, int season, int steps) {
        float[] result = new float[steps];
        for (int i = 0; i < steps; i++) {
            result[i] = history[history.length - season + i % season];
        }
        return result;
    }

    static double error(float[] line, float[] truth) {
        double sum = 0;
        for (int i = 0; i < truth.length; i++) {
            sum += Math.abs(line[i] - truth[i]);
        }
        return sum / truth.length;
    }

    private static float[] floor(float[] line, boolean positive) {
        float[] result = Arrays.copyOf(line, line.length);
        for (int i = 0; positive && i < result.length; i++) {
            result[i] = Math.max(0, result[i]);
        }
        return result;
    }
}
