package ai.coyot.hr.platform.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.jobs.JobRunner;
import ai.coyot.hr.platform.application.PlatformJobsService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reading is for platform admins and support; running a job now is for platform admins (SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1/jobs")
class PlatformJobsController {

    private final PlatformJobsService jobs;

    PlatformJobsController(PlatformJobsService jobs) {
        this.jobs = jobs;
    }

    @GetMapping
    List<JobRunner.Info> list() {
        return jobs.list();
    }

    @GetMapping("/{name}/runs")
    List<JobRunner.Run> history(@PathVariable String name) {
        return jobs.history(name);
    }

    @PostMapping("/{name}/run")
    JobRunner.Run run(@AuthenticationPrincipal AppPrincipal admin, @PathVariable String name) {
        return jobs.runNow(admin.id(), name);
    }
}
