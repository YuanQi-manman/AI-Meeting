package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;

import cn.aimeeting.catalog.CatalogModels.BankQuestion;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 只有题目、评分要点与回答进入评分器。参考分和解释只用于事后统计。 */
final class ScoringBenchmark {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final EvaluationGuard GUARD = new EvaluationGuard();

    record Sample(String questionId, String split, String kind, String answer, Map<String, Integer> expected, String reason) {
        String id() { return questionId + "/" + kind; }
        int target() { return expected.values().stream().mapToInt(Integer::intValue).sum(); }
    }
    record Example(Sample sample, QuestionContext question) {}
    record Result(String id, String split, String kind, int target, Map<String, Integer> expected,
                  int round, Integer score, Map<String, Integer> actual, int adjusted, String failure,
                  List<CriterionScore> modelCriteria, List<String> warnings) {}
    record Metrics(int attempts, int failures, Double mae, Double criterionMae,
                   int zeroTargets, int falseHigh, int strongTargets, int strongHigh,
                   int adjustedCriteria, int repeatedCases, Integer maxSpread) {}
    record Report(String mode, String model, int repeats, Metrics total,
                  Map<String, Metrics> bySplit, Map<String, Metrics> byKind, List<Result> results) {}

    static List<Example> load() throws IOException {
        var bank = Arrays.stream(read("/question-bank.json", BankQuestion[].class))
                .collect(Collectors.toMap(BankQuestion::id, Function.identity()));
        var ids = new HashSet<String>();
        var answers = new HashSet<String>();
        var splits = new HashMap<String, String>();
        var examples = new ArrayList<Example>();
        for (Sample s : read("/scoring-cases.json", Sample[].class)) {
            var q = Objects.requireNonNull(bank.get(s.questionId()), s.id());
            if (!ids.add(s.id()) || !answers.add(s.questionId() + "/" + s.answer().strip())
                    || s.answer().isBlank() || s.reason().isBlank() || s.kind().isBlank()
                    || !Set.of("regression", "audit").contains(s.split())
                    || !splits.computeIfAbsent(q.id(), ignored -> s.split()).equals(s.split())
                    || !s.expected().keySet().equals(q.rubric().stream().map(Rubric::id).collect(Collectors.toSet()))
                    || q.rubric().stream().anyMatch(r -> s.expected().get(r.id()) < 0 || s.expected().get(r.id()) > r.weight())) {
                throw new IllegalArgumentException("Invalid scoring sample " + s.id());
            }
            examples.add(new Example(s, new QuestionContext(q.id(), q.text(), q.tag(), q.rubric())));
        }
        return List.copyOf(examples);
    }

    private static <T> T read(String name, Class<T> type) throws IOException {
        try (var input = Objects.requireNonNull(ScoringBenchmark.class.getResourceAsStream(name), name)) {
            return JSON.readValue(input, type);
        }
    }

    static Report run(List<Example> examples, InterviewAi ai, String model, int repeats) {
        if (examples.isEmpty() || repeats < 1 || repeats > 5) throw new IllegalArgumentException("Empty selection or invalid repeats");
        var rows = new ArrayList<Result>();
        for (int round = 1; round <= repeats; round++) {
            for (var example : examples) {
                var s = example.sample();
                var q = example.question();
                try {
                    var draft = ai.evaluate(q, s.answer(), null);
                    var verified = GUARD.validate(q.rubric(), s.answer(), draft, ai.mode());
                    var points = new LinkedHashMap<String, Integer>();
                    int adjusted = 0;
                    for (var c : verified.criteria()) {
                        if (c.score() > 0 && (c.evidence().isBlank() || !s.answer().contains(c.evidence()))) {
                            throw new IllegalStateException("Invalid evidence");
                        }
                        points.put(c.rubricId(), c.score());
                        if (draft.criteria().stream().noneMatch(d -> d.rubricId().equals(c.rubricId()) && d.score() == c.score())) adjusted++;
                    }
                    rows.add(new Result(s.id(), s.split(), s.kind(), s.target(), s.expected(), round, verified.score(), points, adjusted, null,
                            draft.criteria(), verified.warnings()));
                } catch (RuntimeException e) {
                    // 失败既不当作零分也不切换模型。异常正文可能包含服务方信息。
                    rows.add(new Result(s.id(), s.split(), s.kind(), s.target(), s.expected(), round, null, Map.of(), 0, e.getClass().getSimpleName(),
                            List.of(), List.of()));
                }
            }
        }
        return new Report(ai.mode(), model, repeats, metrics(rows), groups(rows, Result::split), groups(rows, Result::kind), rows);
    }

    private static Map<String, Metrics> groups(List<Result> rows, Function<Result, String> key) {
        return rows.stream().collect(Collectors.groupingBy(key, TreeMap::new,
                Collectors.collectingAndThen(Collectors.toList(), ScoringBenchmark::metrics)));
    }

    static Metrics metrics(List<Result> rows) {
        int errors = 0, absolute = 0, points = 0, itemError = 0, zeros = 0, falseHigh = 0, strong = 0, high = 0, adjusted = 0;
        var ranges = new HashMap<String, IntSummaryStatistics>();
        for (var row : rows) {
            if (row.failure() != null) { errors++; continue; }
            absolute += Math.abs(row.score() - row.target());
            for (var item : row.expected().entrySet()) {
                points++;
                itemError += Math.abs(item.getValue() - row.actual().get(item.getKey()));
            }
            if (row.target() == 0) { zeros++; if (row.score() >= 80) falseHigh++; }
            if (row.target() >= 80) { strong++; if (row.score() >= 80) high++; }
            adjusted += row.adjusted();
            ranges.computeIfAbsent(row.id(), ignored -> new IntSummaryStatistics()).accept(row.score());
        }
        var spreads = ranges.values().stream().filter(s -> s.getCount() > 1).mapToInt(s -> s.getMax() - s.getMin()).summaryStatistics();
        return new Metrics(rows.size(), errors, mean(absolute, rows.size() - errors), mean(itemError, points),
                zeros, falseHigh, strong, high, adjusted, (int) spreads.getCount(), spreads.getCount() == 0 ? null : spreads.getMax());
    }

    private static Double mean(int sum, int n) {
        return n == 0 ? null : Math.round(100.0 * sum / n) / 100.0;
    }

    static void save(Report report) throws IOException {
        var output = Files.createDirectories(Path.of("target", "scoring")).resolve(report.mode() + ".json");
        JSON.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), report);
        System.out.println(output + " " + report.total());
    }
}
