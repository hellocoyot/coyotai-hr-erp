package com.company.hrerp.organization.master;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class MasterService {
    public record Input(@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,
            @NotBlank @Size(max=200) String name, @Size(max=1000) String description,
            @Pattern(regexp="ACTIVE|INACTIVE") String status, @PositiveOrZero Long version,
            Map<String,String> details) {}
    public record Master(UUID id, String code, String name, String description, String status, long version,
                         Map<String,Object> details) {}
    private static final Map<String,List<String>> FIELDS=Map.of(
        "legal-entities",List.of("country"), "branches",List.of("legal_entity_id","city","country"),
        "departments",List.of("parent_id"), "designations",List.of("job_grade_id"),
        "job-grades",List.of("grade_level"), "work-locations",List.of("branch_id","location_type"),
        "employment-types",List.of("display_order"), "employee-categories",List.of("display_order"));
    private final JdbcTemplate jdbc;
    private final TenantTransactions tenants;
    private final AccessService access;
    private final AuditService audit;
    public MasterService(JdbcTemplate jdbc,TenantTransactions tenants,AccessService access,AuditService audit) {
        this.jdbc=jdbc; this.tenants=tenants; this.access=access; this.audit=audit;
    }
    public List<Master> list(UUID tenant,String kind,boolean activeOnly) {
        String table=table(kind);
        return tenants.inScopedTenant(tenant, actor -> {
            if (!access.has(tenant,"organization.view")) access.require(tenant,"employee.profile.view");
            return jdbc.queryForList("SELECT * FROM "+table+" WHERE tenant_id=?"+
                (activeOnly?" AND status='ACTIVE'":"")+" ORDER BY name,id LIMIT 1000",tenant)
                .stream().map(row->dto(row,kind)).toList();
        });
    }
    public Master save(UUID tenant,String kind,UUID id,Input input) {
        String table=table(kind);
        return tenants.inTenant(tenant,actor->{
            access.require(tenant,"organization.manage");
            jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",Object.class,tenant.toString());
            Map<String,String> details=input.details()==null?Map.of():input.details();
            if (!FIELDS.get(kind).containsAll(details.keySet())) throw invalid("Unsupported master fields.");
            if(kind.equals("branches") && !details.containsKey("legal_entity_id")) throw invalid("Select a legal entity.");
            if(kind.equals("work-locations") && !details.containsKey("branch_id")) throw invalid("Select a branch.");
            for(String ref:List.of("legal_entity_id","branch_id","parent_id","job_grade_id")) {
                String value=details.get(ref);
                if(value!=null && !value.isBlank()) {
                    String target=switch(ref){case "legal_entity_id"->"legal_entities";case "branch_id"->"branches";
                        case "parent_id"->"departments";default->"job_grades";};
                    UUID reference;
                    try { reference=UUID.fromString(value); } catch(IllegalArgumentException e){throw invalid("Invalid master reference.");}
                    if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "+target+
                        " WHERE tenant_id=? AND id=? AND status='ACTIVE')",Boolean.class,tenant,reference))) throw invalid("Select an active master in this tenant.");
                    if(ref.equals("parent_id") && id!=null) {
                        boolean circular=Boolean.TRUE.equals(jdbc.queryForObject("""
                            WITH RECURSIVE parents AS (
                              SELECT id,parent_id FROM departments WHERE tenant_id=? AND id=?
                              UNION SELECT d.id,d.parent_id FROM departments d JOIN parents p ON p.parent_id=d.id WHERE d.tenant_id=?
                            ) SELECT EXISTS(SELECT 1 FROM parents WHERE id=?)
                            """,Boolean.class,tenant,reference,tenant,id));
                        if(circular) throw invalid("Department hierarchy cannot contain a cycle.");
                    }
                }
            }
            String status=input.status()==null?"ACTIVE":input.status();
            if(id!=null && status.equals("INACTIVE")) preventDeactivation(tenant,table,id);
            List<String> columns=new ArrayList<>(List.of("code","name","description","status"));
            List<Object> values=new ArrayList<>(Arrays.asList(input.code(),input.name().trim(),input.description(),status));
            for(String field:FIELDS.get(kind)) {
                String value=details.get(field);
                if(value==null || value.isBlank()) continue;
                Object typed=value;
                if(field.endsWith("_id")) typed=UUID.fromString(value);
                else if(field.equals("grade_level") || field.equals("display_order")) {
                    try {typed=Integer.valueOf(value);} catch(NumberFormatException e){throw invalid("Enter a valid whole number.");}
                    if((Integer)typed<0) throw invalid("Order and grade level cannot be negative.");
                } else if(value.length()>100 || (field.equals("country") && !value.matches("[A-Z]{2}"))) throw invalid("Invalid master field value.");
                columns.add(field); values.add(typed);
            }
            UUID target=id==null?UUID.randomUUID():id;
            if(id==null) {
                columns.addAll(List.of("id","tenant_id")); values.add(target);values.add(tenant);
                jdbc.update("INSERT INTO "+table+" ("+String.join(",",columns)+") VALUES ("+
                        String.join(",",Collections.nCopies(columns.size(),"?"))+")",values.toArray());
            } else {
                values.add(tenant);values.add(id);values.add(input.version());
                int changed=jdbc.update("UPDATE "+table+" SET "+String.join(",",columns.stream().map(c->c+"=?").toList())+
                    ",version=version+1,updated_at=now() WHERE tenant_id=? AND id=? AND version=?",values.toArray());
                if(changed!=1) throw new ApiException(HttpStatus.CONFLICT,"STALE_RECORD","Reload the master before saving.");
            }
            audit.record(actor,id==null?"organization.created":"organization.updated",target);
            return dto(jdbc.queryForMap("SELECT * FROM "+table+" WHERE tenant_id=? AND id=?",tenant,target),kind);
        });
    }
    private void preventDeactivation(UUID tenant,String table,UUID id) {
        access.require(tenant,"employee.profile.view");
        Map<String,String> refs=Map.of("legal_entities","legal_entity_id","branches","branch_id","departments","department_id",
            "designations","designation_id","job_grades","job_grade_id","work_locations","work_location_id",
            "employment_types","employment_type_id","employee_categories","employee_category_id");
        String source=Set.of("legal_entities","employment_types","employee_categories").contains(table)?"employee_employments":"employee_assignments";
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "+source+
            " WHERE tenant_id=? AND "+refs.get(table)+"=? AND effective_to IS NULL)",Boolean.class,tenant,id))) throw invalid("This master has current employee dependencies.");
        String child=table.equals("legal_entities")?"branches":table.equals("branches")?"work_locations":table.equals("departments")?"departments":null;
        String column=table.equals("legal_entities")?"legal_entity_id":table.equals("branches")?"branch_id":"parent_id";
        if(child!=null && Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "+child+
            " WHERE tenant_id=? AND "+column+"=? AND status='ACTIVE')",Boolean.class,tenant,id))) throw invalid("Deactivate dependent organization masters first.");
    }
    private Master dto(Map<String,Object> row,String kind) {
        Map<String,Object> details=new LinkedHashMap<>();
        for(String field:FIELDS.get(kind)) details.put(field,row.get(field));
        return new Master((UUID)row.get("id"),(String)row.get("code"),(String)row.get("name"),(String)row.get("description"),
            (String)row.get("status"),((Number)row.get("version")).longValue(),details);
    }
    private String table(String kind) {
        if(!FIELDS.containsKey(kind)) throw new ApiException(HttpStatus.NOT_FOUND,"MASTER_NOT_FOUND","Unknown master type.");
        return kind.replace('-','_');
    }
    private ApiException invalid(String message){return new ApiException(HttpStatus.BAD_REQUEST,"MASTER_VALIDATION_FAILED",message);}
}
