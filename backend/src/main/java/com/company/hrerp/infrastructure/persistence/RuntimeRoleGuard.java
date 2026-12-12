package com.company.hrerp.infrastructure.persistence;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class RuntimeRoleGuard implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public RuntimeRoleGuard(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public void run(ApplicationArguments args) {
        Boolean unsafe = jdbc.queryForObject("""
            SELECT EXISTS (
              SELECT 1 FROM pg_roles elevated
              WHERE pg_has_role(current_user, elevated.oid, 'MEMBER')
                AND (elevated.rolsuper OR elevated.rolbypassrls OR elevated.rolcreaterole OR elevated.rolcreatedb)
            ) OR EXISTS (
              SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
              WHERE n.nspname = 'public' AND c.relkind = 'r'
                AND pg_has_role(current_user, c.relowner, 'MEMBER')
            )
            """, Boolean.class);
        if (!Boolean.FALSE.equals(unsafe)) throw new IllegalStateException(
                "Unsafe runtime database role: use a non-owner role without SUPERUSER or BYPASSRLS");
    }
}
