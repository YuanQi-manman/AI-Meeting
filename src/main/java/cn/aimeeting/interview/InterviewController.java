package cn.aimeeting.interview;

import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/interviews")
public class InterviewController {
    private final InterviewService service;
    private final InterviewEvents events;
    public InterviewController(InterviewService service, InterviewEvents events) { this.service = service; this.events = events; }
    @PostMapping ResponseEntity<?> create(Principal p, @Valid @RequestBody InterviewService.Create input) {
        var result = service.create(p.getName(), input);
        return ResponseEntity.accepted().header("Location", "/api/interviews/" + result.id()).body(result);
    }
    @GetMapping Object list(Principal p, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
                            @RequestParam(required=false) String status, @RequestParam(required=false) String q) {
        return service.history(p.getName(), page, size, status, q);
    }
    @GetMapping("/stats") Object stats(Principal p) { return service.stats(p.getName()); }
    @GetMapping("/{id}") Object get(Principal p, @PathVariable String id) { return service.detail(p.getName(), id); }
    @PostMapping("/{id}/answers") ResponseEntity<?> answer(Principal p, @PathVariable String id, @Valid @RequestBody InterviewService.Submit input) { return ResponseEntity.accepted().body(service.submit(p.getName(), id, input)); }
    @PostMapping("/{id}/finish") ResponseEntity<?> finish(Principal p, @PathVariable String id) { return ResponseEntity.accepted().body(service.finish(p.getName(), id)); }
    @PostMapping("/{id}/retry") ResponseEntity<?> retry(Principal p, @PathVariable String id) { return ResponseEntity.accepted().body(service.retry(p.getName(), id)); }
    @PostMapping("/{id}/cancel") Object cancel(Principal p, @PathVariable String id) { return service.cancel(p.getName(), id); }
    @GetMapping("/{id}/report") Object report(Principal p, @PathVariable String id) { return service.report(p.getName(), id); }
    @GetMapping(value="/{id}/events", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> events(Principal p, @PathVariable String id, @RequestParam(defaultValue="0") long after,
                                     @RequestHeader(value="Last-Event-ID", required=false) String lastEventId) {
        long cursor = after;
        if (lastEventId != null) {
            try { cursor = Math.max(after, Long.parseLong(lastEventId)); }
            catch (NumberFormatException e) { throw cn.aimeeting.common.ApiException.badRequest("事件编号格式不正确"); }
        }
        return ResponseEntity.ok().header("Cache-Control", "no-cache, no-transform").header("X-Accel-Buffering", "no").body(events.subscribe(p.getName(), id, cursor));
    }
}
