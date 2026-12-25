package demo.beat;

import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import io.vertx.core.buffer.Buffer;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.logging.Logger;

/** Sends the wall to every page that looks at it. The GPU works on it only while somebody does. */
@Singleton
@WebSocket(path = "/wall")
public class WallSocket {

    private static final Logger LOG = Logger.getLogger("Beat");
    private static final int FASTEST = 50; // milliseconds between two days, so that eyes and other players keep up

    @Inject
    Arena arena;

    private final Map<WebSocketConnection, AtomicInteger> pages = new ConcurrentHashMap<>(); // with pictures on their way
    private final AtomicBoolean running = new AtomicBoolean();

    @OnOpen
    void open(WebSocketConnection page) {
        pages.put(page, new AtomicInteger());
        turn();
    }

    @OnClose
    void close(WebSocketConnection page) {
        pages.remove(page);
    }

    private void turn() {
        if (running.compareAndSet(false, true)) {
            Thread.ofVirtual().start(() -> {
                try {
                    while (!pages.isEmpty()) {
                        long start = System.currentTimeMillis();
                        if (arena.ready()) {
                            var picture = Buffer.buffer(arena.nextDay());
                            pages.forEach((page, waiting) -> {
                                if (waiting.get() < 2) { // a slow page misses a few days
                                    waiting.incrementAndGet();
                                    page.sendBinary(picture).subscribe().with(done -> waiting.decrementAndGet(), failed -> pages.remove(page));
                                }
                            });
                        }
                        Thread.sleep(Math.max(1, FASTEST - (System.currentTimeMillis() - start)));
                    }
                } catch (Exception e) {
                    LOG.error("The wall stopped", e);
                } finally {
                    running.set(false);
                }
                if (!pages.isEmpty() && arena.ready()) {
                    turn(); // somebody came while the lights went out
                }
            });
        }
    }
}
