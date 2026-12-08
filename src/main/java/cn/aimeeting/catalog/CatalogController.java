package cn.aimeeting.catalog;

import cn.aimeeting.AppProperties;
import cn.aimeeting.ai.InterviewAi;
import cn.aimeeting.interview.InterviewService;
import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class CatalogController {
    private final CatalogService catalog;
    private final InterviewService interviews;
    private final AppProperties properties;
    private final InterviewAi ai;
    public CatalogController(CatalogService catalog, InterviewService interviews, AppProperties properties, InterviewAi ai) {
        this.catalog = catalog; this.interviews = interviews; this.properties = properties; this.ai = ai;
    }
    @GetMapping("/health") Object health() { return Map.of("status", "UP"); }
    @GetMapping("/meta") Object meta() {
        return Map.of(
                "name", "AI Meeting",
                "version", "0.2.0",
                "aiMode", ai.mode(),
                "tags", CatalogModels.TAGS,
                "tagCounts", catalog.tagCounts(),
                "totalQuestions", catalog.all().size(),
                "dailyQuota", properties.dailyQuota(),
                "maxActiveSessions", properties.maxActiveSessions(),
                "timezone", properties.zone());
    }
    @GetMapping("/quota") Object quota(Principal principal) { return interviews.quota(principal.getName()); }
    @GetMapping("/questions") Object questions(@RequestParam(required=false) String tag, @RequestParam(required=false) String difficulty,
                                               @RequestParam(required=false) String q, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="18") int size) {
        return catalog.search(tag, difficulty, q, page, size);
    }
}
