package fridges;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

public final class Experiment {
    private static final int THREADS = Math.max(1, Runtime.getRuntime().availableProcessors());

    private Experiment() {
    }

    public static List<RunResult> replicate(Params p, double simTime, double warmUp, int n) {
        return parallel(n, i -> FridgeModel.run(p, simTime, warmUp));
    }

    public static <T> List<T> parallel(int n, IntFunction<T> task) {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                final int k = i;
                futures.add(pool.submit(() -> task.apply(k)));
            }
            List<T> out = new ArrayList<>();
            for (Future<T> f : futures) out.add(f.get());
            return out;
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException(e.getCause() != null ? e.getCause() : e);
        } finally {
            pool.shutdown();
        }
    }
}
