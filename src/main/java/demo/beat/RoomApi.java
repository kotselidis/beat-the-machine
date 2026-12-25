package demo.beat;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import java.util.Map;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Phones reach only join, line and me; see Gate. */
@Path("/api/room")
public class RoomApi {

    public record Wish(String id, String name) {
    }

    public record Name(String name) {
    }

    public record Line(String id, int number, float[] line) {
    }

    public record Address(String url, boolean open) {
    }

    @Inject
    Room room;
    @ConfigProperty(name = "quarkus.http.host")
    String host;
    @ConfigProperty(name = "quarkus.http.port")
    int port;
    @ConfigProperty(name = "beat.address")
    Optional<String> address;

    @POST
    @Path("join")
    public Name join(Wish wish) {
        if (wish == null || wish.id == null || !wish.id.matches("[\\w-]{8,64}")) {
            throw new WebApplicationException("No id", 400);
        }
        String name = room.join(wish.id, wish.name);
        if (name == null) {
            throw new WebApplicationException("The room is full", 503);
        }
        return new Name(name);
    }

    @POST
    @Path("line")
    public void line(Line line) {
        if (line == null || line.id == null || !room.draw(line.id, line.number, line.line)) {
            throw new WebApplicationException("This drawing does not count", 409);
        }
    }

    @GET
    @Path("me/{id}")
    public Room.Mine me(@PathParam("id") String id) {
        var mine = room.mine(id);
        if (mine == null) {
            throw new WebApplicationException("Nothing yet", 404);
        }
        return mine;
    }

    @POST
    @Path("start")
    public void start() {
        if (!room.start()) {
            throw new WebApplicationException("Not now", 409);
        }
    }

    @POST
    @Path("close")
    public void close() {
        room.close();
    }

    @GET
    @Path("result")
    public Room.Result result() {
        var result = room.result();
        if (result == null) {
            throw new WebApplicationException("Nothing yet", 404);
        }
        return result;
    }

    @GET
    @Path("address")
    public Address address() {
        boolean open = !Gate.here(host) && !host.equals("localhost");
        return new Address("http://" + (open ? address.orElseGet(Gate::address) : "localhost") + ":" + port, open);
    }

    @GET
    @Path("qr.svg")
    @Produces("image/svg+xml")
    public String qr() throws Exception {
        var code = new QRCodeWriter().encode(address().url, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.MARGIN, 2));
        var path = new StringBuilder();
        for (int y = 0; y < code.getHeight(); y++) {
            for (int x = 0; x < code.getWidth(); x++) {
                if (code.get(x, y)) {
                    path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 %d %d\" shape-rendering=\"crispEdges\"><path fill=\"#fff\" d=\"M0 0h%dv%dH0z\"/><path d=\"%s\"/></svg>"
                .formatted(code.getWidth(), code.getHeight(), code.getWidth(), code.getHeight(), path);
    }
}
