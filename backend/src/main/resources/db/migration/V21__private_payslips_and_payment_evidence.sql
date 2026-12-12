CREATE TABLE private_generated_documents(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,employee_id uuid NOT NULL,legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,
 purpose varchar(30) NOT NULL CHECK(purpose='PAYSLIP'),media_type varchar(100) NOT NULL CHECK(media_type='application/pdf'),
 filename varchar(200) NOT NULL,content bytea NOT NULL CHECK(octet_length(content)<=2097152),sha256 varchar(64) NOT NULL,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE POLICY payroll_period_document_read ON payroll_periods FOR SELECT USING(time_scope(tenant_id,NULL,legal_entity_id) AND (has_permission(tenant_id,'payroll.payslip.generate') OR has_permission(tenant_id,'payroll.payment.view') OR has_permission(tenant_id,'payroll.report.view')));
CREATE TABLE payroll_payslips(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,run_id uuid NOT NULL,run_version_id uuid NOT NULL,employee_id uuid NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,document_id uuid NOT NULL,period_name varchar(200) NOT NULL,currency varchar(3) NOT NULL,
 net_amount numeric(18,2) NOT NULL CHECK(net_amount>=0),released_at timestamptz,release_reason varchar(1000),released_by uuid,
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,run_id,employee_id),
 FOREIGN KEY(tenant_id,run_id) REFERENCES payroll_runs(tenant_id,id),FOREIGN KEY(tenant_id,run_version_id) REFERENCES payroll_run_versions(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),FOREIGN KEY(tenant_id,document_id) REFERENCES private_generated_documents(tenant_id,id),
 FOREIGN KEY(tenant_id,released_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
ALTER TABLE payroll_payslips ENABLE ROW LEVEL SECURITY;ALTER TABLE payroll_payslips FORCE ROW LEVEL SECURITY;
CREATE POLICY payslip_read ON payroll_payslips FOR SELECT USING(authenticated_tenant(tenant_id) AND ((time_scope(tenant_id,branch_id,legal_entity_id) AND (has_permission(tenant_id,'payroll.payslip.view') OR has_permission(tenant_id,'payroll.payslip.generate') OR has_permission(tenant_id,'payroll.payment.view'))) OR (has_permission(tenant_id,'ess.payroll.payslip.view') AND own_employee(tenant_id,employee_id) AND released_at IS NOT NULL)));
CREATE POLICY payslip_insert ON payroll_payslips FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.payslip.generate') AND released_at IS NULL AND EXISTS(SELECT 1 FROM payroll_runs r WHERE r.tenant_id=payroll_payslips.tenant_id AND r.id=run_id AND r.status='FINALIZED'));
CREATE POLICY payslip_release ON payroll_payslips FOR UPDATE USING(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.payslip.generate') AND released_at IS NULL) WITH CHECK(authenticated_tenant(tenant_id));
GRANT SELECT,INSERT,UPDATE(released_at,release_reason,released_by) ON payroll_payslips TO hrerp_app;
ALTER TABLE private_generated_documents ENABLE ROW LEVEL SECURITY;ALTER TABLE private_generated_documents FORCE ROW LEVEL SECURITY;
CREATE POLICY generated_document_insert ON private_generated_documents FOR INSERT WITH CHECK(time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.payslip.generate'));
CREATE POLICY generated_document_read ON private_generated_documents FOR SELECT USING(authenticated_tenant(tenant_id) AND ((time_scope(tenant_id,branch_id,legal_entity_id) AND has_permission(tenant_id,'payroll.payslip.download')) OR (has_permission(tenant_id,'ess.payroll.payslip.view') AND own_employee(tenant_id,employee_id) AND EXISTS(SELECT 1 FROM payroll_payslips p WHERE p.tenant_id=private_generated_documents.tenant_id AND p.document_id=private_generated_documents.id AND p.released_at IS NOT NULL))));
GRANT SELECT,INSERT ON private_generated_documents TO hrerp_app;

CREATE TABLE payroll_payment_batches(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,run_id uuid NOT NULL,legal_entity_id uuid NOT NULL,request_key uuid NOT NULL,
 payment_date date NOT NULL,method varchar(30) NOT NULL CHECK(method IN('MANUAL_TRANSFER','BANK_TRANSFER')),reason varchar(1000) NOT NULL,
 created_by uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(tenant_id,id),UNIQUE(tenant_id,run_id),UNIQUE(tenant_id,request_key),
 FOREIGN KEY(tenant_id,run_id) REFERENCES payroll_runs(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),
 FOREIGN KEY(tenant_id,created_by) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE TABLE payroll_payment_lines(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,batch_id uuid NOT NULL,employee_id uuid NOT NULL,employee_name varchar(250) NOT NULL,employee_code varchar(40) NOT NULL,
 legal_entity_id uuid NOT NULL,branch_id uuid NOT NULL,currency varchar(3) NOT NULL,expected_amount numeric(18,2) NOT NULL CHECK(expected_amount>=0),
 UNIQUE(tenant_id,id),UNIQUE(tenant_id,batch_id,id),UNIQUE(tenant_id,batch_id,employee_id),FOREIGN KEY(tenant_id,batch_id) REFERENCES payroll_payment_batches(tenant_id,id),
 FOREIGN KEY(tenant_id,employee_id) REFERENCES employees(tenant_id,id),FOREIGN KEY(tenant_id,legal_entity_id) REFERENCES legal_entities(tenant_id,id),FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id)
);
CREATE TABLE payroll_payment_events(
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,batch_id uuid NOT NULL,line_id uuid,request_key uuid NOT NULL,
 action varchar(20) NOT NULL CHECK(action IN('EXPORTED','PAID','FAILED')),amount numeric(18,2) NOT NULL CHECK(amount>=0),
 reference varchar(200) NOT NULL,evidence varchar(1000) NOT NULL,actor_id uuid NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 CHECK((action='EXPORTED' AND line_id IS NULL AND amount=0) OR (action='PAID' AND line_id IS NOT NULL AND amount>0) OR (action='FAILED' AND line_id IS NOT NULL AND amount=0)),
 UNIQUE(tenant_id,request_key),FOREIGN KEY(tenant_id,batch_id) REFERENCES payroll_payment_batches(tenant_id,id),
 FOREIGN KEY(tenant_id,batch_id,line_id) REFERENCES payroll_payment_lines(tenant_id,batch_id,id),FOREIGN KEY(tenant_id,actor_id) REFERENCES tenant_memberships(tenant_id,user_id)
);
CREATE UNIQUE INDEX payment_paid_reference_idx ON payroll_payment_events(tenant_id,line_id,reference) WHERE action='PAID';
DO $$ DECLARE tab text; BEGIN
 FOREACH tab IN ARRAY ARRAY['payroll_payment_batches','payroll_payment_lines'] LOOP
  EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY',tab);EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY',tab);
  EXECUTE format('CREATE POLICY payment_read ON %I FOR SELECT USING(authenticated_tenant(tenant_id) AND time_scope(tenant_id,NULL,legal_entity_id) AND (has_permission(tenant_id,''payroll.payment.view'') OR has_permission(tenant_id,''payroll.payment.reconcile'') OR has_permission(tenant_id,''payroll.payment.export'')))',tab);
  EXECUTE format('CREATE POLICY payment_insert ON %I FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND time_scope(tenant_id,NULL,legal_entity_id) AND has_permission(tenant_id,''payroll.payment.reconcile''))',tab);
  EXECUTE format('GRANT SELECT,INSERT ON %I TO hrerp_app',tab);
 END LOOP;
END $$;
ALTER TABLE payroll_payment_events ENABLE ROW LEVEL SECURITY;ALTER TABLE payroll_payment_events FORCE ROW LEVEL SECURITY;
CREATE POLICY payment_event_read ON payroll_payment_events FOR SELECT USING(EXISTS(SELECT 1 FROM payroll_payment_batches b WHERE b.tenant_id=payroll_payment_events.tenant_id AND b.id=batch_id));
CREATE POLICY payment_event_insert ON payroll_payment_events FOR INSERT WITH CHECK(authenticated_tenant(tenant_id) AND EXISTS(SELECT 1 FROM payroll_payment_batches b WHERE b.tenant_id=payroll_payment_events.tenant_id AND b.id=batch_id) AND ((action='EXPORTED' AND has_permission(tenant_id,'payroll.payment.export')) OR (action IN('PAID','FAILED') AND has_permission(tenant_id,'payroll.payment.reconcile'))));
GRANT SELECT,INSERT ON payroll_payment_events TO hrerp_app;
