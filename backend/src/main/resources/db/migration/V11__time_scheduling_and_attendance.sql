INSERT INTO permissions(code,module) VALUES
 ('time.configuration.view','time'),('time.configuration.manage','time'),
 ('time.schedule.view','time'),('time.schedule.manage','time'),
 ('attendance.view','attendance'),('attendance.punch.record','attendance'),
 ('attendance.process','attendance'),('attendance.finalize','attendance'),('attendance.reopen','attendance'),
 ('attendance.export','attendance'),('ess.attendance.view','attendance'),('ess.attendance.punch','attendance');

-- Shared immutable version registry for the four closely related time configuration kinds.
CREATE TABLE time_definitions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL REFERENCES tenants(id),
 kind varchar(30) NOT NULL CHECK(kind IN ('WORK_CALENDAR','HOLIDAY_CALENDAR','SHIFT','ATTENDANCE_POLICY')),
 code varchar(40) NOT NULL CHECK(code ~ '^[A-Z0-9][A-Z0-9_-]{1,39}$'),name varchar(200) NOT NULL,
 status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','INACTIVE')),
 latest_version integer NOT NULL CHECK(latest_version>0),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,kind,code)
);
CREATE TABLE time_definition_versions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,definition_id uuid NOT NULL,version integer NOT NULL CHECK(version>0),
 effective_from date NOT NULL,configuration jsonb NOT NULL CHECK(jsonb_typeof(configuration)='object'),
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,definition_id,version),
 FOREIGN KEY(tenant_id,definition_id) REFERENCES time_definitions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE employee_shift_occurrences(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,work_date date NOT NULL,
 assignment_key uuid NOT NULL,employment_id uuid NOT NULL,employee_assignment_id uuid NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,department_id uuid NOT NULL,
 shift_version_id uuid NOT NULL,work_calendar_version_id uuid NOT NULL,holiday_calendar_version_id uuid,
 policy_version_id uuid NOT NULL,time_zone varchar(100) NOT NULL,start_at timestamptz NOT NULL,end_at timestamptz NOT NULL,
 day_type varchar(20) NOT NULL CHECK(day_type IN ('WORKING','WEEKLY_OFF','HOLIDAY','HALF_HOLIDAY')),
 snapshot jsonb NOT NULL,reason varchar(1000) NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 CHECK(end_at>start_at),UNIQUE(tenant_id,id),UNIQUE(tenant_id,employee_id,work_date),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,employment_id,employee_id) REFERENCES employee_employments(tenant_id,id,employee_id),
 FOREIGN KEY(tenant_id,employee_assignment_id) REFERENCES employee_assignments(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
 FOREIGN KEY(tenant_id,department_id) REFERENCES departments(tenant_id,id),
 FOREIGN KEY(tenant_id,shift_version_id) REFERENCES time_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,work_calendar_version_id) REFERENCES time_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,holiday_calendar_version_id) REFERENCES time_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,policy_version_id) REFERENCES time_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX time_schedule_range_idx ON employee_shift_occurrences(tenant_id,branch_id,work_date,employee_id);
CREATE TABLE attendance_raw_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,schedule_id uuid NOT NULL,
 source varchar(30) NOT NULL CHECK(source IN ('WEB','MANUAL','INTEGRATION','BIOMETRIC','CSV')),
 source_id varchar(100) NOT NULL,event_key varchar(100) NOT NULL,
 punch_type varchar(10) NOT NULL CHECK(punch_type IN ('IN','OUT','UNKNOWN')),
 occurred_at timestamptz NOT NULL,recorded_by uuid NOT NULL,recorded_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,source,source_id,event_key),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,recorded_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE INDEX attendance_raw_shift_idx ON attendance_raw_events(tenant_id,schedule_id,occurred_at,id);
