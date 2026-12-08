package cn.aimeeting.interview;

import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 基于 sessionId 的轻量内存事件通知总线，减少 SSE 轮询数据库频次并降低推送延迟。 */
@Component
public class InterviewEventBus {
    private final ConcurrentHashMap<String, Set<BlockingQueue<Boolean>>> listeners = new ConcurrentHashMap<>();

    public Subscription subscribe(String sessionId) {
        BlockingQueue<Boolean> queue = new LinkedBlockingQueue<>(1);
        listeners.computeIfAbsent(sessionId, ignored -> ConcurrentHashMap.newKeySet()).add(queue);
        return new Subscription(sessionId, queue);
    }

    public void publish(String sessionId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { signal(sessionId); }
            });
        } else {
            signal(sessionId);
        }
    }

    private void signal(String sessionId) {
        Set<BlockingQueue<Boolean>> queues = listeners.get(sessionId);
        if (queues == null) return;
        for (BlockingQueue<Boolean> q : queues) q.offer(Boolean.TRUE);
    }

    public final class Subscription implements AutoCloseable {
        private final String sessionId;
        private final BlockingQueue<Boolean> queue;

        private Subscription(String sessionId, BlockingQueue<Boolean> queue) {
            this.sessionId = sessionId;
            this.queue = queue;
        }

        public void await(long timeoutMs) throws InterruptedException {
            queue.poll(timeoutMs, TimeUnit.MILLISECONDS);
        }

        @Override public void close() {
            listeners.computeIfPresent(sessionId, (key, set) -> {
                set.remove(queue);
                return set.isEmpty() ? null : set;
            });
        }
    }
}
