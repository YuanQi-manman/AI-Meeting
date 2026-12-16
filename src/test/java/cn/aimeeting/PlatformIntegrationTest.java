package cn.aimeeting;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import cn.aimeeting.interview.InterviewJobRunner;
import cn.aimeeting.ai.InterviewAi;
import cn.aimeeting.catalog.CatalogService;
import cn.aimeeting.catalog.CatalogModels.BankQuestion;
import cn.aimeeting.interview.InterviewService;
import cn.aimeeting.interview.InterviewModels.*;
import cn.aimeeting.project.ProjectService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.time.OffsetDateTime;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import cn.aimeeting.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PlatformIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired InterviewJobRunner runner;
    @Autowired InterviewService service;
    @Autowired CatalogService catalog;
    @MockitoSpyBean InterviewAi ai;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProjectService projects;
    record Account(MockHttpSession session, String id, String username) {}
    Account register() throws Exception {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0,15);
        var result = mvc.perform(post("/api/auth/register").with(csrf()).session(new MockHttpSession()).contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("username", username, "displayName", "测试同学", "password", "TestPass123!")))).andExpect(status().isOk()).andReturn();
        return new Account((MockHttpSession) result.getRequest().getSession(false), mapper.readTree(result.getResponse().getContentAsString()).path("id").asText(), username);
    }
    byte[] zip(Map<String,String> files) throws Exception {
        var bytes=new ByteArrayOutputStream();
        try(var out=new ZipOutputStream(bytes,StandardCharsets.UTF_8)) {
            for(var entry:files.entrySet()) { out.putNextEntry(new ZipEntry(entry.getKey()));out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));out.closeEntry(); }
        }
        return bytes.toByteArray();
    }
    JsonNode create(Account a, boolean followUps) throws Exception {
        var response = mvc.perform(post("/api/interviews").session(a.session).with(csrf()).contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("tags", List.of("java", "spring"), "difficulty", "MID", "questionCount", 3, "followUps", followUps))))
                .andExpect(status().isAccepted()).andReturn().getResponse();
        return mapper.readTree(response.getContentAsString());
    }
    Detail settle(Account a, String id) throws Exception {
        for (int i = 0; i < 150; i++) {
            runner.poll();
            var detail = service.detail(a.id, id);
            if (!Set.of(Status.PREPARING, Status.EVALUATING, Status.REPORT_PENDING).contains(detail.status())) return detail;
            Thread.sleep(20);
        }
        throw new AssertionError("Job did not complete");
    }
    @Test void authenticationCsrfAndPasswordStorage() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk());
        mvc.perform(get("/api/interviews")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/register").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        var a = register();
        mvc.perform(get("/api/auth/me").session(a.session)).andExpect(status().isOk()).andExpect(jsonPath("$.username").value(a.username));
        var hash = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id=?", String.class, a.id);
        assertThat(hash).startsWith("$2a$").doesNotContain("TestPass");
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("username", a.username, "password", "wrong123")))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json").content(mapper.writeValueAsString(Map.of("username", a.username, "password", "TestPass123!")))).andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").session(a.session).with(csrf())).andExpect(status().isNoContent());
    }
    @Test void projectZipImportFiltersSensitiveContentAndEnforcesOwnership() throws Exception {
        var a=register();var other=register();
        var archive=zip(new LinkedHashMap<>(Map.of(
                "demo/src/main/java/App.java", "class App { String apiKey = \\\"sk-example-secret\\\"; String password = \\\"hunter2\\\"; }",
                "demo/README.md", "# Demo project",
                "demo/target/classes/Generated.java", "class Generated {}",
                "demo/.env", "API_KEY=hidden-value",
                "demo/image.png", "not really a png")));
        var uploaded=new MockMultipartFile("file","demo.zip","application/zip",archive);
        var project=projects.importZip(a.id,"Demo",uploaded);
        assertThat(project.name()).isEqualTo("Demo");
        assertThat(project.fileCount()).isEqualTo(2);
        var context=projects.ownedContext(a.id,project.id());
        assertThat(context.files()).extracting(f->f.path()).containsExactly("demo/README.md","demo/src/main/java/App.java");
        assertThat(context.files().get(1).content()).contains("[REDACTED]").doesNotContain("sk-example-secret","hunter2");
        assertThatThrownBy(()->projects.ownedContext(other.id,project.id())).isInstanceOf(ApiException.class);
        mvc.perform(get("/api/projects").session(a.session)).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(project.id()));
        mvc.perform(delete("/api/projects/"+project.id()).session(other.session).with(csrf())).andExpect(status().isNotFound());
        projects.delete(a.id,project.id());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM imported_project_file WHERE project_id=?",Integer.class,project.id())).isZero();
    }
    @Test void projectZipRejectsTraversalAndNonZip() throws Exception {
        var a=register();
        var traversal=new MockMultipartFile("file","evil.zip","application/zip",zip(Map.of("../outside.java","class Outside {}")));
        assertThatThrownBy(()->projects.importZip(a.id,null,traversal)).isInstanceOf(ApiException.class).hasMessageContaining("路径");
        var invalid=new MockMultipartFile("file","broken.zip","application/zip","not a zip".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(()->projects.importZip(a.id,null,invalid)).isInstanceOf(ApiException.class);
        mvc.perform(post("/api/projects").session(a.session).with(csrf()).contentType("multipart/form-data")).andExpect(status().isBadRequest());
    }
    @Test void interviewStoresProjectSnapshotAfterProjectDeletion() throws Exception {
        var a=register();
        var project=projects.importZip(a.id,"Snapshot",new MockMultipartFile("file","snapshot.zip","application/zip",
                zip(Map.of("src/Main.java","class Main { void run() {} }","README.md","# Snapshot"))));
        var detail=service.create(a.id,new InterviewService.Create("项目面试",List.of("java"),"MID",3,false,"",false,project.id()));
        assertThat(detail.projectId()).isEqualTo(project.id());
        assertThat(detail.projectName()).isEqualTo("Snapshot");
        projects.delete(a.id,project.id());
        var afterDelete=service.detail(a.id,detail.id());
        assertThat(afterDelete.projectName()).isEqualTo("Snapshot");
        assertThat(jdbc.queryForObject("SELECT project_context_json FROM interview_session WHERE id=?",String.class,detail.id())).contains("Main.java");
    }
    @Test void catalogContainsWeightedRubricsAndSupportsFilters() throws Exception {
        var a = register();
        mvc.perform(get("/api/meta")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalQuestions").value(90))
                .andExpect(jsonPath("$.tagCounts.mq").value(10))
                .andExpect(jsonPath("$.tagCounts.distributed").value(10))
                .andExpect(jsonPath("$.tagCounts.network").value(10));
        mvc.perform(get("/api/questions").session(a.session).param("tag","mysql").param("difficulty","MID"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4)).andExpect(jsonPath("$.items[0].rubric[0].weight").value(25));
        mvc.perform(get("/api/questions").session(a.session).param("q","零拷贝"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/questions").session(a.session).param("size","0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/not-a-route").session(a.session)).andExpect(status().isNotFound());
    }
    @Test void difficultyFallbackPrefersAdjacentLevelEvenWhenOtherKeywordsMatch() {
        var selected = catalog.retrieve(List.of("java"), "SENIOR", 5, "HashMap hash equals 链表 红黑树");
        assertThat(selected).extracting(BankQuestion::difficulty)
                .containsExactly("SENIOR", "SENIOR", "SENIOR", "MID", "MID");
        assertThat(catalog.retrieve(List.of("java"), "JUNIOR", 7, "虚拟线程"))
                .extracting(BankQuestion::difficulty).doesNotContain("SENIOR");
    }

    @Test void projectDetailListsIndexedFilesAndEnforcesOwnership() throws Exception {
        var a = register(); var other = register();
        var archive = zip(Map.of("README.md", "# Order Service", "src/OrderController.java", "class OrderController {}"));
        var project = projects.importZip(a.id, "Order", new MockMultipartFile("file", "order.zip", "application/zip", archive));
        mvc.perform(get("/api/projects/" + project.id()).session(a.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Order"))
                .andExpect(jsonPath("$.files.length()").value(2))
                .andExpect(jsonPath("$.files[0].path").value("README.md"));
        mvc.perform(get("/api/projects/" + project.id()).session(other.session)).andExpect(status().isNotFound());
    }
    @Test void historyFiltersAndStatsAggregateCompletedInterviews() throws Exception {
        var a = register();
        String completedId = create(a, false).path("id").asText();
        var d = settle(a, completedId);
        for (int i = 0; i < 3; i++) {
            service.submit(a.id, completedId, new InterviewService.Submit(d.currentQuestionId(),
                    "通过代理实现 AOP，关注自调用绕过代理，异常触发事务回滚；泛型编译检查并擦除为 Object，HashMap 结合哈希、链表、红黑树与扩容。", UUID.randomUUID().toString()));
            d = settle(a, completedId);
        }
        assertThat(d.status()).isEqualTo(Status.COMPLETED);
        String cancelledId = create(a, false).path("id").asText();
        service.cancel(a.id, cancelledId);
        mvc.perform(get("/api/interviews").session(a.session).param("status", "COMPLETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(completedId))
                .andExpect(jsonPath("$.items[0].answeredCount").value(3));
        mvc.perform(get("/api/interviews/stats").session(a.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.completedCount").value(1))
                .andExpect(jsonPath("$.recentScores.length()").value(1))
                .andExpect(jsonPath("$.skillDimensions").isNotEmpty());
    }
    @Test void completesInterviewWithGroundedReportAndIsolation() throws Exception {
        var a = register(); var other = register();
        String id = create(a, false).path("id").asText();
        mvc.perform(get("/api/interviews/" + id).session(other.session)).andExpect(status().isNotFound());
        mvc.perform(get("/api/interviews/" + id + "/events").session(other.session)).andExpect(status().isNotFound());
        var detail = settle(a, id);
        assertThat(detail.status()).isEqualTo(Status.ACTIVE);
        assertThat(detail.questions()).allMatch(q -> q.rubric().isEmpty());
        var outOfOrder = new InterviewService.Submit(detail.questions().get(1).id(), "我的回答", UUID.randomUUID().toString());
        assertThatThrownBy(() -> service.submit(a.id, id, outOfOrder)).hasMessageContaining("顺序");
        for (int i = 0; i < 3; i++) {
            String requestId = UUID.randomUUID().toString();
            String answer = "通过代理实现 AOP，关注自调用绕过代理，异常触发事务回滚，可以拆分服务或使用 TransactionTemplate。泛型在编译阶段进行类型安全检查，擦除后使用 Object，通过反射获取 ParameterizedType。";
            var input = new InterviewService.Submit(detail.currentQuestionId(), answer, requestId);
            service.submit(a.id, id, input); service.submit(a.id, id, input);
            detail = settle(a, id);
        }
        assertThat(detail.status()).isEqualTo(Status.COMPLETED);
        var report = service.report(a.id, id);
        assertThat(report.questions()).hasSize(3);
        assertThat(report.studyPlan()).isNotEmpty();
        assertThat(report.overallScore()).isBetween(0,100);
        report.questions().forEach(q -> q.evaluation().criteria().stream().filter(c -> c.score() > 0).forEach(c -> assertThat(q.answer()).contains(c.evidence())));
        mvc.perform(get("/api/interviews/" + id + "/report").session(other.session)).andExpect(status().isNotFound());
        mvc.perform(get("/api/interviews").session(a.session)).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    }
    @Test void followsUpOnlyOnceAndCanFinishEarly() throws Exception {
        var a = register(); String id = create(a, true).path("id").asText();
        var d = settle(a, id);
        service.submit(a.id, id, new InterviewService.Submit(d.currentQuestionId(), "这个问题我只了解一些概念，但还没有理解底层原理和实际项目中应该如何处理。", UUID.randomUUID().toString()));
        d = settle(a,id);
        var followUp = d.questions().stream().filter(q -> q.id().equals(service.detail(a.id,id).currentQuestionId())).findFirst().orElseThrow();
        assertThat(followUp.kind()).isEqualTo("FOLLOW_UP");
        service.submit(a.id,id,new InterviewService.Submit(followUp.id(), "我暂时还不清楚，需要学习原理并尝试编写示例验证之后才能给出完整的答案。", UUID.randomUUID().toString()));
        d = settle(a,id);
        assertThat(d.questions().stream().filter(q -> q.kind().equals("FOLLOW_UP"))).hasSize(1);
        service.finish(a.id,id);
        assertThat(settle(a,id).status()).isEqualTo(Status.COMPLETED);
        assertThat(service.report(a.id,id).questions()).hasSize(2);
    }
    @Test void retryAfterFailedFollowUpReusesVerifiedScore() throws Exception {
        var account = register();
        String id = create(account, true).path("id").asText();
        String questionId = settle(account, id).currentQuestionId();
        doThrow(new IllegalStateException("follow-up unavailable")).doCallRealMethod()
                .when(ai).followUp(any(), anyString(), any(), any(), isNull());
        service.submit(account.id, id, new InterviewService.Submit(questionId,
                "我暂时还没有想好具体的实现，可以再给我一个相关的例子吗？", UUID.randomUUID().toString()));
        var failed = settle(account, id);
        assertThat(failed.status()).isEqualTo(Status.ANSWER_FAILED);
        var score = failed.questions().getFirst().evaluation();
        assertThat(score).isNotNull();
        assertThat(failed.questions()).hasSize(3);

        service.retry(account.id, id);
        var resumed = settle(account, id);
        assertThat(resumed.status()).isEqualTo(Status.ACTIVE);
        assertThat(resumed.questions().getFirst().evaluation()).isEqualTo(score);
        assertThat(resumed.questions().get(1).parentId()).isEqualTo(questionId);
        assertThat(resumed.questions()).hasSize(4);
        verify(ai, times(1)).evaluate(any(), anyString(), isNull());
        verify(ai, times(2)).followUp(any(), anyString(), any(), any(), isNull());
    }

    @Test void quotaIsChargedOnceAndCancelledSessionsRemainInHistory() throws Exception {
        var a = register();
        for (int i=0;i<5;i++) { String id = create(a,false).path("id").asText(); service.cancel(a.id,id); }
        mvc.perform(post("/api/interviews").session(a.session).with(csrf()).contentType("application/json")
                .content("{\"tags\":[\"java\"],\"difficulty\":\"MID\",\"questionCount\":3}")).andExpect(status().isTooManyRequests());
        assertThat(service.quota(a.id).remaining()).isZero();
        assertThat(service.history(a.id,0,20).total()).isEqualTo(5);
    }
    @Test void activeLimitAndValidationPreventInvalidSessions() throws Exception {
        var a = register();
        for(int i=0;i<3;i++) create(a,false);
        mvc.perform(post("/api/interviews").session(a.session).with(csrf()).contentType("application/json")
                .content("{\"tags\":[\"java\"],\"difficulty\":\"MID\",\"questionCount\":3}")).andExpect(status().isConflict());
        assertThat(service.quota(a.id).used()).isEqualTo(3);
        mvc.perform(post("/api/interviews").session(a.session).with(csrf()).contentType("application/json").content("{\"tags\":[\"unknown\"],\"difficulty\":\"MID\",\"questionCount\":3}")).andExpect(status().isBadRequest());
    }
    @Test void concurrentReplayCreatesOneInterviewEvenOnLastQuota() throws Exception {
        var account = register();
        jdbc.update("INSERT INTO daily_usage(user_id,usage_date,used) VALUES (?,?,4)",
                account.id, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
        String body = mapper.writeValueAsString(Map.of("requestId", UUID.randomUUID().toString(),
                "tags", List.of("java"), "difficulty", "MID", "questionCount", 3));
        var barrier = new CyclicBarrier(2);
        Callable<String> submit = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            var response = mvc.perform(post("/api/interviews").session(account.session).with(csrf())
                    .contentType("application/json").content(body)).andExpect(status().isAccepted())
                    .andReturn().getResponse();
            return response.getHeader("Location");
        };
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(submit);
            var second = executor.submit(submit);
            assertThat(first.get(10, TimeUnit.SECONDS)).isNotBlank().isEqualTo(second.get(10, TimeUnit.SECONDS));
        }
        assertThat(service.quota(account.id).used()).isEqualTo(5);
        var history = service.history(account.id, 0, 20);
        assertThat(history.total()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM interview_job WHERE session_id=?",
                Integer.class, history.items().getFirst().id())).isEqualTo(1);
    }

    @Test void creationIdIsScopedToUserAndCannotBeReusedWithDifferentParameters() throws Exception {
        var account = register();
        var other = register();
        String body = mapper.writeValueAsString(Map.of("requestId", UUID.randomUUID().toString(),
                "tags", List.of("java"), "difficulty", "MID", "questionCount", 3));
        for (var user : List.of(account, other)) {
            mvc.perform(post("/api/interviews").session(user.session).with(csrf())
                    .contentType("application/json").content(body)).andExpect(status().isAccepted());
            assertThat(service.history(user.id, 0, 20).total()).isEqualTo(1);
        }
        mvc.perform(post("/api/interviews").session(account.session).with(csrf())
                .contentType("application/json").content(body.replace("MID", "SENIOR")))
                .andExpect(status().isConflict());
        assertThat(service.quota(account.id).used()).isEqualTo(1);
    }

    @Test void concurrentCreationCannotSpendTheLastQuotaTwice() throws Exception {
        var a = register();
        jdbc.update("INSERT INTO daily_usage(user_id,usage_date,used) VALUES (?,?,4)", a.id, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")));
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> attempt = () -> {
                barrier.await();
                try { service.create(a.id,new InterviewService.Create(null,List.of("java"),"MID",3,false,null,false)); return 202; }
                catch(ApiException e) { return e.status(); }
            };
            var first = executor.submit(attempt); var second = executor.submit(attempt);
            assertThat(List.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(202,429);
        }
        assertThat(service.quota(a.id).used()).isEqualTo(5);
        assertThat(service.history(a.id,0,20).total()).isEqualTo(1);
    }
    @Test void concurrentAnswersCreateOnlyOneJob() throws Exception {
        var a = register();String id = create(a,false).path("id").asText();var detail = settle(a,id);
        String questionId = detail.currentQuestionId();var barrier = new CyclicBarrier(2);
        try(var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> attempt = () -> {
                barrier.await();
                try { service.submit(a.id,id,new InterviewService.Submit(questionId,"并发测试的回答",UUID.randomUUID().toString()));return 202; }
                catch(ApiException e) { return e.status(); }
            };
            var first = executor.submit(attempt);var second = executor.submit(attempt);
            assertThat(List.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(202,409);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM interview_job WHERE session_id=? AND kind='ANSWER'",Integer.class,id)).isEqualTo(1);
        settle(a,id);
    }
    @Test void expiredWorkerLeaseIsRecoveredWithoutDuplicatingQuestions() throws Exception {
        var a = register();String id = create(a,false).path("id").asText();
        jdbc.update("UPDATE interview_job SET status='RUNNING',run_token=?,attempts=1,lease_until=? WHERE session_id=?",UUID.randomUUID().toString(),OffsetDateTime.now().minusMinutes(1),id);
        assertThat(settle(a,id).status()).isEqualTo(Status.ACTIVE);
        assertThat(service.detail(a.id,id).questions()).hasSize(3);
        assertThat(jdbc.queryForObject("SELECT attempts FROM interview_job WHERE session_id=?",Integer.class,id)).isEqualTo(2);
    }
    @Test void terminalSseReleasesQuotaAfterReplayAndHonorsTheCursor() throws Exception {
        var a = register();
        var id = create(a, false).path("id").asText();
        service.cancel(a.id, id);
        for (int replay = 0; replay < 4; replay++) {
            var request = mvc.perform(get("/api/interviews/{id}/events", id).session(a.session)
                    .accept("text/event-stream")).andExpect(request().asyncStarted()).andReturn();
            request.getAsyncResult(3000);
            assertThat(request.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("CANCELLED");
        }
        long cursor = service.detail(a.id, id).lastEventId();
        var request = mvc.perform(get("/api/interviews/{id}/events", id).session(a.session)
                .accept("text/event-stream").header("Last-Event-ID", cursor))
                .andExpect(request().asyncStarted()).andReturn();
        request.getAsyncResult(3000);
        assertThat(request.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("event:connected").doesNotContain("CANCELLED");
    }
    @Test void failedJobsAreVisibleAndRetriesDoNotChargeQuota() throws Exception {
        var a=register();String id=create(a,false).path("id").asText();
        jdbc.update("UPDATE interview_session SET ai_mode='live' WHERE id=?",id);
        assertThat(settle(a,id).status()).isEqualTo(Status.PREPARE_FAILED);
        assertThat(service.detail(a.id,id).canRetry()).isTrue();
        for(int i=0;i<2;i++){service.retry(a.id,id);assertThat(settle(a,id).status()).isEqualTo(Status.PREPARE_FAILED);}
        assertThat(service.detail(a.id,id).canRetry()).isFalse();
        assertThat(service.quota(a.id).used()).isEqualTo(1);
        assertThatThrownBy(()->service.retry(a.id,id)).hasMessageContaining("三次");
        assertThat(service.detail(a.id,id).questions()).allMatch(q->q.evaluation()==null);
    }
}