CREATE TABLE attendance_daily_records(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,schedule_id uuid NOT NULL,employee_id uuid NOT NULL,work_date date NOT NULL,
 revision integer NOT NULL CHECK(revision>0),policy_version_id uuid NOT NULL,
 attendance_status varchar(20) NOT NULL CHECK(attendance_status IN ('PRESENT','ABSENT','HALF_DAY','WEEKLY_OFF','HOLIDAY','INCOMPLETE','NOT_SCHEDULED','ON_LEAVE')),
 gross_minutes integer NOT NULL CHECK(gross_minutes>=0),break_minutes integer NOT NULL CHECK(break_minutes>=0),
 net_minutes integer NOT NULL CHECK(net_minutes>=0),late_minutes integer NOT NULL,early_minutes integer NOT NULL,
 first_in timestamptz,last_out timestamptz,exceptions text[] NOT NULL,
 calculation jsonb NOT NULL,created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,schedule_id,revision),
 FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),
 FOREIGN KEY(tenant_id,policy_version_id) REFERENCES time_definition_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE attendance_periods(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,legal_entity_id uuid NOT NULL,name varchar(200) NOT NULL,
 from_date date NOT NULL,to_date date NOT NULL,status varchar(20) NOT NULL CHECK(status IN ('OPEN','FINALIZED','REOPENED')),
 version bigint NOT NULL DEFAULT 0,finalized_at timestamptz,created_by uuid NOT NULL,
 CHECK(to_date>=from_date),UNIQUE(tenant_id,id),
 FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE attendance_period_actions(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,period_id uuid NOT NULL,action varchar(20) NOT NULL,
 reason varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tenant_id,period_id) REFERENCES attendance_periods(tenant_id,id),
 FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE attendance_period_snapshots(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,period_id uuid NOT NULL,period_version bigint NOT NULL,
 schedule_id uuid NOT NULL,record_id uuid NOT NULL,
 UNIQUE(tenant_id,period_id,period_version,schedule_id),
 FOREIGN KEY(tenant_id,period_id) REFERENCES attendance_periods(tenant_id,id),
 FOREIGN KEY(tenant_id,schedule_id) REFERENCES employee_shift_occurrences(tenant_id,id),
 FOREIGN KEY(tenant_id,record_id) REFERENCES attendance_daily_records(tenant_id,id)
);

-- Date-sensitive HR scope uses the frozen employment organization on the occurrence,
-- rather than today's assignment. Own-record checks use the verified identity link.
CREATE FUNCTION time_scope(row_tenant uuid,row_branch uuid,row_entity uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,public AS $$
 SELECT public.authenticated_tenant(row_tenant) AND EXISTS(
  SELECT 1 FROM public.tenant_memberships m WHERE m.tenant_id=row_tenant AND m.status='ACTIVE' AND
  (m.access_scope='TENANT' OR (m.access_scope='ASSIGNED_BRANCHES' AND EXISTS(
    SELECT 1 FROM public.user_access_scopes s WHERE s.tenant_id=row_tenant AND s.membership_id=m.id AND s.branch_id=row_branch))
   OR (m.access_scope='LEGAL_ENTITY' AND EXISTS(
    SELECT 1 FROM public.user_access_scopes s WHERE s.tenant_id=row_tenant AND s.membership_id=m.id AND s.legal_entity_id=row_entity))))
$$;
REVOKE ALL ON FUNCTION time_scope(uuid,uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION time_scope(uuid,uuid,uuid) TO hrerp_app;
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['time_definitions','time_definition_versions'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);
  EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY config_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND (has_permission(tenant_id,''time.configuration.view'') OR has_permission(tenant_id,''time.schedule.view'') OR has_permission(tenant_id,''attendance.view'') OR has_permission(tenant_id,''ess.attendance.view'')))',tab);
  EXECUTE format('CREATE POLICY config_insert ON %I FOR INSERT WITH CHECK(has_permission(tenant_id,''time.configuration.manage'') AND time_scope(tenant_id,NULL,NULL))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY definition_update ON time_definitions FOR UPDATE USING(has_permission(tenant_id,'time.configuration.manage') AND time_scope(tenant_id,NULL,NULL)) WITH CHECK(authenticated_tenant(tenant_id));
GRANT UPDATE ON time_definitions TO hrerp_app;
ALTER TABLE employee_shift_occurrences ENABLE ROW LEVEL SECURITY;
ALTER TABLE employee_shift_occurrences FORCE ROW LEVEL SECURITY;
CREATE POLICY schedule_read ON employee_shift_occurrences FOR SELECT USING(authenticated_tenant(tenant_id) AND (
 ((has_permission(tenant_id,'time.schedule.view') OR has_permission(tenant_id,'attendance.view')) AND time_scope(tenant_id,branch_id,legal_entity_id))
 OR (own_employee(tenant_id,employee_id) AND has_permission(tenant_id,'ess.attendance.view'))));
CREATE POLICY schedule_insert ON employee_shift_occurrences FOR INSERT WITH CHECK(has_permission(tenant_id,'time.schedule.manage') AND time_scope(tenant_id,branch_id,legal_entity_id));
GRANT SELECT,INSERT ON employee_shift_occurrences TO hrerp_app;
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['attendance_raw_events','attendance_daily_records'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);
  EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY attendance_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=%I.tenant_id AND s.id=%I.schedule_id))',tab,tab,tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY raw_insert ON attendance_raw_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND EXISTS(
 SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=attendance_raw_events.tenant_id AND s.id=schedule_id AND s.employee_id=attendance_raw_events.employee_id AND (
 (source<>'WEB' AND has_permission(s.tenant_id,'attendance.punch.record') AND time_scope(s.tenant_id,s.branch_id,s.legal_entity_id))
 OR (source='WEB' AND own_employee(s.tenant_id,s.employee_id) AND has_permission(s.tenant_id,'ess.attendance.punch')))));
