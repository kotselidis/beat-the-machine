package demo.beat;

import dev.hardwood.InputFile;
import dev.hardwood.reader.ParquetFileReader;
import dev.hardwood.row.PqList;
import dev.hardwood.schema.ColumnProjection;
import demo.beat.Rounds.Recording;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Reads the recordings from Parquet files. A row is one series: its id, its times and its values. */
final class Recordings {

    private record Series(String id, LocalDateTime start, float[] values) {
    }

    /** All shops of a chain, from the same first day on. @param sales NaN for a day without a record */
    record Shops(int firstDay, float[][] sales) {
    }

    private Recordings() {
    }

    static List<Recording> all(Store store) throws IOException {
        var all = new ArrayList<Recording>();
        all.add(hourly(store, "demand", "target", "Electricity demand of a US utility", "MW", true));
        all.add(hourly(store, "price", "target", "Electricity price on Nord Pool", "€/MWh", true));
        all.add(hourly(store, "solar", "target", "Output of a solar installation", "Wh", true));
        all.add(hourly(store, "weather", "target_1", "Air temperature in Jena, Germany", "°C", false));
        all.add(hourly(store, "transformer", "OT", "Oil temperature in a power transformer", "°C", false));
        for (var s : read(store.recording("groceries"), "orders")) {
            if (s.id.equals("Prague_1") || s.id.equals("Brno_1")) {
                all.add(new Recording("Online grocery orders in " + s.id.replace("_1", ""), "orders", "day", true, s.start.toString(), s.values));
            }
        }
        var shops = read(store.recording("shops"), "Sales");
        for (int i : new int[] {0, 9, 261}) {
            all.add(new Recording("Sales of drugstore no. " + (i + 1) + ", Germany", "€", "day", true, shops.get(i).start.toString(), shops.get(i).values));
        }
        return all;
    }

    static Shops shops(Store store) throws IOException {
        var shops = read(store.recording("shops"), "Sales");
        return new Shops((int) shops.getFirst().start.toLocalDate().toEpochDay(), shops.stream().map(Series::values).toArray(float[][]::new));
    }

    private static Recording hourly(Store store, String file, String column, String title, String unit, boolean positive) throws IOException {
        var s = read(store.recording(file), column).getFirst();
        return new Recording(title, unit, "hour", positive, s.start.toString(), s.values);
    }

    private static List<Series> read(Path file, String column) throws IOException {
        var all = new ArrayList<Series>();
        try (var reader = ParquetFileReader.open(InputFile.of(file));
                var rows = reader.buildRowReader().projection(ColumnProjection.columns("id", "timestamp", column)).build()) {
            while (rows.hasNext()) {
                rows.next();
                var start = rows.getList("timestamp").localTimestamps().getFirst();
                all.add(new Series(rows.getString("id"), start, values(rows.getList(column))));
            }
        }
        return all;
    }

    private static float[] values(PqList list) {
        var floats = list.floats();
        float[] values = new float[floats.size()];
        for (int i = 0; i < values.length; i++) {
            float v = floats.isNull(i) ? Float.NaN : floats.get(i);
            values[i] = v <= -9000 ? Float.NaN : v; // how some stations write "nothing"
        }
        return values;
    }
}
