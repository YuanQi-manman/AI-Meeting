package cn.aimeeting.project;

import java.time.OffsetDateTime;
import java.util.List;

public final class ProjectModels {
    private ProjectModels() {}
    public record Project(String id, String name, String description, int fileCount, int totalChars, OffsetDateTime createdAt) {}
    public record ProjectFileSummary(String path, int charCount) {}
    public record ProjectDetail(String id, String name, String description, int fileCount, int totalChars, OffsetDateTime createdAt, List<ProjectFileSummary> files) {}
    public record ProjectFile(String path, String content) {}
    public record ProjectContext(String name, String description, List<ProjectFile> files) {}
}
