CREATE TABLE "ClientApplication" (
  "id" TEXT NOT NULL,
  "code" TEXT NOT NULL,
  "name" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "ClientApplication_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "ClientApplication_code_key" ON "ClientApplication"("code");

CREATE TABLE "ClientMenu" (
  "id" TEXT NOT NULL,
  "clientApplicationId" TEXT NOT NULL,
  "code" TEXT NOT NULL,
  "name" TEXT NOT NULL,
  "path" TEXT NOT NULL,
  "icon" TEXT,
  "parentId" TEXT,
  "menuType" "AdminMenuType" NOT NULL,
  "sortNo" INTEGER NOT NULL,
  "requiredPermissionCode" TEXT,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "ClientMenu_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "ClientMenu_clientApplicationId_fkey"
    FOREIGN KEY ("clientApplicationId") REFERENCES "ClientApplication"("id") ON DELETE CASCADE,
  CONSTRAINT "ClientMenu_parentId_fkey"
    FOREIGN KEY ("parentId") REFERENCES "ClientMenu"("id") ON DELETE CASCADE,
  CONSTRAINT "ClientMenu_requiredPermissionCode_fkey"
    FOREIGN KEY ("requiredPermissionCode") REFERENCES "Permission"("code") ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "ClientMenu_clientApplicationId_code_key"
  ON "ClientMenu"("clientApplicationId", "code");

CREATE TABLE "RoleMenuGrant" (
  "id" TEXT NOT NULL,
  "roleId" TEXT NOT NULL,
  "menuId" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "RoleMenuGrant_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "RoleMenuGrant_roleId_fkey"
    FOREIGN KEY ("roleId") REFERENCES "RoleDefinition"("id") ON DELETE CASCADE,
  CONSTRAINT "RoleMenuGrant_menuId_fkey"
    FOREIGN KEY ("menuId") REFERENCES "ClientMenu"("id") ON DELETE CASCADE
);
CREATE UNIQUE INDEX "RoleMenuGrant_roleId_menuId_key" ON "RoleMenuGrant"("roleId", "menuId");

CREATE TABLE "RoleTemplate" (
  "id" TEXT NOT NULL,
  "code" TEXT NOT NULL,
  "name" TEXT NOT NULL,
  "description" TEXT,
  "createdAt" TIMESTAMP(3) NOT NULL,
  "updatedAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "RoleTemplate_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "RoleTemplate_code_key" ON "RoleTemplate"("code");

CREATE TABLE "RoleTemplatePermission" (
  "id" TEXT NOT NULL,
  "roleTemplateId" TEXT NOT NULL,
  "permissionId" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "RoleTemplatePermission_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "RoleTemplatePermission_roleTemplateId_fkey"
    FOREIGN KEY ("roleTemplateId") REFERENCES "RoleTemplate"("id") ON DELETE CASCADE,
  CONSTRAINT "RoleTemplatePermission_permissionId_fkey"
    FOREIGN KEY ("permissionId") REFERENCES "Permission"("id") ON DELETE CASCADE
);
CREATE UNIQUE INDEX "RoleTemplatePermission_template_permission_key"
  ON "RoleTemplatePermission"("roleTemplateId", "permissionId");

CREATE TABLE "RoleTemplateMenuGrant" (
  "id" TEXT NOT NULL,
  "roleTemplateId" TEXT NOT NULL,
  "menuId" TEXT NOT NULL,
  "createdAt" TIMESTAMP(3) NOT NULL,
  CONSTRAINT "RoleTemplateMenuGrant_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "RoleTemplateMenuGrant_roleTemplateId_fkey"
    FOREIGN KEY ("roleTemplateId") REFERENCES "RoleTemplate"("id") ON DELETE CASCADE,
  CONSTRAINT "RoleTemplateMenuGrant_menuId_fkey"
    FOREIGN KEY ("menuId") REFERENCES "ClientMenu"("id") ON DELETE CASCADE
);
CREATE UNIQUE INDEX "RoleTemplateMenuGrant_template_menu_key"
  ON "RoleTemplateMenuGrant"("roleTemplateId", "menuId");

INSERT INTO "ClientApplication" ("id", "code", "name", "createdAt", "updatedAt") VALUES
  ('client-player-web', 'PLAYER_WEB', 'Player Web', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('client-admin-console', 'ADMIN_CONSOLE', 'Admin Console', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "ClientMenu" (
  "id", "clientApplicationId", "code", "name", "path", "icon", "parentId", "menuType",
  "sortNo", "requiredPermissionCode", "createdAt", "updatedAt"
) VALUES
  ('client-menu-player-adventures', 'client-player-web', 'adventures', '冒险', '/', 'book-open', NULL, 'PAGE', 10, 'game.play', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('client-menu-player-account', 'client-player-web', 'account', '账号', '/account', 'user', NULL, 'PAGE', 20, 'auth.me.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('client-menu-admin-overview', 'client-admin-console', 'overview', '总览', '/', 'layout-dashboard', NULL, 'PAGE', 10, 'ops.console.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('client-menu-admin-accounts', 'client-admin-console', 'accounts', '账号管理', '/accounts', 'users', NULL, 'PAGE', 20, 'account.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('client-menu-admin-adventures', 'client-admin-console', 'adventures', '冒险观察', '/adventures', 'book-open', NULL, 'PAGE', 30, 'game.session.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('client-menu-admin-operations', 'client-admin-console', 'operations', '运维入口', '/operations', 'activity', NULL, 'PAGE', 40, 'ops.console.read', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
SELECT 'rmg-user-' || m."id", 'role-user', m."id", CURRENT_TIMESTAMP
FROM "ClientMenu" m
WHERE m."clientApplicationId" = 'client-player-web';

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
SELECT 'rmg-tester-' || m."id", 'role-tester', m."id", CURRENT_TIMESTAMP
FROM "ClientMenu" m
WHERE m."clientApplicationId" = 'client-player-web'
  OR m."code" IN ('overview', 'operations');

INSERT INTO "RoleMenuGrant" ("id", "roleId", "menuId", "createdAt")
SELECT 'rmg-admin-' || m."id", 'role-admin', m."id", CURRENT_TIMESTAMP
FROM "ClientMenu" m;

INSERT INTO "RoleTemplate" ("id", "code", "name", "description", "createdAt", "updatedAt") VALUES
  ('role-template-player', 'PLAYER_BASELINE', '基础玩家', '基础玩家权限与 Player Web 菜单起点', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('role-template-support', 'SUPPORT', '玩家支持', '账号支持与 Adventure 只读起点', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('role-template-administrator', 'ADMINISTRATOR', '管理员', '全量产品管理权限起点', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-player-' || p."code", 'role-template-player', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
WHERE p."code" IN (
  'account.profile.update', 'auth.me.read', 'auth.session.revoke.self', 'game.play',
  'game.session.read', 'quota.usage.read', 'world.read'
);

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-support-' || p."code", 'role-template-support', p."id", CURRENT_TIMESTAMP
FROM "Permission" p
WHERE p."code" IN ('account.read', 'account.manage', 'game.session.read', 'audit.read');

INSERT INTO "RoleTemplatePermission" ("id", "roleTemplateId", "permissionId", "createdAt")
SELECT 'rtp-admin-' || p."code", 'role-template-administrator', p."id", CURRENT_TIMESTAMP
FROM "Permission" p;

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt")
SELECT 'rtmg-player-' || m."id", 'role-template-player', m."id", CURRENT_TIMESTAMP
FROM "ClientMenu" m WHERE m."clientApplicationId" = 'client-player-web';

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt")
SELECT 'rtmg-support-' || m."id", 'role-template-support', m."id", CURRENT_TIMESTAMP
FROM "ClientMenu" m WHERE m."code" IN ('accounts', 'adventures');

INSERT INTO "RoleTemplateMenuGrant" ("id", "roleTemplateId", "menuId", "createdAt")
SELECT 'rtmg-admin-' || m."id", 'role-template-administrator', m."id", CURRENT_TIMESTAMP
FROM "ClientMenu" m WHERE m."clientApplicationId" = 'client-admin-console';
