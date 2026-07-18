ALTER TABLE "CustomWorldUpload" ADD COLUMN "commandId" TEXT;
CREATE UNIQUE INDEX "CustomWorldUpload_owner_command_key"
  ON "CustomWorldUpload"("userId", "commandId")
  WHERE "commandId" IS NOT NULL;

CREATE UNIQUE INDEX "AssetObject_owner_checksum_key"
  ON "AssetObject"("ownerUserId", "checksum")
  WHERE "ownerUserId" IS NOT NULL AND "checksum" IS NOT NULL
    AND "objectKey" LIKE 'custom-worlds/%';
