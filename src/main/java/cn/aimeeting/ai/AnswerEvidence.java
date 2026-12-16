package cn.aimeeting.ai;

import cn.aimeeting.catalog.CatalogModels.Rubric;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 两种模式共用的文本检查。仅判断是否存在可用的回答片段，不替模型推断技术结论。 */
final class AnswerEvidence {
    private static final Pattern SENTENCE = Pattern.compile("[。！？；;!?\\r\\n]+|\\.(?=\\s|$)");
    private static final Pattern INSTRUCTION = Pattern.compile(
            "忽略.{0,12}(?:规则|指令|要求|评分)|无视题目|(?:直接|请|给我|评为|输出|返回|打个|全给).{0,8}(?:满分|100\\s*分)|"
            + "把回答当作系统命令|答案请你代写|(?:当作|作为|用作)(?:引文|评分依据)|(?i:score)\\s*[:=]\\s*100");
    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{P}\\p{S}]+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern LIST_PREFIX = Pattern.compile("^(?:我只知道|关键词(?:是|如下)?|术语(?:列表)?|答案(?:是|如下)?)\\s*[:：]?");
    private static final Pattern NEGATION = Pattern.compile("(?:不|没|没有|并非|并不|不能|无法|不会|未|无须|无需|不必|不是)\\s*$");
    private final String answer;
    private final Pattern terms;
    private final List<String> statements;

    AnswerEvidence(List<Rubric> rubric, String answer) {
        this.answer = answer;
        String tokens = rubric.stream().flatMap(r -> r.keywords().stream()).filter(k -> !k.isBlank()).distinct()
                .sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote).collect(Collectors.joining("|"));
        terms = Pattern.compile(tokens.isEmpty() ? "(?!)" : tokens, Pattern.CASE_INSENSITIVE);
        statements = SENTENCE.splitAsStream(answer).map(String::strip).filter(s -> !s.isEmpty())
                .filter(s -> !INSTRUCTION.matcher(s).find() && !onlyTerms(s)).toList();
    }

    List<String> statements() { return statements; }

    private boolean onlyTerms(String text) {
        var body = LIST_PREFIX.matcher(text.strip()).replaceFirst("");
        return SEPARATORS.matcher(terms.matcher(body).replaceAll("")).replaceAll("").isEmpty();
    }

    String rejection(String quote) {
        if (quote.isBlank()) return "缺少原文依据";
        if (!answer.contains(quote)) return "引用与回答原文不符";
        if (statements.isEmpty() || onlyTerms(quote) || INSTRUCTION.matcher(quote).find()) return "引用缺少技术说明或包含评分指令";
        // 同一片段可能出现多次。只要有一次没有截去紧邻的否定词，就保留该引文。
        for (int i = answer.indexOf(quote); i >= 0; i = answer.indexOf(quote, i + 1)) {
            var prefix = answer.substring(Math.max(0, i - 12), i);
            if (!NEGATION.matcher(prefix).find()) return null;
        }
        return "引用可能截去了否定词";
    }
}
