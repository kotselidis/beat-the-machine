package demo.beat;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.annotations.QuarkusMain;
import java.util.List;

@QuarkusMain
public class Main {

    public static void main(String[] args) {
        Gpu.prepare();
        if (List.of(args).contains("--audience")) {
            System.setProperty("quarkus.http.host", "0.0.0.0");
        }
        Quarkus.run(args);
    }
}
