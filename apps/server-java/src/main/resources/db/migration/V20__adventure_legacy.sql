CREATE TABLE "AdventureLegacy" (
  "id" TEXT NOT NULL,
  "accountId" TEXT NOT NULL,
  "predecessorAdventureId" TEXT NOT NULL,
  "successorAdventureId" TEXT NOT NULL,
  "commandId" TEXT NOT NULL,
  "requestHash" TEXT NOT NULL,
  "cycleNo" INTEGER NOT NULL,
  "sourceWorldRevisionId" TEXT NOT NULL,
  "targetWorldRevisionId" TEXT NOT NULL,
  "sourceRuleSet" TEXT NOT NULL,
  "targetRuleSet" TEXT NOT NULL,
  "derivedFactsJson" JSONB NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "AdventureLegacy_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "AdventureLegacy_accountId_fkey" FOREIGN KEY ("accountId") REFERENCES "User"("id") ON DELETE CASCADE,
  CONSTRAINT "AdventureLegacy_predecessorAdventureId_fkey" FOREIGN KEY ("predecessorAdventureId") REFERENCES "GameSession"("id") ON DELETE CASCADE,
  CONSTRAINT "AdventureLegacy_successorAdventureId_fkey" FOREIGN KEY ("successorAdventureId") REFERENCES "GameSession"("id") ON DELETE CASCADE,
  CONSTRAINT "AdventureLegacy_sourceWorldRevisionId_fkey" FOREIGN KEY ("sourceWorldRevisionId") REFERENCES "WorldRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "AdventureLegacy_targetWorldRevisionId_fkey" FOREIGN KEY ("targetWorldRevisionId") REFERENCES "WorldRevision"("id") ON DELETE RESTRICT,
  CONSTRAINT "AdventureLegacy_distinct_adventures" CHECK ("predecessorAdventureId" <> "successorAdventureId"),
  CONSTRAINT "AdventureLegacy_cycle_positive" CHECK ("cycleNo" >= 2)
);

CREATE UNIQUE INDEX "AdventureLegacy_predecessorAdventureId_key"
  ON "AdventureLegacy"("predecessorAdventureId");
CREATE UNIQUE INDEX "AdventureLegacy_successorAdventureId_key"
  ON "AdventureLegacy"("successorAdventureId");
CREATE UNIQUE INDEX "AdventureLegacy_predecessor_command_key"
  ON "AdventureLegacy"("predecessorAdventureId", "commandId");
CREATE INDEX "AdventureLegacy_account_created_idx"
  ON "AdventureLegacy"("accountId", "createdAt" DESC);

CREATE FUNCTION "reject_adventure_legacy_update"() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'Adventure Legacy facts are immutable';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER "AdventureLegacy_immutable" BEFORE UPDATE ON "AdventureLegacy"
  FOR EACH ROW EXECUTE FUNCTION "reject_adventure_legacy_update"();
