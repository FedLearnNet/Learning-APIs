-- The federated communication engine a tool uses; null means FL-Net.
alter table federated_apps
    add column communication_engine varchar(20);

-- A Flower step's TLS material, generated when the step starts: its own CA and the SuperLink's certificate and key
-- signed by it. Null for every other step.
alter table execution_federation
    add column flower_ca_certificate TEXT,
    add column flower_superlink_certificate TEXT,
    add column flower_superlink_private_key TEXT;
