package demo.beat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Consumer;

/** The models and the recordings. They come from Hugging Face at the first start, and stay in a folder of this computer. */
final class Store {

    /** @param name where it is kept @param from its place on Hugging Face, at a fixed revision */
    private record Item(String name, String from, long size, String sha256) {
    }

    private static final List<Item> ITEMS = List.of(
            new Item("data/demand.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/proenfo_gfc14/train-00000-of-00001.parquet",
                    200_402, "384505830c3b16a732c5feddfa41195e06387b3908a9a9fd78116298e8c6ecda"),
            new Item("data/price.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/epf_np/train-00000-of-00001.parquet",
                    845_111, "16c7722e8fc3905cccf3652e2a3982133dc0f7ba99d1c83782fe0a8c84de0a7c"),
            new Item("data/solar.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/solar_with_weather/1H/train-00000-of-00001.parquet",
                    830_505, "b869eca73035a6e480798210ad93ba114e172e039605101e192884778f1d8a77"),
            new Item("data/weather.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/jena_weather/1H/train-00000-of-00001.parquet",
                    765_995, "3fb5a84924facab11a47ffab0d0cc96136e6a70cadb09c36cf89c364bf2c1d86"),
            new Item("data/transformer.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/ETT/1H/train-00000-of-00001.parquet",
                    531_145, "e742c83a9eb6af84c2c4f8105193dbdde3cfc729d25be5985ffed96aae78581c"),
            new Item("data/groceries.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/rohlik_orders/1D/train-00000-of-00001.parquet",
                    125_366, "de43786b272ca6f36a0f5f298d2fe14277f43d1e7b595d85fb5cff0b9efbfe00"),
            new Item("data/shops.parquet", "datasets/autogluon/fev_datasets/resolve/d3e7e720f4158eab03ebcb021f1cce779cd92acc/rossmann/1D/train-00000-of-00001.parquet",
                    3_864_893, "ab6c84fb0975405cbfb3caa14cd03a8a1beb9508bcffc0b3c6ce99e78f64ca3a"),
            new Item("models/toto-4m/config.json", "Datadog/Toto-2.0-4m/resolve/8306a9801cf98c0f5ffe4b2dcc8f496e616d84d9/config.json",
                    592, "7a926d130e401ab0c5fdb3564f46c8d917bd05c7b3ae26b9c22d2da2ef01d2d8"),
            new Item("models/toto-4m/model.safetensors", "Datadog/Toto-2.0-4m/resolve/8306a9801cf98c0f5ffe4b2dcc8f496e616d84d9/model.safetensors",
                    16_582_848, "316660d5afb47943e531f39242e0b02ca0b8bb73be5709dfe07ca80dfce9805e"),
            new Item("models/toto-22m/config.json", "Datadog/Toto-2.0-22m/resolve/685e4ae3e2be8d8998025e53dd98e7fdcb296a89/config.json",
                    593, "abeaf0fcd54aaac66757fde69ec3ddb4d3bfdcf96e0c8f767aefd03ab4c9e8d9"),
            new Item("models/toto-22m/model.safetensors", "Datadog/Toto-2.0-22m/resolve/685e4ae3e2be8d8998025e53dd98e7fdcb296a89/model.safetensors",
                    87_669_368, "9cd503d82df3aa71747862688f47a31c1d0a4b80f898df6e046189016eaa21dd"),
            new Item("models/timestral-28m/config.json", "mistralai/Timestral-28M/resolve/49b26409ac87b5935539a5d8ffe7f397b720db47/config.json",
                    961, "0cdf44b8ea981191de53078e0a5ecbbd437046bd939a546d5dbe17868f71281f"),
            new Item("models/timestral-28m/model.safetensors", "mistralai/Timestral-28M/resolve/49b26409ac87b5935539a5d8ffe7f397b720db47/model.safetensors",
                    111_296_464, "dfc83c6220937ce5fc6687b35a4df94cd25e28a2cfe6fb92a23dad6301b2015d"),
            new Item("models/timestral-28m/LICENSE", "mistralai/Timestral-28M/resolve/49b26409ac87b5935539a5d8ffe7f397b720db47/LICENSE",
                    1_695, "648194727930df730890e9f9affdbcc5c930d406d6829559b25ca3d5a973fc8c"),
            new Item("models/chronos-2-small/config.json", "autogluon/chronos-2-small/resolve/ddec01313e50b6bc58ebaa92ede81bc24a3d9f9a/config.json",
                    969, "f2780468adc8b16322aa0b6e28b26476c9401ecf64ab53292b6d2b0d3f423722"),
            new Item("models/chronos-2-small/model.safetensors", "autogluon/chronos-2-small/resolve/ddec01313e50b6bc58ebaa92ede81bc24a3d9f9a/model.safetensors",
                    111_749_048, "492290ae82bb89f9769e3479ce90b3179de1f33e600c34daa0352531538b23cd"),
            new Item("models/timesfm-2.5/config.json", "google/timesfm-2.5-200m-pytorch/resolve/1d952420fba87f3c6dee4f240de0f1a0fbc790e3/config.json",
                    475, "cd3315b760d5cc7e278d7afdf41b897031ced888fc6c115bd9b3ac0ea2c47408"),
            new Item("models/timesfm-2.5/model.safetensors", "google/timesfm-2.5-200m-pytorch/resolve/1d952420fba87f3c6dee4f240de0f1a0fbc790e3/model.safetensors",
                    925_181_104, "2f776efe6245e42b24bc4153ffdf61810140210e4bd3b01fb21f7aa779ab6ce8"));

