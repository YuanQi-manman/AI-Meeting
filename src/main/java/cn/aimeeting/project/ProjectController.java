package cn.aimeeting.project;

import java.security.Principal;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {
    private final ProjectService projects;
    public ProjectController(ProjectService projects) { this.projects = projects; }

    @GetMapping Object list(Principal principal) { return Map.of("items", projects.list(principal.getName())); }

    @GetMapping("/{id}") Object detail(Principal principal, @PathVariable String id) {
        return projects.detail(principal.getName(), id);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Object importZip(Principal principal, @RequestParam(required=false) String name, @RequestParam("file") MultipartFile file) {
        return projects.importZip(principal.getName(), name, file);
    }

    @DeleteMapping("/{id}") Object delete(Principal principal, @PathVariable String id) {
        projects.delete(principal.getName(), id);
        return Map.of("deleted", true);
    }
}
