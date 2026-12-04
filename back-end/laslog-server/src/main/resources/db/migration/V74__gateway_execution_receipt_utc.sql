-- Receipt order is established by the owning transition and exact evidence, not UTC chronology.
DO $$
DECLARE previous_constraint name;
BEGIN
    SELECT conname INTO STRICT previous_constraint
    FROM pg_constraint
    WHERE conrelid='laslog.gateway_execution_commands'::regclass AND contype='c'
      AND strpos(pg_get_constraintdef(oid),'applied_at >= created_at')>0;
    EXECUTE format('ALTER TABLE laslog.gateway_execution_commands DROP CONSTRAINT %I',previous_constraint);
END $$;

ALTER TABLE laslog.gateway_execution_commands ADD CONSTRAINT gateway_execution_receipt_state_check CHECK(
    (state='PENDING' AND outcome IS NULL AND applied_at IS NULL)
    OR (state='APPLIED' AND outcome IS NOT NULL AND outcome IN('FENCED','PHYSICAL_CLOSED','NATIVE_CLOSED') AND applied_at IS NOT NULL)
);
