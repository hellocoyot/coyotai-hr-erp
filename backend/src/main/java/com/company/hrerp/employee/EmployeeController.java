package com.company.hrerp.employee;

import com.company.hrerp.employee.EmployeeDtos.*;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/employees")
public class EmployeeController {
    private final EmployeeService service;
    public EmployeeController(EmployeeService service){this.service=service;}
    @GetMapping public Page<Employee> list(@PathVariable UUID tenantId,@ModelAttribute Filter filter){return service.list(tenantId,normalize(filter));}
    @GetMapping("/summary") public Summary summary(@PathVariable UUID tenantId){return service.summary(tenantId);}
    @GetMapping("/report") public Page<Employee> report(@PathVariable UUID tenantId,@ModelAttribute Filter filter){return service.report(tenantId,normalize(filter));}
    @GetMapping(value="/export",produces="text/csv") public ResponseEntity<String> export(@PathVariable UUID tenantId,@ModelAttribute Filter filter){return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=employees.csv").body(service.export(tenantId,normalize(filter)));}
    @GetMapping("/code-settings") public CodeSettings settings(@PathVariable UUID tenantId){return service.codeSettings(tenantId);}
    @PutMapping("/code-settings") public CodeSettings settings(@PathVariable UUID tenantId,@Valid @RequestBody CodeSettings body){return service.codeSettings(tenantId,body);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public Employee create(@PathVariable UUID tenantId,@Valid @RequestBody Registration body){return service.create(tenantId,body);}
    @GetMapping("/{id}") public Employee get(@PathVariable UUID tenantId,@PathVariable UUID id){return service.get(tenantId,id);}
    @PatchMapping("/{id}") public Employee basic(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody BasicChange body){return service.basic(tenantId,id,body);}
    @GetMapping("/{id}/personal") public PersonalView personal(@PathVariable UUID tenantId,@PathVariable UUID id){return service.personal(tenantId,id);}
    @PatchMapping("/{id}/personal") public Employee personal(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody PersonalChange body){return service.personal(tenantId,id,body);}
    @GetMapping("/{id}/employment") public Employee employment(@PathVariable UUID tenantId,@PathVariable UUID id){return service.employmentView(tenantId,id);}
    @PatchMapping("/{id}/employment") public Employee employment(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody EmploymentChange body){return service.employment(tenantId,id,body);}
    @PostMapping("/{id}/publish") public Employee publish(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Publish body){return service.publish(tenantId,id,body);}
    @GetMapping("/{id}/draft-employment") public Map<String,String> draftEmployment(@PathVariable UUID tenantId,@PathVariable UUID id){return service.draftEmployment(tenantId,id);}
    @PatchMapping("/{id}/record-status") public Employee recordStatus(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecordStatus body){return service.recordStatus(tenantId,id,body);}
    @GetMapping("/{id}/history") public List<History> history(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,id);}
    private Filter normalize(Filter f){return new Filter(f.search(),f.legalEntityId(),f.branchId(),f.departmentId(),f.designationId(),f.employmentTypeId(),f.status(),f.recordStatus(),f.joinedFrom(),f.joinedTo(),f.page()==null?0:Math.max(0,f.page()),f.size()==null||f.size()==0?20:f.size(),f.sort(),f.direction());}
}
