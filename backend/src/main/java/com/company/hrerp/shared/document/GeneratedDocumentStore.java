package com.company.hrerp.shared.document;

import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.exception.ApiException;
import java.security.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Canonical immutable private PDF store. Callers enforce purpose-specific authorization and input validation. */
@Service
public class GeneratedDocumentStore {
    public record Download(String filename,byte[] bytes) {}
    private final JdbcTemplate jdbc;
    public GeneratedDocumentStore(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public UUID saveHrLetter(Membership actor,UUID candidate,UUID entity,UUID branch,String filename,byte[] bytes){
        if(bytes.length==0||bytes.length>2097152)throw new ApiException(HttpStatus.CONFLICT,"DOCUMENT_TOO_LARGE","Generated letter must be a nonempty PDF smaller than two megabytes.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO private_generated_documents(id,tenant_id,candidate_id,legal_entity_id,branch_id,purpose,media_type,filename,content,sha256,created_by) VALUES(?,?,?,?,?,'HR_LETTER','application/pdf',?,?,?,?)",id,actor.tenantId(),candidate,entity,branch,filename,bytes,hash(bytes),actor.userId());return id;
    }
    public UUID saveCandidate(Membership actor,UUID candidate,UUID entity,UUID branch,String purpose,String filename,byte[] bytes){
        if(!Set.of("CANDIDATE_RESUME","CANDIDATE_ATTACHMENT").contains(purpose))throw new IllegalArgumentException("Unsupported candidate document purpose");
        if(bytes.length==0||bytes.length>2097152)throw new ApiException(HttpStatus.BAD_REQUEST,"DOCUMENT_TOO_LARGE","Use a nonempty PDF of at most two megabytes.");
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO private_generated_documents(id,tenant_id,candidate_id,legal_entity_id,branch_id,purpose,media_type,filename,content,sha256,created_by) VALUES(?,?,?,?,?,?,'application/pdf',?,?,?,?)",id,actor.tenantId(),candidate,entity,branch,purpose,filename,bytes,hash(bytes),actor.userId());return id;
    }
    /** Company documents have no employee or candidate subject. The caller validates the bytes and checks rights. */
    public UUID saveCompany(Membership actor,String mediaType,String filename,byte[] bytes){
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO private_generated_documents(id,tenant_id,purpose,media_type,filename,content,sha256,created_by) VALUES(?,?,'COMPANY_DOCUMENT',?,?,?,?,?)",id,actor.tenantId(),mediaType,filename,bytes,hash(bytes),actor.userId());return id;
    }
    private String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    public UUID save(Membership actor,UUID employee,UUID entity,UUID branch,String filename,byte[] bytes){if(bytes.length>2097152)throw new ApiException(HttpStatus.CONFLICT,"DOCUMENT_TOO_LARGE","Generated PDF exceeds the two-megabyte limit.");UUID id=UUID.randomUUID();jdbc.update("INSERT INTO private_generated_documents(id,tenant_id,employee_id,legal_entity_id,branch_id,purpose,media_type,filename,content,sha256,created_by) VALUES(?,?,?,?,?,'PAYSLIP','application/pdf',?,?,?,?)",id,actor.tenantId(),employee,entity,branch,filename,bytes,hash(bytes),actor.userId());return id;}
    public Download download(UUID tenant,UUID id){var rows=jdbc.queryForList("SELECT filename,content,sha256 FROM private_generated_documents WHERE tenant_id=? AND id=?",tenant,id);if(rows.isEmpty())throw new ApiException(HttpStatus.NOT_FOUND,"DOCUMENT_NOT_FOUND","Document unavailable in your authorized scope.");var row=rows.getFirst();byte[] bytes=(byte[])row.get("content");if(!hash(bytes).equals(row.get("sha256")))throw new IllegalStateException("Stored PDF integrity check failed");return new Download(row.get("filename").toString(),bytes);}
}
