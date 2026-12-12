package com.company.hrerp.organization.master;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/organization/masters/{kind}")
public class MasterController {
    private final MasterService service;
    public MasterController(MasterService service) {this.service=service;}
    @GetMapping public List<MasterService.Master> list(@PathVariable UUID tenantId,@PathVariable String kind,
            @RequestParam(defaultValue="false") boolean activeOnly){return service.list(tenantId,kind,activeOnly);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public MasterService.Master create(@PathVariable UUID tenantId,
            @PathVariable String kind,@Valid @RequestBody MasterService.Input body){return service.save(tenantId,kind,null,body);}
    @PutMapping("/{id}") public MasterService.Master update(@PathVariable UUID tenantId,@PathVariable String kind,
            @PathVariable UUID id,@Valid @RequestBody MasterService.Input body){return service.save(tenantId,kind,id,body);}
}
