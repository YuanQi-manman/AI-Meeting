package cn.aimeeting.auth;

import cn.aimeeting.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    public record User(String id, String username, String displayName) {}
    private record Attempt(long start, int count) {}
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final String dummyHash;
    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();
    public AuthService(JdbcTemplate jdbc, PasswordEncoder encoder, Clock clock) {
        this.jdbc = jdbc; this.encoder = encoder; this.clock = clock;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }
    public void rateLimit(String ip) {
        long now = clock.millis();
        attempts.entrySet().removeIf(e -> now - e.getValue().start() >= 60_000);
        if (attempts.size() >= 10_000 && !attempts.containsKey(ip))
            throw new ApiException(429, "RATE_LIMITED", "请求较多，请稍后重试");
        Attempt attempt = attempts.compute(ip, (key, old) -> old == null || now - old.start >= 60_000
                ? new Attempt(now, 1) : new Attempt(old.start, old.count + 1));
        if (attempt.count > 30) throw new ApiException(429, "RATE_LIMITED", "登录或注册请求过于频繁，请一分钟后重试");
    }
    public User register(String username, String displayName, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) throw ApiException.badRequest("密码的 UTF-8 长度不能超过 72 字节");
        User user = new User(UUID.randomUUID().toString(), username.toLowerCase(java.util.Locale.ROOT), displayName.strip());
        if (user.displayName.isBlank()) throw ApiException.badRequest("昵称不能为空");
        try {
            jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash,created_at) VALUES (?,?,?,?,?)",
                    user.id, user.username, user.displayName, encoder.encode(password), OffsetDateTime.now(clock));
        } catch (DuplicateKeyException e) { throw new ApiException(409, "USERNAME_TAKEN", "用户名已被使用"); }
        return user;
    }
    public User login(String username, String password) {
        var rows = jdbc.queryForList("SELECT id,username,display_name,password_hash FROM app_user WHERE username=?", username.toLowerCase(java.util.Locale.ROOT));
        String hash = rows.isEmpty() ? dummyHash : (String) rows.getFirst().get("password_hash");
        boolean valid = password.getBytes(StandardCharsets.UTF_8).length <= 72 && encoder.matches(password, hash);
        if (!valid || rows.isEmpty()) throw new ApiException(401, "INVALID_CREDENTIALS", "用户名或密码不正确");
        var row = rows.getFirst();
        return new User((String) row.get("id"), (String) row.get("username"), (String) row.get("display_name"));
    }
    public User get(String id) {
        return jdbc.query("SELECT id,username,display_name FROM app_user WHERE id=?",
                (rs, n) -> new User(rs.getString(1), rs.getString(2), rs.getString(3)), id)
                .stream().findFirst().orElseThrow(ApiException::notFound);
    }
}
