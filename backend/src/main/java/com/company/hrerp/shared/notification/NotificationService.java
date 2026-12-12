package com.company.hrerp.shared.notification;

import com.company.hrerp.employee.EmployeeDtos.Page;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.exception.ApiException;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {
    public record Notice(UUID id,String eventType,String title,String message,String targetPath,Instant readAt,Instant createdAt) {}
    private final TenantTransactions tenants;private final JdbcTemplate jdbc;private final AccessService access;
    public NotificationService(TenantTransactions tenants,JdbcTemplate jdbc,AccessService access){this.tenants=tenants;this.jdbc=jdbc;this.access=access;}
    public void create(UUID tenant,UUID recipient,String event,String title,String message,String path,String key){
        // Producers use idempotent commands/optimistic versions; the unique event key
        // is a final duplicate guard. Plain INSERT preserves recipient-only SELECT RLS.
        jdbc.update("INSERT INTO notifications(id,tenant_id,recipient_id,event_type,title,message,target_path,deduplication_key) VALUES(?,?,?,?,?,?,?,?)",UUID.randomUUID(),tenant,recipient,event,title,message,path,key);
    }
    public Page<Notice> own(UUID tenant,int page,int size){return tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"notification.view");int p=Math.max(0,page),s=Math.max(1,Math.min(100,size));
        long total=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE tenant_id=?",Long.class,tenant));
        var rows=jdbc.query("SELECT * FROM notifications WHERE tenant_id=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?",(r,n)->new Notice(r.getObject("id",UUID.class),r.getString("event_type"),r.getString("title"),r.getString("message"),r.getString("target_path"),r.getTimestamp("read_at")==null?null:r.getTimestamp("read_at").toInstant(),r.getTimestamp("created_at").toInstant()),tenant,s,(long)p*s);
        return new Page<>(rows,total,p,s);
    });}
    public void read(UUID tenant,UUID id){tenants.inScopedTenant(tenant,actor->{
        access.require(tenant,"notification.view");if(jdbc.update("UPDATE notifications SET read_at=coalesce(read_at,now()) WHERE tenant_id=? AND id=?",tenant,id)!=1)throw new ApiException(HttpStatus.NOT_FOUND,"NOTIFICATION_NOT_FOUND","Notification not found.");return null;
    });}
}