CREATE POLICY result_insert ON attendance_daily_records FOR INSERT WITH CHECK(has_permission(tenant_id,'attendance.process') AND EXISTS(
 SELECT 1 FROM employee_shift_occurrences s WHERE s.tenant_id=attendance_daily_records.tenant_id AND s.id=schedule_id AND s.employee_id=attendance_daily_records.employee_id AND time_scope(s.tenant_id,s.branch_id,s.legal_entity_id)));
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['attendance_periods','attendance_period_actions','attendance_period_snapshots'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);
  EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY period_read ON %I FOR SELECT USING(has_permission(tenant_id,''attendance.view'') AND time_scope(tenant_id,NULL,NULL))',tab);
  EXECUTE format('CREATE POLICY period_insert ON %I FOR INSERT WITH CHECK(has_permission(tenant_id,''attendance.finalize'') AND time_scope(tenant_id,NULL,NULL))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
CREATE POLICY period_update ON attendance_periods FOR UPDATE USING(time_scope(tenant_id,NULL,NULL) AND (has_permission(tenant_id,'attendance.finalize') OR has_permission(tenant_id,'attendance.reopen'))) WITH CHECK(authenticated_tenant(tenant_id));
CREATE POLICY reopen_action ON attendance_period_actions FOR INSERT WITH CHECK(has_permission(tenant_id,'attendance.reopen') AND time_scope(tenant_id,NULL,NULL));
GRANT UPDATE ON attendance_periods TO hrerp_app;

-- Finalization barriers apply to all producers, including future imports/jobs.
CREATE FUNCTION protect_finalized_time() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE org uuid; day date;
BEGIN
 IF TG_TABLE_NAME='employee_shift_occurrences' THEN org:=NEW.legal_entity_id;day:=NEW.work_date;
 ELSE SELECT s.legal_entity_id,s.work_date INTO org,day FROM employee_shift_occurrences s WHERE s.tenant_id=NEW.tenant_id AND s.id=NEW.schedule_id; END IF;
 IF EXISTS(SELECT 1 FROM attendance_periods p WHERE p.tenant_id=NEW.tenant_id AND p.legal_entity_id=org AND day BETWEEN p.from_date AND p.to_date AND p.status='FINALIZED') THEN
  RAISE EXCEPTION 'Attendance period finalized' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
-- Barrier reads must work for ESS and branch callers without disclosing period data.
CREATE POLICY period_barrier_read ON attendance_periods FOR SELECT USING(authenticated_tenant(tenant_id));
CREATE TRIGGER protect_schedule BEFORE INSERT ON employee_shift_occurrences FOR EACH ROW EXECUTE FUNCTION protect_finalized_time();
CREATE TRIGGER protect_raw BEFORE INSERT ON attendance_raw_events FOR EACH ROW EXECUTE FUNCTION protect_finalized_time();
CREATE TRIGGER protect_result BEFORE INSERT ON attendance_daily_records FOR EACH ROW EXECUTE FUNCTION protect_finalized_time();
