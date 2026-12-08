package cn.aimeeting.project;

import static cn.aimeeting.project.ProjectModels.*;

import cn.aimeeting.common.ApiException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** ZIP 文件只在内存中顺序读取，从不写入文件系统；仅允许有限的文本源码进入项目上下文。 */
@Service
public class ProjectService {
    static final int MAX_ARCHIVE_BYTES = 5 * 1024 * 1024;
    static final int MAX_ENTRIES = 1000;
    static final int MAX_INDEXED_FILES = 200;
    static final int MAX_ENTRY_BYTES = 1024 * 1024;
    static final int MAX_EXPANDED_BYTES = 12 * 1024 * 1024;
    static final int MAX_FILE_CHARS = 24000;
    static final int MAX_TOTAL_CHARS = 100000;
    private static final Set<String> EXTENSIONS = Set.of("java", "kt", "kts", "xml", "yml", "yaml", "properties", "md", "markdown", "gradle", "sql", "json", "toml", "conf", "txt", "html", "js", "ts", "tsx", "jsx", "css", "scss", "sh", "bat", "ps1", "go", "py", "rs", "c", "h", "cpp", "hpp", "cs", "php", "rb", "vue", "dockerfile");
    private static final Set<String> SKIP_DIRS = Set.of(".git", ".svn", ".hg", ".idea", ".vscode", "node_modules", "vendor", "target", "build", "dist", "out", ".gradle", "coverage", "__pycache__", ".next", ".mvn");
    private static final Set<String> SKIP_NAMES = Set.of(".env", ".env.local", ".env.production", "credentials", "credentials.json", "secrets.yml", "secrets.yaml", "id_rsa", "id_ed25519");
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile("(?i)(\\b(?:password|passwd|secret|token|api[_-]?key|access[_-]?key)\\b\\s*[:=]\\s*)([^\\s,;#}]+)");
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ProjectService(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    @Transactional
    public Project importZip(String userId, String requestedName, MultipartFile upload) {
        if (upload == null || upload.isEmpty()) throw cn.aimeeting.common.ApiException.badRequest("请选择 ZIP 项目文件");
        if (upload.getSize() > MAX_ARCHIVE_BYTES) throw cn.aimeeting.common.ApiException.badRequest("ZIP 文件不能超过 5 MB");
        byte[] archive;
        try { archive = upload.getBytes(); }
        catch (Exception e) { throw cn.aimeeting.common.ApiException.badRequest("无法读取上传文件"); }
        if (archive.length > MAX_ARCHIVE_BYTES) throw cn.aimeeting.common.ApiException.badRequest("ZIP 文件不能超过 5 MB");
        var files = readArchive(archive);
        if (files.isEmpty()) throw cn.aimeeting.common.ApiException.badRequest("压缩包内没有可导入的文本源码或项目说明文件");
        int chars = files.stream().mapToInt(f -> f.content().length()).sum();
        String name = requestedName == null || requestedName.isBlank() ? deriveName(upload.getOriginalFilename()) : requestedName.strip();
        if (name.isBlank() || name.length() > 120) throw cn.aimeeting.common.ApiException.badRequest("项目名称长度须为 1 至 120 个字符");
        String description = files.stream().filter(f -> f.path().equalsIgnoreCase("README.md") || f.path().toLowerCase(Locale.ROOT).endsWith("/readme.md"))
                .map(ProjectFile::content).findFirst().orElse("");
        if (description.length() > 2000) description = description.substring(0, 2000);
        String id = UUID.randomUUID().toString();
        OffsetDateTime now = OffsetDateTime.now(clock);
        jdbc.update("INSERT INTO imported_project(id,user_id,name,description,file_count,total_chars,created_at) VALUES (?,?,?,?,?,?,?)", id, userId, name, description, files.size(), chars, now);
        jdbc.batchUpdate("INSERT INTO imported_project_file(project_id,path,content,char_count) VALUES (?,?,?,?)", files, 50, (ps, f) -> {
            ps.setString(1, id);
            ps.setString(2, f.path());
            ps.setString(3, f.content());
            ps.setInt(4, f.content().length());
        });
        return new Project(id, name, description, files.size(), chars, now);
    }

    public List<Project> list(String userId) {
        return jdbc.query("SELECT id,name,description,file_count,total_chars,created_at FROM imported_project WHERE user_id=? ORDER BY created_at DESC",
                (rs, n) -> new Project(rs.getString("id"), rs.getString("name"), rs.getString("description"), rs.getInt("file_count"), rs.getInt("total_chars"), rs.getObject("created_at", OffsetDateTime.class)), userId);
    }

    public ProjectDetail detail(String userId, String projectId) {
        var rows = jdbc.query("SELECT id,name,description,file_count,total_chars,created_at FROM imported_project WHERE id=? AND user_id=?",
                (rs, n) -> new Project(rs.getString("id"), rs.getString("name"), rs.getString("description"), rs.getInt("file_count"), rs.getInt("total_chars"), rs.getObject("created_at", OffsetDateTime.class)),
                projectId, userId);
        if (rows.isEmpty()) throw cn.aimeeting.common.ApiException.notFound();
        var p = rows.getFirst();
        var files = jdbc.query("SELECT path,char_count FROM imported_project_file WHERE project_id=? ORDER BY path",
                (rs, n) -> new ProjectFileSummary(rs.getString("path"), rs.getInt("char_count")), projectId);
        return new ProjectDetail(p.id(), p.name(), p.description(), p.fileCount(), p.totalChars(), p.createdAt(), files);
    }

    @Transactional
    public void delete(String userId, String projectId) {
        int changed = jdbc.update("DELETE FROM imported_project WHERE id=? AND user_id=?", projectId, userId);
        if (changed == 0) throw cn.aimeeting.common.ApiException.notFound();
    }

    public ProjectContext ownedContext(String userId, String projectId) {
        var rows = jdbc.query("SELECT id,name,description FROM imported_project WHERE id=? AND user_id=?",
                (rs, n) -> new String[] { rs.getString("id"), rs.getString("name"), rs.getString("description") }, projectId, userId);
        if (rows.isEmpty()) throw cn.aimeeting.common.ApiException.notFound();
        var row = rows.getFirst();
        var files = jdbc.query("SELECT path,content FROM imported_project_file WHERE project_id=? ORDER BY path",
                (rs, n) -> new ProjectFile(rs.getString("path"), rs.getString("content")), projectId);
        return new ProjectContext(row[1], row[2], files);
    }

    private List<ProjectFile> readArchive(byte[] archive) {
        var files = new ArrayList<ProjectFile>();
        var seen = new HashSet<String>();
        int entries = 0, expanded = 0, totalChars = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw cn.aimeeting.common.ApiException.badRequest("ZIP 条目不能超过 1000 个");
                String path = safePath(entry.getName());
                if (entry.isDirectory()) { zip.closeEntry(); continue; }
                if (!seen.add(path)) throw cn.aimeeting.common.ApiException.badRequest("ZIP 中存在重复文件路径");
                byte[] bytes = readBounded(zip, MAX_ENTRY_BYTES);
                expanded += bytes.length;
                if (expanded > MAX_EXPANDED_BYTES) throw cn.aimeeting.common.ApiException.badRequest("ZIP 展开内容不能超过 12 MB");
                if (skipPath(path) || !textExtension(path)) { zip.closeEntry(); continue; }
                String content = decodeText(bytes);
                if (content == null || content.isBlank()) { zip.closeEntry(); continue; }
                content = redactSecrets(content);
                if (content.length() > MAX_FILE_CHARS) throw cn.aimeeting.common.ApiException.badRequest("单个源码文件不能超过 24000 个字符");
                totalChars += content.length();
                if (totalChars > MAX_TOTAL_CHARS) throw cn.aimeeting.common.ApiException.badRequest("可导入源码总长度不能超过 100000 个字符");
                if (files.size() >= MAX_INDEXED_FILES) throw cn.aimeeting.common.ApiException.badRequest("可导入文本文件不能超过 200 个");
                files.add(new ProjectFile(path, content));
                zip.closeEntry();
            }
        } catch (cn.aimeeting.common.ApiException e) { throw e; }
        catch (Exception e) { throw cn.aimeeting.common.ApiException.badRequest("项目文件不是有效的 UTF-8 ZIP 压缩包"); }
        return List.copyOf(files);
    }

    private static byte[] readBounded(ZipInputStream zip, int max) throws Exception {
        var out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = zip.read(buffer)) != -1) {
            if (out.size() + n > max) throw cn.aimeeting.common.ApiException.badRequest("ZIP 单个条目超过 1 MB");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static String safePath(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 500 || raw.indexOf('\0') >= 0) throw cn.aimeeting.common.ApiException.badRequest("ZIP 中包含无效文件路径");
        String path = raw.replace('\\', '/');
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        if (path.startsWith("/") || path.startsWith("//") || path.matches("(?i)^[a-z]:.*")) throw cn.aimeeting.common.ApiException.badRequest("ZIP 中包含绝对路径");
        for (String segment : path.split("/", -1)) {
            if (segment.equals("..") || segment.equals(".") || segment.isBlank()) throw cn.aimeeting.common.ApiException.badRequest("ZIP 中包含不安全的文件路径");
        }
        return path;
    }

    private static boolean skipPath(String path) {
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].toLowerCase(Locale.ROOT);
            if (part.startsWith(".") || (i < parts.length - 1 && SKIP_DIRS.contains(part))) return true;
            if (i == parts.length - 1 && SKIP_NAMES.contains(part)) return true;
        }
        return false;
    }

    private static boolean textExtension(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.equals("dockerfile") || name.equals("makefile")) return true;
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? name : name.substring(dot + 1);
        return EXTENSIONS.contains(ext);
    }

    private static String decodeText(byte[] bytes) {
        for (byte b : bytes) if (b == 0) return null;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) { return null; }
    }

    private static String redactSecrets(String content) {
        return SECRET_ASSIGNMENT.matcher(content).replaceAll("$1[REDACTED]");
    }

    private static String deriveName(String filename) {
        if (filename == null || filename.isBlank()) return "我的项目";
        String name = filename.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.toLowerCase(Locale.ROOT).endsWith(".zip")) name = name.substring(0, name.length() - 4);
        return name.isBlank() ? "我的项目" : name.substring(0, Math.min(120, name.length()));
    }
}
