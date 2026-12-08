package cn.aimeeting.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record Register(@NotBlank @Pattern(regexp="[a-zA-Z0-9_]{3,24}") String username,
                           @NotBlank @Size(min=2,max=30) String displayName,
                           @NotBlank @Size(min=8,max=64) String password) {}
    public record Login(@NotBlank @Size(max=24) String username, @NotBlank @Size(max=64) String password) {}
    private final AuthService service;
    private final HttpSessionSecurityContextRepository repository;
    public AuthController(AuthService service, HttpSessionSecurityContextRepository repository) { this.service = service; this.repository = repository; }
    @GetMapping("/csrf") Map<String, String> csrf(CsrfToken token) { return Map.of("token", token.getToken(), "headerName", token.getHeaderName()); }
    @GetMapping("/me") AuthService.User me(Principal principal) { return service.get(principal.getName()); }
    @PostMapping("/register") AuthService.User register(@Valid @RequestBody Register body, HttpServletRequest request, HttpServletResponse response) {
        service.rateLimit(request.getRemoteAddr());
        return authenticate(service.register(body.username, body.displayName, body.password), request, response);
    }
    @PostMapping("/login") AuthService.User login(@Valid @RequestBody Login body, HttpServletRequest request, HttpServletResponse response) {
        service.rateLimit(request.getRemoteAddr());
        return authenticate(service.login(body.username, body.password), request, response);
    }
    private AuthService.User authenticate(AuthService.User user, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) request.changeSessionId();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user.id(), null, List.of()));
        SecurityContextHolder.setContext(context);
        repository.saveContext(context, request, response);
        return user;
    }
}
