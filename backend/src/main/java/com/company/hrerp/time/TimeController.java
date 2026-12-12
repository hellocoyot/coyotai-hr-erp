package com.company.hrerp.time;

import com.company.hrerp.time.TimeDtos.*;
import com.company.hrerp.time.TimeDtos.Process;
import com.company.hrerp.employee.EmployeeDtos.Page;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class TimeController {
    private final TimeService service;
    public TimeController(TimeService service){this.service=service;}
    @GetMapping("/time/definitions") public List<Definition> definitions(@PathVariable UUID tenantId,@RequestParam(required=false) String kind){return service.definitions(tenantId,kind);}
    @GetMapping("/time/definition-versions") public List<Definition> definitionVersions(@PathVariable UUID tenantId){return service.definitionVersions(tenantId);}
    @PostMapping("/time/definitions") public Definition publish(@PathVariable UUID tenantId,@Valid @RequestBody DefinitionInput body){return service.publish(tenantId,null,body);}
    @PostMapping("/time/definitions/{id}/versions") public Definition revise(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody DefinitionInput body){return service.publish(tenantId,id,body);}
    @PatchMapping("/time/definitions/{id}/status") public Definition status(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody DefinitionStatus body){return service.status(tenantId,id,body);}
    @PostMapping({"/shift-assignments","/shift-assignments/bulk"}) public List<Schedule> assign(@PathVariable UUID tenantId,@Valid @RequestBody Assignment body){return service.assign(tenantId,body,false);}
    @PostMapping("/shift-assignments/preview") public List<Schedule> preview(@PathVariable UUID tenantId,@Valid @RequestBody Assignment body){return service.assign(tenantId,body,true);}
    @PostMapping("/shift-schedules/{id}/cancel") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void cancelSchedule(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody ScheduleCancel body){service.cancelSchedule(tenantId,id,body);}
    @GetMapping("/shift-schedules") public Page<Schedule> schedules(@PathVariable UUID tenantId,@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(required=false) UUID employeeId,@RequestParam(required=false) UUID branchId,@RequestParam(required=false) UUID departmentId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.schedules(tenantId,false,from,to,employeeId,branchId,departmentId,page,size);}
    @GetMapping("/me/shifts") public Page<Schedule> ownSchedules(@PathVariable UUID tenantId,@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.schedules(tenantId,true,from,to,null,null,null,page,size);}
    @GetMapping("/me/overtime-schedules") public Page<Schedule> overtimeSchedules(@PathVariable UUID tenantId,@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="100") int size){return service.overtimeSchedules(tenantId,from,to,page,size);}
    @PostMapping("/attendance/punches") public Punch punch(@PathVariable UUID tenantId,@Valid @RequestBody PunchInput body){return service.record(tenantId,body);}
    @PostMapping("/me/attendance/punches") public Punch web(@PathVariable UUID tenantId,@Valid @RequestBody WebPunch body){return service.webPunch(tenantId,body);}
    @PostMapping("/attendance/process") public List<Daily> process(@PathVariable UUID tenantId,@Valid @RequestBody Process body){return service.process(tenantId,body);}
    @GetMapping("/attendance/schedules/{id}") public Detail detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id,false);}
    @GetMapping("/me/attendance/schedules/{id}") public Detail ownDetail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id,true);}
    @GetMapping("/attendance/daily") public Page<Daily> daily(@PathVariable UUID tenantId,@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(required=false) UUID employeeId,@RequestParam(required=false) UUID branchId,@RequestParam(required=false) UUID departmentId,@RequestParam(required=false) String status,@RequestParam(required=false) String exception,@RequestParam(required=false) String search,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.dailyList(tenantId,false,from,to,employeeId,branchId,departmentId,status,exception,search,page,size);}
    @GetMapping("/me/attendance") public Page<Daily> ownDaily(@PathVariable UUID tenantId,@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.dailyList(tenantId,true,from,to,null,null,null,null,null,null,page,size);}
    @GetMapping("/attendance/summary") public Map<String,Long> summary(@PathVariable UUID tenantId,@RequestParam LocalDate date){return service.summary(tenantId,date);}
    @GetMapping("/attendance/periods") public List<Period> periods(@PathVariable UUID tenantId){return service.periods(tenantId);}
    @PostMapping("/attendance/periods") public Period createPeriod(@PathVariable UUID tenantId,@Valid @RequestBody PeriodInput body){return service.createPeriod(tenantId,body);}
    @PostMapping("/attendance/periods/{id}/finalize") public Period finalizePeriod(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody PeriodAction body){return service.periodAction(tenantId,id,body,false);}
    @PostMapping("/attendance/periods/{id}/reopen") public Period reopen(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody PeriodAction body){return service.periodAction(tenantId,id,body,true);}
}
