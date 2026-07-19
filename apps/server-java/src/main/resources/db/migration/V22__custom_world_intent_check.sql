-- V17 added CUSTOM_WORLD to "GenerationAttempt_kind_check" but left the
-- "GenerationAttempt_intent_check" branches at OPENING/CHOICE/FREE_TEXT only, so
-- every model-backed custom-World attempt (which carries no player-intent
-- columns) violated the check and failed with a 500 before any model call.
-- A CUSTOM_WORLD attempt has no intent type, choice, or free text.
ALTER TABLE "GenerationAttempt" DROP CONSTRAINT "GenerationAttempt_intent_check";
ALTER TABLE "GenerationAttempt" ADD CONSTRAINT "GenerationAttempt_intent_check"
  CHECK (
    ("kind" = 'OPENING' AND "intentType" IS NULL AND "choiceId" IS NULL AND "freeText" IS NULL)
    OR ("kind" = 'CHOICE' AND "intentType" = 'CHOICE' AND "choiceId" IS NOT NULL AND "freeText" IS NULL)
    OR ("kind" = 'FREE_TEXT' AND "intentType" = 'FREE_TEXT' AND "choiceId" IS NULL AND "freeText" IS NOT NULL)
    OR ("kind" = 'CUSTOM_WORLD' AND "intentType" IS NULL AND "choiceId" IS NULL AND "freeText" IS NULL)
  );
