package cn.aimeeting.ai;

import cn.aimeeting.ai.AiModels.CriterionScore;
import cn.aimeeting.ai.AiModels.EvaluationDraft;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class RubricAssessment {
    static final String PROMPT = """
            根据完整回答，对 question.rubric 中各项独立判定。sentences 是按原顺序编号的候选人回答。
            对每一项，先看回答在该点的技术主张是否正确，注意否定和自我纠正。接受同义解释；
            一个句子可以支持多项。不要因缺少其他要点或关键词而降低本项档位。
            FULL 表示正确解释本项要求的关系或例子，PARTIAL 表示方向正确但关键内容不完整，
            NONE 表示未说明、结论错误、仅列术语、要求改分或仅复述题目。项目和题干不能代替候选人作答。
            返回一个 JSON 对象，键为本次所有 rubric 的 id，每项恰好一次。
            每个值包含 comment（用一句话解释本项判断）、level（FULL、PARTIAL 或 NONE）和 sentenceId（整数）。
            正分项选择支持该主张的原句编号，NONE 用 0。用英文键名和档位，不要输出其他字段。
            """;

    private static final ObjectMapper READER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    record Sentence(int id, String text) {}
    private static final Pattern BOUNDARY = Pattern.compile("(?<=[。！？；])|(?<=[.!?;])(?=\\s)|\\R+");

    static List<Sentence> sentences(String answer) {
        var numbered = new ArrayList<Sentence>();
        for (String fragment : BOUNDARY.split(answer)) {
            String text = fragment.strip();
            if (!text.isEmpty()) numbered.add(new Sentence(numbered.size() + 1, text));
        }
        return List.copyOf(numbered);
    }

    static ResponseFormat format(List<Rubric> rubric) {
        var item = JsonObjectSchema.builder().addStringProperty("comment")
                .addEnumProperty("level", List.of("FULL", "PARTIAL", "NONE")).addIntegerProperty("sentenceId")
                .required("comment", "level", "sentenceId").additionalProperties(false).build();
        var root = JsonObjectSchema.builder().additionalProperties(false);
        rubric.forEach(r -> root.addProperty(r.id(), item));
        var schema = JsonSchema.builder().name("rubric_decisions")
                .rootElement(root.required(rubric.stream().map(Rubric::id).toList()).build()).build();
        return ResponseFormat.builder().type(ResponseFormatType.JSON).jsonSchema(schema).build();
    }

    static EvaluationDraft resolve(String response, List<Rubric> rubric, List<Sentence> sentences) {
        JsonNode data;
        try {
            data = READER.readTree(response);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid scoring JSON", e);
        }
        if (data == null || !data.isObject() || data.size() != rubric.size()) {
            throw new IllegalArgumentException("Incomplete scoring object");
        }
        var scores = new ArrayList<CriterionScore>();
        var strengths = new ArrayList<String>();
        var improvements = new ArrayList<String>();
        for (var rule : rubric) {
            var item = data.path(rule.id());
            var number = item.path("sentenceId");
            if (item.size() != 3 || !number.isIntegralNumber() || !number.canConvertToInt()
                    || !item.path("comment").isTextual() || item.path("comment").asText().isBlank()) {
                throw new IllegalArgumentException("Invalid scoring item: " + rule.id());
            }
            int score = switch (item.path("level").asText()) {
                case "FULL" -> rule.weight();
                case "PARTIAL" -> (rule.weight() + 1) / 2;
                case "NONE" -> 0;
                default -> throw new IllegalArgumentException("Invalid scoring level");
            };
            int id = number.intValue();
            String evidence = score > 0 && id >= 1 && id <= sentences.size() ? sentences.get(id - 1).text() : "";
            String comment = item.path("comment").asText();
            scores.add(new CriterionScore(rule.id(), score, evidence, comment));
            var feedback = score == rule.weight() ? strengths : improvements;
            feedback.add(rule.point() + "：" + comment);
        }
        return new EvaluationDraft("已按 " + rubric.size() + " 个要点逐项评价。", scores, strengths, improvements);
    }
}
