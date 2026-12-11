-- platform account a clinic accepted the training with, so it gets access to the trained model;
-- never sent to the project members, they only see the random clinic id
alter table execution_participant add column keycloak_id varchar(255);
