package com.company.hrerp.time;

import com.company.hrerp.time.TimeDtos.RegularizationInput;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class RegularizationController {
    private final RegularizationService service;
    public RegularizationController(RegularizationService service){this.service=service;}
    @PostMapping("/me/attendance/regularization") public Map<String,Object> create(@PathVariable UUID tenantId,@Valid @RequestBody RegularizationInput in){return service.create(tenantId,in);}
    @GetMapping("/me/attendance/regularization") public List<Map<String,Object>> own(@PathVariable UUID tenantId){return service.list(tenantId,true);}
    @GetMapping("/attendance/regularization") public List<Map<String,Object>> hr(@PathVariable UUID tenantId){return service.list(tenantId,false);}
}