    private static final String HUB = "https://huggingface.co/";

    private final Path folder;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();

    Store(Path folder) {
        this.folder = folder;
    }

    Path model(String name) {
        return folder.resolve("models").resolve(name);
    }

    Path recording(String name) {
        return folder.resolve("data").resolve(name + ".parquet");
    }

    /** Downloads what is not here yet. An interrupted download goes on where it stopped. */
    void fill(Consumer<String> doing) throws IOException, InterruptedException {
        if (ITEMS.stream().allMatch(this::here)) {
            return;
        }
        Files.createDirectories(folder);
        try (var file = FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            var lock = file.tryLock();
            if (lock == null) {
                doing.accept("Waiting for another start of the demo to finish its downloads");
                lock = file.lock();
            }
            fetch(doing);
        }
    }

    private void fetch(Consumer<String> doing) throws IOException, InterruptedException {
        var missing = ITEMS.stream().filter(i -> !here(i)).toList();
        long all = missing.stream().mapToLong(Item::size).sum();
        long done = 0;
        for (var item : missing) {
            long before = done;
            download(item, n -> doing.accept("Downloading the models and recordings, only this once: %,d of %,d MB".formatted((before + n) / 1_000_000, all / 1_000_000)));
            done += item.size;
        }
    }

    private boolean here(Item item) {
        try {
            return Files.size(folder.resolve(item.name)) == item.size;
        } catch (IOException e) {
            return false;
        }
    }

    private void download(Item item, Consumer<Long> progress) throws IOException, InterruptedException {
        var to = folder.resolve(item.name);
        var part = to.resolveSibling(to.getFileName() + ".part");
        Files.createDirectories(to.getParent());
        long have = Files.exists(part) ? Files.size(part) : 0;
        if (have >= item.size) {
            Files.delete(part);
            have = 0;
        }
        var request = HttpRequest.newBuilder(URI.create(HUB + item.from));
        if (have > 0) {
            request.header("Range", "bytes=" + have + "-");
        }
        var response = http.send(request.build(), BodyHandlers.ofInputStream());
        try (var in = response.body()) {
            if (response.statusCode() != 200 && response.statusCode() != 206) {
                throw new IOException(HUB + item.from + " answered " + response.statusCode());
            }
            have = response.statusCode() == 206 ? have : 0;
            try (var out = Files.newOutputStream(part, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    have > 0 ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                byte[] piece = new byte[1 << 18];
                for (int n; (n = in.read(piece)) >= 0;) {
                    out.write(piece, 0, n);
                    have += n;
                    progress.accept(have);
                }
            }
        }
        if (!sha256(part).equals(item.sha256)) {
            Files.delete(part);
            throw new IOException("The download of " + item.name + " is damaged. Start again to repeat it");
        }
        Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String sha256(Path file) throws IOException {
        try (var in = Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] piece = new byte[1 << 18];
            for (int n; (n = in.read(piece)) >= 0;) {
                digest.update(piece, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every JDK has it
        }
    }
}
