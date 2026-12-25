package demo.beat;

import ai.beestream.jitcast.api.Forecast;
import ai.beestream.jitcast.api.ForecastEngine;
import ai.beestream.jitcast.api.TimeSeries;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;

/** Every shop of a chain. Each step is one more day: all shops get a new forecast for the next four weeks, and a grade for it. */
final class Wall implements AutoCloseable {

    static final int SEEN = 256; // days that the model reads
    static final int SHOWN = 28;
    static final int NEXT = 28;
    static final int HEADER = 56;
    static final int TILE = SHOWN + 4 * NEXT + 2;

    private final int days;
    private final int firstDay;
    private final float[][] sales;
    private final float[] most;
    private final ForecastEngine engine;
    private final Grader grader;
    private int today = SEEN;
    private long made;

    Wall(Recordings.Shops chain, ForecastEngine engine) {
        firstDay = chain.firstDay();
        sales = chain.sales();
        int shops = sales.length;
        days = sales[0].length;
        most = new float[shops];
        for (int s = 0; s < shops; s++) {
            for (float sold : sales[s]) {
                most[s] = sold > most[s] ? sold : most[s];
            }
        }
        this.engine = engine;
        grader = new Grader(shops, NEXT);
    }

    int shops() {
        return sales.length;
    }

    /** Forecasts and grades one day, and moves on to the next. @return the picture for the page, see wall.js */
    byte[] step() {
        int shops = sales.length;
        var series = new ArrayList<TimeSeries>(shops);
        for (var shop : sales) {
            series.add(TimeSeries.univariate(Arrays.copyOfRange(shop, today - SEEN, today)));
        }
        long start = System.nanoTime();
        var forecasts = engine.forecast(series, NEXT);
        long forecast = System.nanoTime() - start;
        made += shops;

        for (int s = 0; s < shops; s++) {
            var f = forecasts.get(s);
            float[][] lines = {line(f, 0.1f), f.median(0), line(f, 0.9f)};
            for (int d = 0; d < NEXT; d++) {
                int at = s * Grader.LINES * NEXT + d;
                for (int l = 0; l < 3; l++) {
                    grader.forecasts.set(at + l * NEXT, Math.max(0, lines[l][d])); // nobody sells less than nothing
                }
                grader.forecasts.set(at + 3 * NEXT, lastWeek(sales[s], today, d));
                float real = sales[s][today + d];
                grader.truth.set(s * NEXT + d, Float.isNaN(real) ? Grader.NOTHING : real);
            }
        }
        start = System.nanoTime();
        grader.run();
        long grading = System.nanoTime() - start;
        byte[] picture = picture(forecast, grading);
        today = today + 1 + NEXT > days ? SEEN : today + 1;
        return picture;
    }

    /** The same weekday of the last week before today. */
    static float lastWeek(float[] shop, int today, int ahead) {
        float value = shop[today - 7 + ahead % 7];
        return Float.isNaN(value) ? 0 : value;
    }

    static float[] line(Forecast forecast, float level) {
        int best = 0;
        for (int q = 1; q < forecast.levels().length; q++) {
            if (Math.abs(forecast.levels()[q] - level) < Math.abs(forecast.levels()[best] - level)) {
                best = q;
            }
        }
        return forecast.values()[0][best];
    }

    private byte[] picture(long forecast, long grading) {
        int shops = sales.length;
        double error = 0;
        double lazy = 0;
        double sold = 0;
        double inside = 0;
        double count = 0;
        int better = 0;
        int graded = 0;
        var out = ByteBuffer.allocate(HEADER + shops * TILE).order(ByteOrder.LITTLE_ENDIAN).position(HEADER);
        for (int s = 0; s < shops; s++) {
            float e = grader.grades.get(s * Grader.GRADES);
            float l = grader.grades.get(s * Grader.GRADES + 1);
            float total = grader.grades.get(s * Grader.GRADES + 2);
            float n = grader.grades.get(s * Grader.GRADES + 4);
            error += e;
            lazy += l;
            sold += total;
            inside += grader.grades.get(s * Grader.GRADES + 3);
            count += n;
            if (total > 0) {
                graded++;
                better += e < l ? 1 : 0;
            }
            for (int d = today - SHOWN; d < today; d++) {
                out.put(level(sales[s][d], most[s]));
            }
            for (int d = 0; d < NEXT; d++) {
                out.put(level(sales[s][today + d], most[s]));
            }
            for (int l3 = 0; l3 < 3; l3++) {
                for (int d = 0; d < NEXT; d++) {
                    out.put(level(grader.forecasts.get((s * Grader.LINES + l3) * NEXT + d), most[s]));
                }
            }
            out.put((byte) (total > 0 ? Math.min(254, Math.round(254 * e / total)) : 255));
            out.put((byte) (total > 0 ? Math.min(254, Math.round(254 * l / total)) : 255));
        }
        out.putInt(0, firstDay + today).putInt(4, shops).putInt(8, SHOWN).putInt(12, NEXT).putInt(16, (int) (forecast / 1000)).putInt(20, (int) (grading / 1000));
        out.putInt(24, better).putInt(28, graded).putFloat(32, (float) (error / sold)).putFloat(36, (float) (lazy / sold)).putFloat(40, (float) (inside / count));
        out.putDouble(48, made);
        return out.array();
    }

    /** 0 to 254 for a value, 255 for a day without a record. */
    static byte level(float value, float most) {
        return (byte) (Float.isNaN(value) || most <= 0 ? 255 : Math.clamp(Math.round(254 * value / most), 0, 254));
    }

    @Override
    public void close() throws Exception {
        grader.close();
    }
}
