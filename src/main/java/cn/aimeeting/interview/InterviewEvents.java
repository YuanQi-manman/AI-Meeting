package cn.aimeeting.interview;

import cn.aimeeting.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class InterviewEvents {
    private final InterviewStore store;
    private final InterviewEventBus eventBus;
    private final Semaphore total = new Semaphore(100);
    private final Map<String, Integer> perUser = new ConcurrentHashMap<>();
    private final ExecutorService readers = Executors.newVirtualThreadPerTaskExecutor();
    public InterviewEvents(InterviewStore store, InterviewEventBus eventBus) {
        this.store = store; this.eventBus = eventBus;
    }
    public SseEmitter subscribe(String userId, String id, long after) {
        var initialStatus = store.owned(id, userId, false).status();
        if (after < 0) throw ApiException.badRequest("事件编号不能为负数");
        synchronized (perUser) {
            if (perUser.getOrDefault(userId, 0) >= 3 || !total.tryAcquire())
                throw new ApiException(429, "STREAM_LIMIT", "实时连接过多，请关闭其他面试页面");
            perUser.merge(userId, 1, Integer::sum);
        }
        var emitter = new SseEmitter(120_000L);
        var released = new AtomicBoolean();
        Runnable release = () -> {
            if (released.compareAndSet(false, true)) {
                synchronized (perUser) { perUser.computeIfPresent(userId, (k, n) -> n <= 1 ? null : n - 1); }
                total.release();
            }
        };
        emitter.onCompletion(release); emitter.onTimeout(release); emitter.onError(ex -> release.run());
        readers.execute(() -> {
            long cursor = after;
            long start = System.nanoTime();
            long lastHeartbeat = start;
            boolean finished = terminal(initialStatus.name());
            try (var subscription = eventBus.subscribe(id)) {
                emitter.send(SseEmitter.event().name("connected").data(Map.of("connected", true), MediaType.APPLICATION_JSON));
                while (!released.get() && System.nanoTime() - start < 110_000_000_000L) {
                    var batch = store.events(id, cursor);
                    for (var event : batch) {
                        emitter.send(SseEmitter.event().id(Long.toString(event.id())).name(event.type()).data(event.data(), MediaType.APPLICATION_JSON));
                        cursor = event.id();
                        if ("state".equals(event.type()) && terminal(
                                store.json().read(event.data(), JsonNode.class).path("status").asText())) {
                            finished = true;
                        }
                    }
                    if (!batch.isEmpty()) continue;
                    // 回放完终态前的事件后主动结束，避免已结束的面试占用连接配额。
                    if (finished) break;
                    long now = System.nanoTime();
                    if (now - lastHeartbeat > 15_000_000_000L) {
                        emitter.send(SseEmitter.event().comment("heartbeat"));
                        lastHeartbeat = now;
                    }
                    subscription.await(5_000L);
                }
                emitter.complete();
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); emitter.complete(); }
            catch (Exception e) { emitter.complete(); }
            finally { release.run(); }
        });
        return emitter;
    }
    private boolean terminal(String status) { return "COMPLETED".equals(status) || "CANCELLED".equals(status); }
    @PreDestroy void close() { readers.shutdownNow(); }
}
