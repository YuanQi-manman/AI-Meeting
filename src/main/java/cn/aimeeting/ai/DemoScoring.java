package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;

import cn.aimeeting.catalog.CatalogModels.Rubric;
import java.util.*;
import java.util.regex.Pattern;

/** 离线演示使用可解释的句内线索。没有足够依据时保留部分分或提示复核。 */
final class DemoScoring {
    // 一组中出现多个同义词只算一次。补充常见表述，不要求逐字命中 API 名称。
    private static final Map<String, List<String>> ALIASES = Map.ofEntries(
            Map.entry("相等", List.of("判等", "等价")), Map.entry("相同", List.of("一样", "一致")),
            Map.entry("hashcode", List.of("散列值", "哈希值")), Map.entry("哈希", List.of("散列")),
            Map.entry("修改", List.of("改动", "改掉", "改变")), Map.entry("可变", List.of("参与散列的字段", "参与哈希的字段")),
            Map.entry("hashset", List.of("集合去重", "集合判重", "判重")),
            Map.entry("最左", List.of("首列", "第一列")), Map.entry("前缀", List.of("连续匹配", "连续命中")),
            Map.entry("explain", List.of("执行计划")), Map.entry("key", List.of("选用索引", "使用的索引")),
            Map.entry("回表", List.of("查主表", "访问主表")), Map.entry("覆盖", List.of("都在索引", "包含所有查询列")),
            Map.entry("排序", List.of("顺序扫描", "有序扫描")), Map.entry("读取", List.of("读到", "读操作")),
            Map.entry("穿透", List.of("不存在的记录", "不存在的键")), Map.entry("击穿", List.of("热门键失效", "热点击穿")),
            Map.entry("雪崩", List.of("集中到期", "集中过期")), Map.entry("随机", List.of("抖动", "错开")),
            Map.entry("限流", List.of("限制请求速率", "限制流量")), Map.entry("降级", List.of("返回默认", "返回空列表")),
            Map.entry("超时", List.of("截止时间", "时间预算")), Map.entry("上下文切换", List.of("切换成本")),
            Map.entry("信号量", List.of("许可数", "semaphore")), Map.entry("熔断", List.of("拒绝下游", "断路器")),
            Map.entry("半开", List.of("少量放行", "探测请求")), Map.entry("默认值", List.of("空列表", "默认结果")),
            Map.entry("冲突", List.of("争用")), Map.entry("无边界", List.of("无消息边界", "没有消息边界", "没有应用消息边界")),
            Map.entry("复制", List.of("拷贝", "副本")), Map.entry("防御性", List.of("深拷贝", "单独拷贝")),
            Map.entry("final", List.of("禁止继承", "不可重新赋值")), Map.entry("setter", List.of("修改方法", "修改入口")),
            Map.entry("不可变", List.of("只读", "不可修改")), Map.entry("安全发布", List.of("安全地发布", "构造完成后发布")),
            Map.entry("持久化", List.of("落库", "写入数据库", "保存到数据库")), Map.entry("租约", List.of("到期时间", "有效期")),
            Map.entry("重试", List.of("重新执行", "再次尝试", "再次执行")), Map.entry("事务", List.of("原子提交", "一起提交")),
            Map.entry("幂等", List.of("防止重复", "防重", "唯一写入")), Map.entry("恢复", List.of("重新领取", "重新调度"))
    );
    private static final Pattern ABSOLUTE = Pattern.compile(
            "永远|永久|绝对|一律|完全不|从不|无条件|一定|天然|无限|肯定|必然|永不|毫无|无关|只能|无须|无需|任何.{0,10}都|所有.{0,10}都");
    private static final Pattern NOT_VISIBLE = Pattern.compile("(?:不|未|无法|没有)(?:能|会)?(?:保证|提供|具备|具有|支持)?(?:写入)?可见性");
    private static final Pattern NOT_ORDERED = Pattern.compile("(?:不|无法|不能)(?:(?:限制|禁止|阻止)(?:指令)?重排|保证有序|提供有序)");
    private static final Pattern CLAUSE = Pattern.compile("[，,：:]");
    private static final Pattern ATOMIC_CLAIM = Pattern.compile("(?:保证|确保|具备|具有|是)[^不没无非]{0,18}原子");
    private static final Pattern NEGATED_OR_ALTERNATIVE = Pattern.compile("不|无法|没有|并非|难以|锁|atomicinteger|cas");
    private static final Pattern DISMISSED_FIX = Pattern.compile("(?:不需要|无需|不能用).{0,20}(?:atomicinteger|锁)");
    private static final Pattern MISSING_RELATION = Pattern.compile("毫无关系|没(?:有)?作用|毫无作用|没有影响|完全无关");

