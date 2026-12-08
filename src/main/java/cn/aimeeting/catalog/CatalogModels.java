package cn.aimeeting.catalog;

import java.util.List;

public final class CatalogModels {
    private CatalogModels() {}
    public record Rubric(String id, String point, int weight, List<String> keywords) {}
    public record BankQuestion(String id, String tag, String difficulty, String title, String text, List<Rubric> rubric) {}
    public record Tag(String id, String label, List<String> keywords) {}
    public record Page<T>(List<T> items, long total, int page, int size) {}
    public static final List<Tag> TAGS = List.of(
            new Tag("java", "Java 基础", List.of("java","集合","hashmap","泛型","异常")),
            new Tag("concurrency", "并发编程", List.of("并发","多线程","线程池","锁","cas","juc")),
            new Tag("jvm", "JVM", List.of("jvm","垃圾回收","gc","内存","调优")),
            new Tag("spring", "Spring", List.of("spring","事务","aop","ioc","mybatis")),
            new Tag("mysql", "MySQL", List.of("mysql","sql","索引","数据库","慢查询")),
            new Tag("redis", "Redis", List.of("redis","缓存","分布式锁","热点")));
}
