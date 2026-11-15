-- W5 PR2 (D1081): the generic maker-checker guard, reused by every approval table (clinic tariffs V36602, pay V36620, platform commercial settings V36640).
-- It lives in the platform schema and has no dependency on any other module, so a database that migrates only some modules still has it.
--    The table must have: status, maker, checker, decided_at, decision_note, applied_ref. Everything else is frozen once the row exists.
CREATE FUNCTION platform.approval_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE frozen text[] := ARRAY['status', 'checker', 'decided_at', 'decision_note', 'applied_ref'];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'approval records are never deleted' USING ERRCODE = '23514';
    ELSIF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'draft' OR NEW.checker IS NOT NULL OR NEW.decided_at IS NOT NULL THEN
            RAISE EXCEPTION 'a change starts as a draft with no decision' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;
    IF (to_jsonb(OLD) - frozen) IS DISTINCT FROM (to_jsonb(NEW) - frozen) THEN
        RAISE EXCEPTION 'a proposed change cannot be edited; withdraw it and propose a new one' USING ERRCODE = '23514';
    END IF;
    IF OLD.status <> 'draft' THEN
        RAISE EXCEPTION 'a decided change is final' USING ERRCODE = '23514';
    END IF;
    IF NEW.status NOT IN ('approved', 'rejected') THEN
        RAISE EXCEPTION 'a draft can only be approved or rejected' USING ERRCODE = '23514';
    END IF;
    IF NEW.checker IS NULL OR NEW.decided_at IS NULL THEN
        RAISE EXCEPTION 'a decision records who decided and when' USING ERRCODE = '23514';
    END IF;
    IF NEW.checker = NEW.maker THEN
        RAISE EXCEPTION 'the person who proposed a change cannot decide it (maker-checker)' USING ERRCODE = '23514';
    END IF;
    IF NEW.status = 'rejected' AND (NEW.decision_note IS NULL OR btrim(NEW.decision_note) = '') THEN
        RAISE EXCEPTION 'a rejection needs a reason' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;