    private DemoScoring() {}

    static EvaluationDraft evaluate(QuestionContext question, String answer) {
        var evidence = new AnswerEvidence(question.rubric(), answer);
        var scores = new ArrayList<CriterionScore>();
        var strengths = new ArrayList<String>();
        var improvements = new ArrayList<String>();
        for (var r : question.rubric()) {
            var best = new CriterionScore(r.id(), 0, "", "未找到可支持该项的解释，请用完整句说明原理或举例");
            for (var statement : evidence.statements()) {
                var lower = statement.toLowerCase(Locale.ROOT);
                long hits = r.keywords().stream().filter(k -> matches(lower, k)).count();
                if (hits == 0 || contradicts(r, lower)) continue;
                boolean uncertain = ABSOLUTE.matcher(statement).find() || MISSING_RELATION.matcher(statement).find();
                // 长词表中一两个词只能得到相应的覆盖分。命中至少四分之三时允许省去一种同类表述。
                double coverage = (double) hits / r.keywords().size();
                double fraction = coverage >= 0.75 ? 1.0 : coverage;
                if (uncertain) fraction = Math.min(fraction, 0.5);
                int score = (int) Math.round(r.weight() * fraction);
                if (score > best.score()) {
                    String reason = uncertain ? "包含绝对化表述，请补充适用条件并复核" : "本句匹配到 " + hits + " 组相关表述，请结合原文复核";
                    best = new CriterionScore(r.id(), score, statement, reason);
                }
            }
            scores.add(best);
            if (best.score() == r.weight()) strengths.add("已提及「" + r.point() + "」的相关表述");
            else improvements.add("补充「" + r.point() + "」的机制、边界和具体例子");
        }
        return new EvaluationDraft("已按句核对 " + scores.size() + " 个要点。演示分数只反映规则匹配，请复核技术结论。", scores, strengths, improvements);
    }

    private static boolean matches(String text, String keyword) {
        if (keyword.isBlank()) return false;
        String key = keyword.toLowerCase(Locale.ROOT);
        if (ALIASES.getOrDefault(key, List.of()).stream().anyMatch(text::contains)) return true;
        for (int start = text.indexOf(key); start >= 0; start = text.indexOf(key, start + 1)) {
            int end = start + key.length();
            if ((start == 0 || !asciiWord(text.charAt(start - 1)) || !asciiWord(key.charAt(0)))
                    && (end == text.length() || !asciiWord(text.charAt(end)) || !asciiWord(key.charAt(key.length() - 1)))) return true;
        }
        return false;
    }

    private static boolean asciiWord(char c) { return c < 128 && Character.isLetterOrDigit(c); }

    private static boolean contradicts(Rubric r, String sentence) {
        // 对 volatile 的常见反向结论做局部检查。不能按“不”统一扣分，否定原子性恰好是正确的。
        return switch (r.point()) {
            case "可见性" -> NOT_VISIBLE.matcher(sentence).find();
            case "有序性" -> NOT_ORDERED.matcher(sentence).find();
            case "复合操作原子性" -> CLAUSE.splitAsStream(sentence).anyMatch(part ->
                    ATOMIC_CLAIM.matcher(part).find() && !NEGATED_OR_ALTERNATIVE.matcher(part).find());
            case "正确替代方案" -> DISMISSED_FIX.matcher(sentence).find();
            default -> false;
        };
    }
}
