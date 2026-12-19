package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.HrDashboardService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The HR dashboard's numbers. Rules are in the service. */
@RestController
@RequestMapping("/api/v1/dashboard")
class DashboardController {

    private final HrDashboardService dashboard;

    DashboardController(HrDashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/hr")
    HrDashboardService.Dashboard hr(@RequestParam(required = false) UUID legalEntityId,
            @RequestParam(required = false) UUID branchId) {
        return dashboard.get(legalEntityId, branchId);
    }
}
