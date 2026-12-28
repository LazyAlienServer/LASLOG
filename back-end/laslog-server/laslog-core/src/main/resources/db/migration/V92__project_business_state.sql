ALTER TABLE laslog.projects
    ADD COLUMN project_type varchar(16),
    ADD COLUMN business_status varchar(16),
    ADD CONSTRAINT projects_business_state_consistent CHECK (
        (project_type IS NULL AND business_status IS NULL)
        OR (project_type IS NOT NULL AND business_status IS NOT NULL
            AND project_type IN ('LONG_TERM', 'ENGINEERING')
            AND business_status IN ('PREPARING', 'IN_PROGRESS', 'PAUSED', 'COMPLETED'))
    );

ALTER TABLE laslog.project_changes
    ADD COLUMN classified_type varchar(16),
    ADD COLUMN previous_business_status varchar(16),
    ADD COLUMN resulting_business_status varchar(16),
    ADD COLUMN classification_impact varchar(64),
    ADD COLUMN classification_impact_acknowledged boolean;
