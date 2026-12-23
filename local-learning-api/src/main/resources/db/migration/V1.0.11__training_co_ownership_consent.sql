-- whether the site consented to be stored as a co-owner of the resulting model, hence losing anonymity
alter table federated_learning_request_cohort add column co_ownership_consent boolean not null default false;
