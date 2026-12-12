package com.company.hrerp.recruitment;
import com.company.hrerp.recruitment.SelectionDtos.*;
import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/recruitment/selections")
public class SelectionController {
    private final SelectionService service;public SelectionController(SelectionService service){this.service=service;}
    @GetMapping public Page<Selection> list(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.list(tenantId,page,size);}
    @GetMapping("/application-options/{id}") public Map<String,Object> options(@PathVariable UUID tenantId,@PathVariable UUID id){return service.options(tenantId,id);}
    @PostMapping public Selection recommend(@PathVariable UUID tenantId,@Valid @RequestBody Input in){return service.save(tenantId,null,in);}
    @PatchMapping("/{id}") public Selection edit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Input in){return service.save(tenantId,id,in);}
    @GetMapping("/{id}") public Map<String,Object> detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id);}
    @PostMapping("/{id}/submit") public Selection submit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.submit(tenantId,id,in);}
    @PostMapping("/{id}/withdraw") public Selection withdraw(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.withdraw(tenantId,id,in);}
    @GetMapping("/{id}/history") public Page<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.history(tenantId,id,page,size);}
}
