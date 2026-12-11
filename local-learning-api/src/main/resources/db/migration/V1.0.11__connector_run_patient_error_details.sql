alter table connector_run_error_logs add column schema_node_id bigint;
alter table connector_run_error_logs add column source_column text;
alter table connector_run_error_logs add column given_value text;
alter table connector_run_error_logs add column error_kind varchar(32);
alter table connector_run_error_logs add constraint connector_run_error_logs_error_kind_check
    check (error_kind in ('NOT_ALLOWED_VALUE','REQUIRED','TYPE','DATE','MIN','MAX','MINLENGTH','MAXLENGTH','PATTERN','DUPLICATE_ATOMIC','OTHER'));
alter table connector_run add column patient_error_count bigint;
update connector_run r set patient_error_count = (
    select count(*) from connector_run_error_logs l
    where l.run_id = r.id and l.patient_id is not null and l.patient_id <> 'Unknown');
