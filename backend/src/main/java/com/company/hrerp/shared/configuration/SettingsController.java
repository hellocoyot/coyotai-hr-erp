package com.company.hrerp.shared.configuration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/configuration/settings")
public class SettingsController {
    public record Input(@NotNull @Size(max = 50) Map<String, String> values) {}
    private final SettingsService service;
    public SettingsController(SettingsService service) { this.service = service; }
    @GetMapping public List<SettingsService.Setting> list(@PathVariable UUID tenantId) { return service.list(tenantId); }
    @PutMapping public List<SettingsService.Setting> save(@PathVariable UUID tenantId, @Valid @RequestBody Input input) {
        return service.save(tenantId, input.values());
    }
}
