package cn.aimeeting.catalog;

import java.util.List;

public final class CatalogModels {
    private CatalogModels() {}
    public record Rubric(String id, String point, int weight, List<String> keywords) {}
    public record BankQuestion(String id, String tag, String difficulty, String title, String text, List<Rubric> rubric) {}
    public record Tag(String id, String label, List<String> keywords) {}
    public record Page<T>(List<T> items, long total, int page, int size) {}
    public static final List<Tag> TAGS = List.of(
            new Tag("java", "Java 基础", List.of("java","集合","hashmap","泛型","异常","反射","动态代理","stream","虚拟线程")),
            new Tag("concurrency", "并发编程", List.of("并发","多线程","线程池","锁","cas","juc","aqs","threadlocal","jmm")),
            new Tag("jvm", "JVM", List.of("jvm","垃圾回收","gc","内存","调优","g1","zgc","arthas","类加载")),
            new Tag("spring", "Spring", List.of("spring","事务","aop","ioc","mybatis","springboot","自动装配","循环依赖")),
            new Tag("mysql", "MySQL", List.of("mysql","sql","索引","数据库","慢查询","innodb","mvcc","分库分表","主从")),
            new Tag("redis", "Redis", List.of("redis","缓存","分布式锁","热点","持久化","哨兵","集群","大key")),
            new Tag("mq", "消息队列", List.of("mq","kafka","rocketmq","rabbitmq","消息队列","削峰","顺序消息","死信","积压")),
            new Tag("distributed", "分布式与微服务", List.of("分布式","微服务","nacos","rpc","dubbo","seata","限流","熔断","网关","雪花","秒杀")),
            new Tag("network", "网络与 Netty", List.of("tcp","http","https","tls","netty","epoll","网络","socket","grpc","linux","零拷贝")));
}
