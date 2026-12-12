package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Навантажувальний бенчмарк трьох моделей конкурентності.
 *
 * <p>Для кожної моделі: фаза розігріву (1 000 запитів) і фаза виміру (10 000 одночасних
 * запитів). Клієнтське навантаження для всіх моделей генерується однаково — кожен клієнт
 * є віртуальним потоком, тож різниця в результатах зумовлена лише реалізацією агрегатора.
 *
 * <p>Аргументи (необов'язкові): {@code --requests=10000 --warmup=1000 --pool-size=10
 * --only=pool,cf,vt}.
 */
public final class PerformanceBenchmarkMain {

    private static final List<String> DEVICES =
            List.of("DEV-IOT01", "DEV-SENSOR99", "DEV-A1B2", "DEV-GATE0042", "DEV-NODE7");
    private static final MetricType[] TYPES = MetricType.values();

    private PerformanceBenchmarkMain() {
    }

    public static void main(String[] args) {
        int requests = intArg(args, "requests", 10_000);
        int warmup = intArg(args, "warmup", 1_000);
        int poolSize = intArg(args, "pool-size", ThreadPoolTelemetryAggregator.DEFAULT_POOL_SIZE);
        String only = stringArg(args, "only", "pool,cf,vt");

        System.out.printf(Locale.ROOT, "JVM: %s %s | CPU cores: %d | max heap: %d MB%n",
                System.getProperty("java.vm.name"), Runtime.version(),
                Runtime.getRuntime().availableProcessors(),
                Runtime.getRuntime().maxMemory() / (1024 * 1024));
        System.out.printf(Locale.ROOT, "Requests: %d, warm-up: %d, thread pool size: %d%n%n",
                requests, warmup, poolSize);

        List<BenchmarkResult> results = new ArrayList<>();
        if (only.contains("pool")) {
            results.add(benchmark("ThreadPool (" + poolSize + " OS threads)",
                    () -> new ThreadPoolTelemetryAggregator(new ReplicaSimulator(), poolSize), warmup, requests));
        }
        if (only.contains("cf")) {
            results.add(benchmark("CompletableFuture",
                    () -> new CompletableFutureTelemetryAggregator(new ReplicaSimulator()), warmup, requests));
        }
        if (only.contains("vt")) {
            results.add(benchmark("Virtual Threads",
                    () -> new VirtualThreadTelemetryAggregator(new ReplicaSimulator()), warmup, requests));
        }

        printReport(results);
    }

    private static BenchmarkResult benchmark(String name, Supplier<NetworkTelemetryAggregator> factory,
                                             int warmup, int requests) {
        System.out.println(">>> " + name);
        NetworkTelemetryAggregator aggregator = factory.get();
        try {
            System.out.printf("    warm-up: %d requests...%n", warmup);
            runLoad(name, aggregator, warmup);
            System.out.printf("    execution: %d concurrent requests...%n", requests);
            BenchmarkResult result = runLoad(name, aggregator, requests);
            System.out.printf(Locale.ROOT, "    done in %.1f s%n%n", result.totalTimeMs() / 1000.0);
            return result;
        } finally {
            if (aggregator instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception e) {
                    System.err.println("Failed to close " + name + ": " + e.getMessage());
                }
            }
        }
    }

    /**
     * Запускає {@code requests} клієнтів одночасно (через спільний «стартовий постріл»)
     * і збирає метрики.
     */
    static BenchmarkResult runLoad(String name, NetworkTelemetryAggregator aggregator, int requests) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        System.gc();
        threads.resetPeakThreadCount();

        long[] latencies = new long[requests];
        AtomicInteger failures = new AtomicInteger();
        AtomicLong peakHeap = new AtomicLong(usedHeapMb());
        CountDownLatch startSignal = new CountDownLatch(1);

        Thread heapSampler = Thread.ofPlatform().daemon().name("heap-sampler").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                peakHeap.accumulateAndGet(usedHeapMb(), Math::max);
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });

        long startNanos;
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < requests; i++) {
                int index = i;
                clients.submit(() -> {
                    SensorQuery query = randomQuery();
                    awaitQuietly(startSignal);
                    long begin = System.nanoTime();
                    try {
                        aggregator.fetchFastestMetric(query);
                    } catch (TelemetryUnavailableException e) {
                        failures.incrementAndGet();
                    }
                    latencies[index] = System.nanoTime() - begin;
                });
            }
            startNanos = System.nanoTime();
            startSignal.countDown();
        } // close() чекає на завершення всіх клієнтів
        long totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        heapSampler.interrupt();
        long heapNow = usedHeapMb();
        peakHeap.accumulateAndGet(heapNow, Math::max);

        LatencyStats stats = new LatencyStats(latencies);
        double throughput = requests / Math.max(totalMs / 1000.0, 0.001);
        return new BenchmarkResult(name, requests, failures.get(), totalMs, throughput,
                stats.percentileMs(50), stats.percentileMs(95), stats.percentileMs(99),
                threads.getPeakThreadCount(), heapNow, peakHeap.get());
    }

    private static void printReport(List<BenchmarkResult> results) {
        String line = "-".repeat(132);
        System.out.println(line);
        System.out.printf(Locale.ROOT, "%-28s %9s %8s %10s %12s %9s %9s %9s %12s %10s %11s%n",
                "Approach", "Requests", "Failed", "Time, s", "Throughput", "p50, ms", "p95, ms",
                "p99, ms", "Peak threads", "Heap, MB", "Peak heap");
        System.out.println(line);
        for (BenchmarkResult r : results) {
            System.out.printf(Locale.ROOT, "%-28s %9d %8d %10.2f %8.1f op/s %9.0f %9.0f %9.0f %12d %10d %11d%n",
                    r.approach(), r.requests(), r.failures(), r.totalTimeMs() / 1000.0,
                    r.throughputOpsPerSec(), r.p50Ms(), r.p95Ms(), r.p99Ms(),
                    r.peakPlatformThreads(), r.heapUsedMb(), r.peakHeapUsedMb());
        }
        System.out.println(line);

        results.stream()
                .max((a, b) -> Double.compare(a.throughputOpsPerSec(), b.throughputOpsPerSec()))
                .ifPresent(best -> results.stream()
                        .filter(r -> r != best)
                        .forEach(r -> System.out.printf(Locale.ROOT, "%s is %.1fx faster than %s%n",
                                best.approach(), best.throughputOpsPerSec() / r.throughputOpsPerSec(),
                                r.approach())));
        System.out.println("Peak threads = platform (OS) threads only; virtual threads are not counted.");
    }

    private static SensorQuery randomQuery() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return new SensorQuery(DEVICES.get(random.nextInt(DEVICES.size())),
                TYPES[random.nextInt(TYPES.length)].name());
    }

    private static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static int intArg(String[] args, String name, int defaultValue) {
        String value = stringArg(args, name, null);
        if (value == null) {
            return defaultValue;
        }
        int parsed = Integer.parseInt(value);
        if (parsed <= 0) {
            throw new IllegalArgumentException("--" + name + " must be positive");
        }
        return parsed;
    }

    private static String stringArg(String[] args, String name, String defaultValue) {
        String prefix = "--" + name + "=";
        for (String arg : args) {
            if (arg.startsWith(prefix)) {
                return arg.substring(prefix.length());
            }
        }
        return defaultValue;
    }
}
