-- Pass 4B: the AI decision log becomes append-only in substance. The request row can never change; its human decision is a one-way PENDING_HUMAN_REVIEW ->
-- ACCEPTED|REJECTED|EDITED transition (recorded once, with who and when) enforced by the database, not only by the service. Rows are never deleted.
-- (TypeScript had no decision log at all: /api/exports/scrub-notes-ner called the model and returned the result with no audit; the Java log is a new safeguard.)

ALTER TABLE analytics_ai.ai_decision_audit_log
    ADD CONSTRAINT ai_decision_vocabulary CHECK (human_decision IN ('PENDING_HUMAN_REVIEW', 'ACCEPTED', 'REJECTED', 'EDITED')),
    ADD CONSTRAINT ai_decision_decided_consistent CHECK ((human_decision = 'PENDING_HUMAN_REVIEW') = (decided_by IS NULL AND decided_at IS NULL));

CREATE FUNCTION analytics_ai.ai_decision_seal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'analytics_ai.ai_decision_audit_log rows are never deleted' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF OLD.human_decision <> 'PENDING_HUMAN_REVIEW' THEN
        RAISE EXCEPTION 'the human decision on an AI request is final' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF (NEW.audit_id, NEW.tenant_id, NEW.facility_id, NEW.actor_id, NEW.model, NEW.request_hash, NEW.redaction_count, NEW.response_hash, NEW.created_at)
       IS DISTINCT FROM
       (OLD.audit_id, OLD.tenant_id, OLD.facility_id, OLD.actor_id, OLD.model, OLD.request_hash, OLD.redaction_count, OLD.response_hash, OLD.created_at) THEN
        RAISE EXCEPTION 'only the human decision of an AI request may be recorded' USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER ai_decision_seal BEFORE UPDATE OR DELETE ON analytics_ai.ai_decision_audit_log
    FOR EACH ROW EXECUTE FUNCTION analytics_ai.ai_decision_seal();
