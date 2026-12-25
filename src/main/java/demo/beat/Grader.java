package demo.beat;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** Holds every forecast on the wall against what the shop really sold. */
final class Grader implements AutoCloseable {

    /** Marks a day without a record. */
    static final float NOTHING = -1f;
    static final int LINES = 4; // low, middle, high, the same as last week
    static final int GRADES = 5; // error, error of last week, sales, days inside the band, days
    private static final int TEAM = 64;

    /** One GPU thread for each shop. */
    static void grade(KernelContext gpu, FloatArray forecasts, FloatArray truth, FloatArray grades, int shops, int days) {
        int shop = gpu.globalIdx;
        if (shop < shops) {
            float error = 0f;
            float lazy = 0f;
            float sold = 0f;
            float inside = 0f;
            float count = 0f;
            for (int day = 0; day < days; day++) {
                float real = truth.get(shop * days + day);
                if (real >= 0f) {
                    int at = shop * LINES * days + day;
                    float low = forecasts.get(at);
                    float middle = forecasts.get(at + days);
                    float high = forecasts.get(at + 2 * days);
                    error += TornadoMath.abs(middle - real);
                    lazy += TornadoMath.abs(forecasts.get(at + 3 * days) - real);
                    sold += real;
                    count += 1f;
                    if (real >= low && real <= high) {
                        inside += 1f;
                    }
                }
            }
            grades.set(shop * GRADES, error);
            grades.set(shop * GRADES + 1, lazy);
            grades.set(shop * GRADES + 2, sold);
            grades.set(shop * GRADES + 3, inside);
            grades.set(shop * GRADES + 4, count);
        }
    }

    final FloatArray forecasts;
    final FloatArray truth;
    final FloatArray grades;
    private final TornadoExecutionPlan plan;

    Grader(int shops, int days) {
        forecasts = new FloatArray(shops * LINES * days);
        truth = new FloatArray(shops * days);
        grades = new FloatArray(shops * GRADES);
        var gpu = new KernelContext();
        var graph = new TaskGraph("wall").transferToDevice(DataTransferMode.EVERY_EXECUTION, forecasts, truth)
                .task("grade", Grader::grade, gpu, forecasts, truth, grades, shops, days).transferToHost(DataTransferMode.EVERY_EXECUTION, grades);
        var grid = new WorkerGrid1D((shops + TEAM - 1) / TEAM * TEAM);
        grid.setLocalWork(TEAM, 1, 1);
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(new GridScheduler("wall.grade", grid));
    }

    void run() {
        plan.execute();
    }

    @Override
    public void close() throws Exception {
        plan.freeDeviceMemory();
        plan.close();
    }
}
