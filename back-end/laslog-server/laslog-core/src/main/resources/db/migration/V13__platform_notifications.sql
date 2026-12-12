CREATE TABLE laslog.platform_notifications (
    notification_id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    recipient_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    kind varchar(48) NOT NULL,
    created_at timestamptz NOT NULL,
    read_at timestamptz,
    UNIQUE(event_id,recipient_id)
);
CREATE INDEX platform_notifications_recipient_time ON laslog.platform_notifications(recipient_id,created_at DESC,notification_id DESC);
CREATE INDEX platform_notifications_pending_outbox ON laslog.platform_notification_outbox(created_at,event_id,recipient_id) WHERE state='PENDING';
COMMENT ON TABLE laslog.platform_notifications IS 'Safe in-app notification facts; body is derived from a fixed kind and never copies audit reason or protected data.';
