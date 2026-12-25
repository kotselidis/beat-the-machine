package demo.beat;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.event.Observes;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Set;

/** The browser on this computer may do everything. Phones get the page to join, and what that page needs. */
public class Gate {

    private static final Set<String> FOR_PHONES = Set.of("/join.html", "/join.js", "/chart.js", "/style.css", "/api/room/join", "/api/room/line");

    void guard(@Observes Filters filters) {
        filters.register(this::check, 1000);
    }

    private void check(RoutingContext call) {
        String path = call.normalizedPath();
        if (here(call.request().remoteAddress().hostAddress()) || open(path)) {
            call.next();
        } else if (path.equals("/")) {
            call.redirect("/join.html");
        } else {
            call.response().setStatusCode(403).end();
        }
    }

    static boolean open(String path) {
        return FOR_PHONES.contains(path) || path.matches("/room/guest/[\\w-]{1,64}|/api/room/me/[\\w-]{1,64}");
    }

    static boolean here(String address) {
        try {
            return address != null && InetAddress.ofLiteral(address).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** The address of this computer on the network that leads outside. Nothing is sent to find it. */
    static String address() {
        try (var socket = new DatagramSocket()) {
            socket.connect(new InetSocketAddress(InetAddress.ofLiteral("192.0.2.1"), 9)); // an address reserved for examples
            return socket.getLocalAddress().getHostAddress();
        } catch (Exception e) {
            return "127.0.0.1";
        }
    }
}
