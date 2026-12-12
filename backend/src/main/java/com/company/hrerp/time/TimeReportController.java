package com.company.hrerp.time;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/reports")
public class TimeReportController {
    private final TimeReportService service;
    public TimeReportController(TimeReportService service){this.service=service;}
    @GetMapping(value="/{kind:attendance|leave|overtime|balances}.csv",produces="text/csv") public ResponseEntity<String> report(@PathVariable UUID tenantId,@PathVariable String kind,
        @RequestParam(defaultValue="2000-01-01") LocalDate from,@RequestParam(defaultValue="2000-01-01") LocalDate to,
        @RequestParam(required=false) UUID branchId,@RequestParam(required=false) UUID departmentId,@RequestParam(required=false) String status,@RequestParam(required=false) String exception,@RequestParam(defaultValue="2000") int year){
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(kind+".csv").build().toString()).body(service.export(tenantId,kind,from,to,branchId,departmentId,status,exception,year));
    }
}
