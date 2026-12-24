package vip.changpeng.myi18n.trigger.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.cases.runtime.ISnapshotCase;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 快照轮询：首次立即同步，之后按固定间隔 + 随机抖动检查版本指针。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SnapshotPollJob {

    private final ISnapshotCase snapshotCase;

    @Value("${wrench.i18n.sidecar.poll.enabled:true}")
    private boolean enabled;
    @Value("${wrench.i18n.sidecar.poll.jitter-ms:3000}")
    private long jitterMs;

    private final AtomicBoolean firstRun = new AtomicBoolean(true);

    @Scheduled(initialDelay = 0, fixedDelayString = "${wrench.i18n.sidecar.poll.interval-ms:10000}")
    public void poll() {
        if (!enabled) {
            return;
        }
        if (!firstRun.getAndSet(false) && jitterMs > 0) {
            try {
                Thread.sleep(ThreadLocalRandom.current().nextLong(jitterMs + 1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        snapshotCase.refresh();
    }
}
