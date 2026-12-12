package com.company.hrerp.leave;

import com.company.hrerp.leave.LeaveDtos.*;
import com.company.hrerp.employee.EmployeeDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class LeaveController {
    private final LeaveService service;
    public LeaveController(LeaveService service){this.service=service;}
    @GetMapping("/leave-types") public List<Type> types(@PathVariable UUID tenantId){return service.types(tenantId,false);}
    @GetMapping("/me/leave-types") public List<Type> ownTypes(@PathVariable UUID tenantId){return service.types(tenantId,true);}
    @PostMapping("/leave-types") public Type createType(@PathVariable UUID tenantId,@Valid @RequestBody TypeInput in){return service.createType(tenantId,in);}
    @GetMapping("/leave-policies") public List<Policy> policies(@PathVariable UUID tenantId){return service.policies(tenantId);}
    @GetMapping("/leave-policy-versions") public List<Policy> versions(@PathVariable UUID tenantId){return service.policyVersions(tenantId);}
    @PostMapping("/leave-policies") public Policy publish(@PathVariable UUID tenantId,@Valid @RequestBody PolicyInput in){return service.publish(tenantId,null,in);}
    @PostMapping("/leave-policies/{id}/versions") public Policy revise(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody PolicyInput in){return service.publish(tenantId,id,in);}
    @PostMapping("/leave-enrollments") public UUID enroll(@PathVariable UUID tenantId,@Valid @RequestBody EnrollmentInput in){return service.enroll(tenantId,in);}
    @GetMapping("/leave-enrollments") public List<Map<String,Object>> enrollments(@PathVariable UUID tenantId,@RequestParam UUID employeeId){return service.enrollments(tenantId,employeeId);}
    @PatchMapping("/leave-enrollments/{id}/end") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void endEnrollment(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody EnrollmentEnd in){service.endEnrollment(tenantId,id,in);}
    @PostMapping("/leave-adjustments") public Balance adjust(@PathVariable UUID tenantId,@Valid @RequestBody Adjustment in){return service.adjust(tenantId,in);}
    @PostMapping("/leave-accruals") public int accrue(@PathVariable UUID tenantId,@Valid @RequestBody Accrual in){return service.accrue(tenantId,in);}
    @GetMapping("/leave-balances/{employeeId}") public List<Balance> balances(@PathVariable UUID tenantId,@PathVariable UUID employeeId,@RequestParam int year){return service.balances(tenantId,employeeId,year,false);}
    @GetMapping("/me/leave-balances") public List<Balance> ownBalances(@PathVariable UUID tenantId,@RequestParam int year){return service.balances(tenantId,null,year,true);}
    @PostMapping("/me/leave-requests/preview") public Preview preview(@PathVariable UUID tenantId,@Valid @RequestBody Application in){return service.preview(tenantId,in);}
    @PostMapping("/me/leave-requests") public Request create(@PathVariable UUID tenantId,@Valid @RequestBody Application in){return service.create(tenantId,in);}
    @PostMapping("/me/leave-requests/{id}/submit") public Request submit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command in){return service.submit(tenantId,id,in);}
    @PostMapping("/me/leave-requests/{id}/cancel") public Request cancel(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command in){return service.cancel(tenantId,id,in);}
    @GetMapping("/me/leave-requests") public Page<Request> ownRequests(@PathVariable UUID tenantId,@RequestParam(required=false) String status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(tenantId,true,status,page,size);}
    @GetMapping("/leave-requests") public Page<Request> requests(@PathVariable UUID tenantId,@RequestParam(required=false) String status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(tenantId,false,status,page,size);}
    @GetMapping("/me/leave-requests/{id}") public Detail ownDetail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id,true);}
    @GetMapping("/leave-requests/{id}") public Detail detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id,false);}
}
