package demo.beat;

import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.PathParam;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Tells every page in the room what is going on. */
@Singleton
public class RoomSockets {

    private static final int PAUSE = 150; // milliseconds: when a hundred people lock in at once, a few messages say it all

    @Inject
    Room room;

    private final Set<WebSocketConnection> pages = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean planned = new AtomicBoolean();

    @PostConstruct
    void listen() {
        room.onChange(this::tell);
    }

    private void tell() {
        if (planned.compareAndSet(false, true)) {
            Thread.ofVirtual().start(() -> {
                try {
                    Thread.sleep(PAUSE);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                planned.set(false); // before reading, so that a change from now on gets its own message
                var state = room.state();
                pages.forEach(page -> send(page, state));
            });
        }
    }

    private void send(WebSocketConnection page, Room.State state) {
        page.sendText(state).subscribe().with(done -> { }, failed -> pages.remove(page));
    }

    void add(WebSocketConnection page) {
        pages.add(page);
        send(page, room.state());
    }

    void remove(WebSocketConnection page) {
        pages.remove(page);
    }

    @WebSocket(path = "/room/stage")
    public static class Stage {
        @Inject
        RoomSockets all;

        @OnOpen
        void open(WebSocketConnection page) {
            all.add(page);
        }

        @OnClose
        void close(WebSocketConnection page) {
            all.remove(page);
        }
    }

    @WebSocket(path = "/room/guest/{id}")
    public static class Phone {
        @Inject
        RoomSockets all;
        @Inject
        Room room;

        @OnOpen
        void open(@PathParam String id, WebSocketConnection page) {
            all.add(page);
            room.arrive(id);
        }

        @OnClose
        void close(@PathParam String id, WebSocketConnection page) {
            all.remove(page);
            room.leave(id);
        }
    }
}
