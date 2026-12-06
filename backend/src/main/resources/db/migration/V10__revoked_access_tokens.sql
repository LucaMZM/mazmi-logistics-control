create table revoked_access_tokens (
    fingerprint varchar(64) primary key,
    expires_at timestamptz not null
);

create index idx_revoked_access_tokens_expiry on revoked_access_tokens(expires_at);
