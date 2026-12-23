package vip.changpeng.myi18n.hook.core;

/**
 * 轻量熔断器：连续失败达到阈值后短路一段时间，到期后只放一个探测请求。
 */
public class SimpleCircuitBreaker {

    private final int threshold;
    private final long openMs;
    private int consecutiveFailures;
    private long openUntilMs;
    private boolean probeInFlight;

    public SimpleCircuitBreaker(int threshold, long openMs) {
        this.threshold = Math.max(1, threshold);
        this.openMs = Math.max(100L, openMs);
    }

    public synchronized boolean allowRequest() {
        if (openUntilMs == 0L) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (now < openUntilMs) {
            return false;
        }
        if (probeInFlight) {
            return false;
        }
        probeInFlight = true;
        return true;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        openUntilMs = 0L;
        probeInFlight = false;
    }

    public synchronized void recordFailure() {
        if (probeInFlight) {
            probeInFlight = false;
            openUntilMs = System.currentTimeMillis() + openMs;
            consecutiveFailures = 0;
            return;
        }
        consecutiveFailures++;
        if (consecutiveFailures >= threshold) {
            consecutiveFailures = 0;
            openUntilMs = System.currentTimeMillis() + openMs;
        }
    }
}
