package cn.aimeeting.catalog;

import static cn.aimeeting.catalog.CatalogModels.*;
import cn.aimeeting.common.ApiException;
import cn.aimeeting.common.Json;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService implements ApplicationRunner {
    private static final List<String> DIFFICULTIES = List.of("JUNIOR", "MID", "SENIOR");
    private final JdbcTemplate jdbc;
    private final Json json;
    private volatile List<BankQuestion> cached = List.of();
    public CatalogService(JdbcTemplate jdbc, Json json) { this.jdbc = jdbc; this.json = json; }
    @Override @Transactional public void run(ApplicationArguments args) throws Exception {
        var seeds = json.read(new String(new ClassPathResource("question-bank.json").getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), new TypeReference<List<BankQuestion>>() {});
        Set<String> existing = new HashSet<>(jdbc.queryForList("SELECT id FROM question_bank", String.class));
        List<BankQuestion> toInsert = new ArrayList<>();
        for (var q : seeds) {
            if (q.rubric().stream().mapToInt(Rubric::weight).sum() != 100 || q.rubric().stream().map(Rubric::id).distinct().count() != q.rubric().size())
                throw new IllegalStateException("Invalid rubric: " + q.id());
            if (!existing.contains(q.id())) toInsert.add(q);
        }
        if (!toInsert.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO question_bank(id,tag,difficulty,title,question_text,rubric_json) VALUES (?,?,?,?,?,?)",
                    toInsert, 50, (ps, q) -> {
                        ps.setString(1, q.id());
                        ps.setString(2, q.tag());
                        ps.setString(3, q.difficulty());
                        ps.setString(4, q.title());
                        ps.setString(5, q.text());
                        ps.setString(6, json.write(q.rubric()));
                    });
        }
        refreshCache();
    }
    public void refreshCache() {
        cached = List.copyOf(jdbc.query("SELECT * FROM question_bank ORDER BY id", (rs, n) ->
                new BankQuestion(rs.getString("id"), rs.getString("tag"), rs.getString("difficulty"),
                        rs.getString("title"), rs.getString("question_text"),
                        json.read(rs.getString("rubric_json"), new TypeReference<List<Rubric>>() {}))));
    }
    public List<BankQuestion> all() {
        List<BankQuestion> snapshot = cached;
        if (snapshot.isEmpty()) { refreshCache(); snapshot = cached; }
        return snapshot;
    }
    public Map<String, Long> tagCounts() {
        var counts = new LinkedHashMap<String, Long>();
        for (Tag t : TAGS) counts.put(t.id(), 0L);
        for (BankQuestion q : all()) counts.merge(q.tag(), 1L, Long::sum);
        return counts;
    }
    public Page<BankQuestion> search(String tag, String difficulty, String query, int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 50) throw ApiException.badRequest("分页参数超出范围");
        String keyword = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        var list = all().stream().filter(q -> tag == null || tag.isBlank() || q.tag().equals(tag))
                .filter(q -> difficulty == null || difficulty.isBlank() || q.difficulty().equals(difficulty))
                .filter(q -> keyword.isEmpty() || matchesKeyword(q, keyword)).toList();
        return new Page<>(list.stream().skip((long) page * size).limit(size).toList(), list.size(), page, size);
    }
    private boolean matchesKeyword(BankQuestion q, String keyword) {
        if ((q.title() + " " + q.text()).toLowerCase(Locale.ROOT).contains(keyword)) return true;
        return q.rubric().stream().anyMatch(r -> r.point().toLowerCase(Locale.ROOT).contains(keyword)
                || r.keywords().stream().anyMatch(k -> k.toLowerCase(Locale.ROOT).contains(keyword)));
    }
    public List<String> resolveTags(List<String> requested, String resume) {
        var tags = new LinkedHashSet<String>();
        if (requested != null) {
            for (String tag : requested) {
                if (TAGS.stream().noneMatch(t -> t.id().equals(tag))) throw ApiException.badRequest("不支持的技能标签");
                tags.add(tag);
            }
        }
        String text = resume == null ? "" : resume.toLowerCase(Locale.ROOT);
        TAGS.stream().filter(t -> t.keywords().stream().anyMatch(text::contains)).map(Tag::id).forEach(tags::add);
        if (tags.isEmpty()) throw ApiException.badRequest("请选择至少一个技能标签，或输入包含 Java 技能的简历文本");
        return List.copyOf(tags);
    }
    public List<BankQuestion> retrieve(List<String> tags, String difficulty, int count, String resume) {
        // 按标签轮转，先选同难度，再补相邻难度；不靠随机抽题掩盖检索过程。
        var ranked = new ArrayList<>(all().stream().filter(q -> tags.contains(q.tag())).toList());
        String lower = resume.toLowerCase(Locale.ROOT);
        int level = DIFFICULTIES.indexOf(difficulty);
        Comparator<BankQuestion> relevance = Comparator.comparingLong(q -> q.rubric().stream()
                .flatMap(r -> r.keywords().stream())
                .filter(keyword -> lower.contains(keyword.toLowerCase(Locale.ROOT))).count());
        ranked.sort(Comparator.<BankQuestion>comparingInt(q -> Math.abs(DIFFICULTIES.indexOf(q.difficulty()) - level))
                .thenComparing(relevance.reversed())
                .thenComparing(BankQuestion::id));
        List<BankQuestion> chosen = new ArrayList<>();
        for (int round = 0; chosen.size() < count; round++) {
            boolean added = false;
            for (String tag : tags) {
                var next = ranked.stream().filter(q -> q.tag().equals(tag) && !chosen.contains(q)).findFirst();
                if (next.isPresent() && chosen.size() < count) { chosen.add(next.get()); added = true; }
            }
            if (!added) break;
        }
        if (chosen.size() < count) throw ApiException.badRequest("当前标签的题目数量不足，请增加标签或减少题量");
        return chosen;
    }
}
