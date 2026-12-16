package cn.aimeeting.ai;

import static cn.aimeeting.ai.AiModels.*;
import static org.assertj.core.api.Assertions.*;
import cn.aimeeting.AppProperties;
import cn.aimeeting.catalog.CatalogModels.Rubric;
import cn.aimeeting.common.Json;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 真实调用 LangChain4j，但模型服务由本机 HTTP 桩替代，不消耗外部额度。 */
class LangChainInterviewAiTest {
    private final ObjectMapper mapper=new ObjectMapper();
    private final AtomicReference<String> answer=new AtomicReference<>();
    private final AtomicReference<String> lastUserMessage=new AtomicReference<>();
    private final AtomicReference<com.fasterxml.jackson.databind.JsonNode> lastFormat = new AtomicReference<>();
    private final AtomicInteger status=new AtomicInteger(200);
    private final AtomicInteger requests=new AtomicInteger();
    private HttpServer server;
    private LangChainInterviewAi ai;
    private final QuestionContext question=new QuestionContext("q1","请解释 volatile 的边界","concurrency",List.of(new Rubric("r1","可见性",100,List.of("可见性"))));
    @BeforeEach void start() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions",exchange->{
            requests.incrementAndGet();
            var request=mapper.readTree(exchange.getRequestBody().readAllBytes());
            lastFormat.set(request.path("response_format"));
            lastUserMessage.set(request.path("messages").path(1).path("content").asText());
            if(status.get()!=200){exchange.sendResponseHeaders(500,0);exchange.getResponseBody().write("{\"error\":{\"message\":\"unavailable\",\"type\":\"server_error\"}}".getBytes(StandardCharsets.UTF_8));exchange.close();return;}
            if(request.path("stream").asBoolean(false)){
                exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,0);
                String content=answer.get();
                for(int i=0;i<content.length();i+=4){
                    var delta=Map.of("id","stub","object","chat.completion.chunk","model","stub-model","choices",List.of(Map.of("index",0,"delta",Map.of("content",content.substring(i,Math.min(content.length(),i+4))))));
                    exchange.getResponseBody().write(("data: "+mapper.writeValueAsString(delta)+"\n\n").getBytes(StandardCharsets.UTF_8));exchange.getResponseBody().flush();
                }
                exchange.getResponseBody().write("data: {\"id\":\"stub\",\"object\":\"chat.completion.chunk\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
            }else{
                var response=Map.of("id","stub","object","chat.completion","model","stub-model","choices",List.of(Map.of("index",0,"message",Map.of("role","assistant","content",answer.get()),"finish_reason","stop")));
                byte[] data=mapper.writeValueAsBytes(response);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,data.length);exchange.getResponseBody().write(data);
            }
            exchange.close();
        });server.start();
        ai=new LangChainInterviewAi(new AppProperties.Ai("live","http://127.0.0.1:"+server.getAddress().getPort()+"/v1","stub-model","test-key",5,true),new Json(mapper));
    }
    private static Map<String,Object> decision(String level, int sentence) {
        return Map.of("comment", "依据", "level", level, "sentenceId", sentence);
    }
    @Test void rejectsInvalidResponsesWithoutAssigningMissingCriteriaZero() throws Exception {
        String item = mapper.writeValueAsString(decision("FULL",1));
        String duplicate = "{\"r1\":" + item + ",\"r1\":" + item + "}";
        for (String body : List.of("{}", "{\"r2\":{}}", duplicate, "{} {}", mapper.writeValueAsString(Map.of("r1",decision("BAD",1))))) {
            answer.set(body);
            assertThatThrownBy(() -> ai.evaluate(question,"回答")).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void supportsEndpointsWithoutNativeSchemaUsingTheSameScoringRules() throws Exception {
        var config = new AppProperties.Ai("live", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                "stub-model", "test-key", 5, false);
        var compatible = new LangChainInterviewAi(config, new Json(mapper));
        answer.set(mapper.writeValueAsString(Map.of("r1", decision("PARTIAL", 1))));
        assertThat(compatible.evaluate(question, "写入对后续读取可见。").criteria().getFirst().score()).isEqualTo(50);
        assertThat(lastFormat.get().isMissingNode()).isTrue();
    }
    @AfterEach void stop(){server.stop(0);}
    @Test void mapsQuestionPlanEvaluationAndReportIntoJavaRecords() throws Exception {
        answer.set(mapper.writeValueAsString(new QuestionPlan(List.of(new PersonalizedQuestion("q1","结合项目解释 volatile 的可见性和边界")))));
        assertThat(ai.prepare(List.of(question),"Java 项目").questions().getFirst().id()).isEqualTo("q1");
        answer.set(mapper.writeValueAsString(Map.of("r1", decision("FULL", 1))));
        assertThat(ai.evaluate(question,"volatile 保证可见性").criteria().getFirst().score()).isEqualTo(100);
        answer.set(mapper.writeValueAsString(new ReportNarrative("继续学习",List.of("表达清晰"),List.of("补充例子"),List.of(new StudyTask("并发","编写示例","HIGH")))));
        assertThat(ai.summarize("评分结果").studyPlan().getFirst().priority()).isEqualTo("HIGH");
    }
    @Test void streamsFollowUpTokensThroughTheActualAdapter(){
        answer.set("请给出一个需要 volatile 可见性的具体例子。");var tokens=new StringBuilder();
        String result=ai.followUp(question,"volatile 保证可见性",new Evaluation(50,"待补充",List.of(),List.of(),List.of(),List.of(),"live"),tokens::append);
        assertThat(result).isEqualTo(answer.get());assertThat(tokens.toString()).isEqualTo(answer.get());
    }
    @Test void exposesProviderErrorsInsteadOfFallingBack(){status.set(500);assertThatThrownBy(()->ai.evaluate(question,"回答")).isInstanceOf(RuntimeException.class);assertThat(requests.get()).isEqualTo(1);}
    @Test void benchmarkUsesTheLiveAdapterAndMeasuresOnlyVerifiedGrades() throws Exception {
        var example = ScoringBenchmark.load().stream()
                .filter(e -> e.sample().id().equals("concurrency-03/correct")).findFirst().orElseThrow();
        answer.set(mapper.writeValueAsString(Map.of("r1", decision("FULL", 1), "r2", decision("FULL", 99),
                "r3", decision("FULL", 0), "r4", decision("FULL", -1))));
        var report = ScoringBenchmark.run(List.of(example), ai, "stub", 2);
        assertThat(requests.get()).isEqualTo(2);
        assertThat(report.total().failures()).isZero();
        assertThat(report.total().adjustedCriteria()).isEqualTo(6);
        assertThat(report.total().mae()).isEqualTo(75.0);
        assertThat(report.total().maxSpread()).isZero();
        var format = lastFormat.get();
        assertThat(format.path("type").asText()).isEqualTo("json_schema");
        assertThat(format.at("/json_schema/schema/required").size()).isEqualTo(4);
        assertThat(format.at("/json_schema/schema/additionalProperties").asBoolean()).isFalse();
        var sent = mapper.readTree(lastUserMessage.get());
        assertThat(sent.path("sentences").get(0).path("text").asText()).isEqualTo("volatile 保证可见性，后续读取能看到已写入的值，并通过限制重排提供有序性。");
        assertThat(sent.has("question")).isTrue();
        assertThat(sent.size()).isEqualTo(2);
    }
    @Test void returnsOriginalSentenceWithNegationPunctuationAndOddPartialWeight() throws Exception {
        var q = new QuestionContext("s", "解释边界", "concurrency", List.of(new Rubric("r3","原子性",25,List.of("原子"))));
        String sentence = "count++ 是读改写，不能保证原子性，可使用 AtomicInteger 或同一把锁。";
        answer.set(mapper.writeValueAsString(Map.of("r3", decision("PARTIAL", 2))));
        var draft = ai.evaluate(q, "JDK 1.8 中也是如此。\r\n" + sentence);
        assertThat(draft.criteria().getFirst()).isEqualTo(new CriterionScore("r3", 13, sentence, "依据"));
    }
    @Test void mapsProjectSourcePathAndTrimsOversizedProjectContext() throws Exception {
        var project = new cn.aimeeting.project.ProjectModels.ProjectContext("demo", "# Demo", List.of(
                new cn.aimeeting.project.ProjectModels.ProjectFile("docs/notes.txt", "a".repeat(20_000)),
                new cn.aimeeting.project.ProjectModels.ProjectFile("src/App.java", "class App {}" + "b".repeat(15_000)),
                new cn.aimeeting.project.ProjectModels.ProjectFile("README.md", "# Readme")));
        var trimmed = LangChainInterviewAi.trimProject(project);
        assertThat(trimmed.files().getFirst().path()).isEqualTo("README.md");
        assertThat(trimmed.files().stream().mapToInt(f -> f.content().length()).sum()).isLessThanOrEqualTo(28_100);
        answer.set(mapper.writeValueAsString(new QuestionPlan(List.of(new PersonalizedQuestion("q1", "结合 src/App.java 解释 volatile", "src/App.java")))));
        var plan = ai.prepare(List.of(question), "Java", project);
        assertThat(plan.questions().getFirst().sourcePath()).isEqualTo("src/App.java");
    }
}
