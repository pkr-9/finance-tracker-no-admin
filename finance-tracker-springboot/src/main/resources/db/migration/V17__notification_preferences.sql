-- M17 preference foundation. Delivery and public support follow in subsequent migrations.
CREATE TABLE notification_preferences (
    user_id uuid PRIMARY KEY REFERENCES identity_users(id),
    in_app_optional boolean NOT NULL DEFAULT true,
    email_digest boolean NOT NULL DEFAULT false,
    digest_local_time varchar(5) NOT NULL DEFAULT '09:00'
        CHECK(digest_local_time ~ '^([01][0-9]|2[0-3]):[0-5][0-9]$'),
    timezone varchar(64) NOT NULL,
    version bigint NOT NULL DEFAULT 1 CHECK(version > 0),
    updated_at timestamptz NOT NULL DEFAULT current_timestamp
);
