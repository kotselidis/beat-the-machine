package demo.beat;

/** What TornadoVM has to know before its first use. */
final class Gpu {

    private Gpu() {
    }

    static void prepare() {
        if (System.getProperty("tornado.device.memory") == null) {
            System.setProperty("tornado.device.memory", System.getenv().getOrDefault("GPU_MEMORY", "8GB"));
        }
        // with the drivers for CUDA and Metal side by side, TornadoVM would ask for CUDA, also on a Mac
        if (System.getProperty("os.name").startsWith("Mac") && System.getProperty("tornado.metal.priority") == null) {
            System.setProperty("tornado.metal.priority", "100");
        }
    }
}
