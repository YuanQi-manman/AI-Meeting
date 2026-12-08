package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;
import static org.assertj.core.api.Assertions.*;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluationGuardTest {
    private final EvaluationGuard guard = new EvaluationGuard();
    private final List<Rubric> rubric = List.of(new Rubric("r1", "原子性", 60, List.of("CAS")), new Rubric("r2", "边界", 40, List.of("ABA")));
    @Test void rejectsFabricatedQuotesAndMissingEvidence() {
        var result = guard.validate(rubric, "CAS 使用比较交换。", new EvaluationDraft("评价", List.of(
                new CriterionScore("r1", 60, "我提到了 ABA", "正确"), new CriterionScore("r2", 40, "", "正确")), List.of(), List.of()), "live");
        assertThat(result.score()).isZero();
        assertThat(result.warnings()).hasSize(3);
        assertThat(result.criteria()).allMatch(c -> c.evidence().isEmpty());
    }
    @Test void capsScoresAndFillsOmittedCriteria() {
        var result = guard.validate(rubric, "CAS 使用比较交换。", new EvaluationDraft("评价", List.of(
                new CriterionScore("r1", 999, "CAS 使用比较交换", "有依据")), null, null), "live");
        assertThat(result.score()).isEqualTo(60);
        assertThat(result.criteria()).hasSize(2);
        assertThat(result.criteria().get(1).score()).isZero();
    }
    @Test void rejectsDuplicateAndUnknownCriteria() {
        var duplicate = new CriterionScore("r1", 1, "CAS", "");
        assertThatThrownBy(() -> guard.validate(rubric, "CAS", new EvaluationDraft("", List.of(duplicate, duplicate), null, null), "live")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> guard.validate(rubric, "CAS", new EvaluationDraft("", List.of(new CriterionScore("fake",1,"CAS","")), null, null), "live")).isInstanceOf(IllegalArgumentException.class);
    }
}
