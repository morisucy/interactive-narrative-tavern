import 'dotenv/config';
import { createHash, randomBytes, scryptSync } from 'node:crypto';
import { PrismaClient, type AssignmentSource, type FeatureCategory, type PermissionModule, type UserRole } from '@prisma/client';
import { seedOpsConsoleSampleData } from './seed-ops-console';

const prisma = new PrismaClient();

function hashPassword(password: string) {
  const salt = createHash('sha256').update(password).digest('hex').slice(0, 16) || randomBytes(8).toString('hex');
  const digest = scryptSync(password, salt, 64).toString('hex');
  return `scrypt$${salt}$${digest}`;
}

const roleSeeds = [
  { code: 'ADMIN', name: '超级管理员', description: '拥有系统全部管理权限', userRole: 'ADMIN' as UserRole },
  { code: 'TESTER', name: '测试账号', description: '拥有完整产品功能和受控后台只读能力', userRole: 'TESTER' as UserRole },
  { code: 'USER', name: '普通用户', description: '拥有基础玩家能力', userRole: 'USER' as UserRole }
];

const permissionSeeds: Array<{
  code: string;
  name: string;
  module: PermissionModule;
  description: string;
}> = [
  { code: 'auth.me.read', name: '查看当前登录态', module: 'AUTH', description: '读取当前用户的能力载荷和资料摘要' },
  { code: 'user.read', name: '查看用户列表', module: 'USER', description: '查看后台用户列表和详情' },
  { code: 'user.manage', name: '管理用户', module: 'USER', description: '编辑用户状态、资料与账号属性' },
  { code: 'role.read', name: '查看角色权限', module: 'USER', description: '查看角色、权限、绑定关系' },
  { code: 'role.manage', name: '管理角色权限', module: 'USER', description: '调整角色、权限和分配关系' },
  { code: 'feature.read', name: '查看功能开关', module: 'SYSTEM', description: '查看功能开关目录和分配结果' },
  { code: 'feature.manage', name: '管理功能开关', module: 'SYSTEM', description: '编辑用户功能开关和策略' },
  { code: 'quota.read', name: '查看配额', module: 'SYSTEM', description: '查看用户配额和套餐方案' },
  { code: 'quota.manage', name: '管理配额', module: 'SYSTEM', description: '编辑配额方案和用户绑定' },
  { code: 'game.play', name: '进行游戏', module: 'GAME', description: '进入玩家游戏流程并生成回合' },
  { code: 'game.session.read', name: '查看会话', module: 'GAME', description: '查看会话详情和回合记录' },
  { code: 'game.session.manage', name: '管理会话', module: 'GAME', description: '在后台终止、归档或导出会话' },
  { code: 'world.read', name: '查看世界模板', module: 'WORLD', description: '查看预设和自定义世界数据' },
  { code: 'world.manage', name: '管理世界模板', module: 'WORLD', description: '编辑世界模板、上下架和审核' },
  { code: 'moderation.read', name: '查看审核工作台', module: 'MODERATION', description: '查看审核案件和命中记录' },
  { code: 'moderation.manage', name: '处理审核案件', module: 'MODERATION', description: '处理内容审核、封禁和复核' },
  { code: 'ops.console.read', name: '查看运维控制台', module: 'OPS', description: '查看发布、流水线、部署记录' },
  { code: 'ops.deploy.trigger', name: '触发部署', module: 'OPS', description: '手动触发构建和部署动作' },
  { code: 'release.read', name: '查看版本记录', module: 'OPS', description: '查看版本、提交和部署对应关系' },
  { code: 'audit.read', name: '查看审计日志', module: 'SYSTEM', description: '查看高权限操作审计日志' }
];

const featureSeeds: Array<{
  code: string;
  name: string;
  category: FeatureCategory;
  defaultEnabled: boolean;
  description: string;
}> = [
  { code: 'gameplay.core', name: '基础冒险流程', category: 'GAMEPLAY', defaultEnabled: true, description: '允许进入基础冒险、创建角色和推进剧情' },
  { code: 'gameplay.custom-world', name: '自定义世界', category: 'CONTENT', defaultEnabled: false, description: '允许上传或生成自定义世界设定' },
  { code: 'gameplay.history-export', name: '存档导出', category: 'GAMEPLAY', defaultEnabled: false, description: '允许发起冒险存档导出任务' },
  { code: 'gameplay.premium-models', name: '高级模型', category: 'EXPERIMENT', defaultEnabled: false, description: '允许使用更高成本模型或实验模型' },
  { code: 'admin.portal', name: '后台管理入口', category: 'ADMIN', defaultEnabled: false, description: '允许访问后台管理面板' },
  { code: 'ops.console', name: '运维控制台', category: 'OPS', defaultEnabled: false, description: '允许访问流水线、版本和部署控制台' }
];

const quotaPlanSeeds = [
  {
    code: 'FREE',
    name: '基础免费版',
    description: '普通用户基础配额',
    dailyTurnLimit: 30,
    dailyTokenLimit: 60_000,
    maxCharacterCount: 3,
    maxActiveSessionCount: 5,
    canUploadCustomWorld: false,
    canUsePremiumModels: false
  },
  {
    code: 'TESTER_FULL',
    name: '测试全量版',
    description: '测试账号使用的高配额方案',
    dailyTurnLimit: 999,
    dailyTokenLimit: 3_000_000,
    maxCharacterCount: 99,
    maxActiveSessionCount: 99,
    canUploadCustomWorld: true,
    canUsePremiumModels: true
  },
  {
    code: 'ADMIN_FULL',
    name: '超管全量版',
    description: '管理员维护与验收使用的无限制方案',
    dailyTurnLimit: 9_999,
    dailyTokenLimit: 9_000_000,
    maxCharacterCount: 999,
    maxActiveSessionCount: 999,
    canUploadCustomWorld: true,
    canUsePremiumModels: true
  }
];

const accountSeeds = [
  {
    email: 'admin@example.com',
    nickname: 'admin',
    displayName: '系统超管',
    password: 'Admin123456!',
    roleCode: 'ADMIN',
    userRole: 'ADMIN' as UserRole,
    planCode: 'ADMIN_FULL',
    features: ['gameplay.core', 'gameplay.custom-world', 'gameplay.history-export', 'gameplay.premium-models', 'admin.portal', 'ops.console']
  },
  {
    email: 'tester@example.com',
    nickname: 'tester',
    displayName: '产品测试',
    password: 'Tester123456!',
    roleCode: 'TESTER',
    userRole: 'TESTER' as UserRole,
    planCode: 'TESTER_FULL',
    features: ['gameplay.core', 'gameplay.custom-world', 'gameplay.history-export', 'gameplay.premium-models', 'admin.portal', 'ops.console']
  },
  {
    email: 'user@example.com',
    nickname: 'user',
    displayName: '普通玩家',
    password: 'User123456!',
    roleCode: 'USER',
    userRole: 'USER' as UserRole,
    planCode: 'FREE',
    features: ['gameplay.core']
  }
];

async function upsertCurrentQuota(
  userId: string,
  planCode: string,
  assignmentSource: AssignmentSource,
  assignedById: string | null,
  effectiveFrom: Date
) {
  const quotaPlan = quotaPlanSeeds.find((plan) => plan.code === planCode);
  if (!quotaPlan) {
    throw new Error(`Unknown quota plan code: ${planCode}`);
  }

  const existingUserQuota = await prisma.userQuota.findFirst({
    where: {
      userId,
      planCode,
      effectiveTo: null
    }
  });

  if (existingUserQuota) {
    await prisma.userQuota.update({
      where: {
        id: existingUserQuota.id
      },
      data: {
        dailyTurnLimit: quotaPlan.dailyTurnLimit,
        dailyTokenLimit: quotaPlan.dailyTokenLimit,
        maxCharacterCount: quotaPlan.maxCharacterCount,
        maxActiveSessionCount: quotaPlan.maxActiveSessionCount,
        canUploadCustomWorld: quotaPlan.canUploadCustomWorld,
        canUsePremiumModels: quotaPlan.canUsePremiumModels,
        effectiveFrom
      }
    });
  } else {
    await prisma.userQuota.create({
      data: {
        userId,
        planCode,
        dailyTurnLimit: quotaPlan.dailyTurnLimit,
        dailyTokenLimit: quotaPlan.dailyTokenLimit,
        maxCharacterCount: quotaPlan.maxCharacterCount,
        maxActiveSessionCount: quotaPlan.maxActiveSessionCount,
        canUploadCustomWorld: quotaPlan.canUploadCustomWorld,
        canUsePremiumModels: quotaPlan.canUsePremiumModels,
        effectiveFrom
      }
    });
  }

  const quotaPlanRecord = await prisma.quotaPlan.findUniqueOrThrow({
    where: {
      code: planCode
    }
  });

  const existingPlanAssignment = await prisma.quotaPlanAssignment.findFirst({
    where: {
      userId,
      quotaPlanId: quotaPlanRecord.id,
      effectiveTo: null
    }
  });

  if (existingPlanAssignment) {
    await prisma.quotaPlanAssignment.update({
      where: {
        id: existingPlanAssignment.id
      },
      data: {
        assignedById,
        assignmentSource,
        effectiveFrom
      }
    });
  } else {
    await prisma.quotaPlanAssignment.create({
      data: {
        userId,
        quotaPlanId: quotaPlanRecord.id,
        assignedById,
        assignmentSource,
        effectiveFrom
      }
    });
  }
}

async function main() {
  const permissions = new Map<string, string>();
  const roles = new Map<string, string>();
  const features = new Map<string, string>();
  const now = new Date();

  for (const permissionSeed of permissionSeeds) {
    const permission = await prisma.permission.upsert({
      where: {
        code: permissionSeed.code
      },
      update: {
        name: permissionSeed.name,
        module: permissionSeed.module,
        description: permissionSeed.description
      },
      create: permissionSeed
    });
    permissions.set(permission.code, permission.id);
  }

  for (const roleSeed of roleSeeds) {
    const role = await prisma.roleDefinition.upsert({
      where: {
        code: roleSeed.code
      },
      update: {
        name: roleSeed.name,
        description: roleSeed.description,
        isSystem: true
      },
      create: {
        code: roleSeed.code,
        name: roleSeed.name,
        description: roleSeed.description,
        isSystem: true
      }
    });
    roles.set(role.code, role.id);
  }

  for (const featureSeed of featureSeeds) {
    const feature = await prisma.featureFlag.upsert({
      where: {
        code: featureSeed.code
      },
      update: {
        name: featureSeed.name,
        category: featureSeed.category,
        description: featureSeed.description,
        defaultEnabled: featureSeed.defaultEnabled
      },
      create: featureSeed
    });
    features.set(feature.code, feature.id);
  }

  for (const planSeed of quotaPlanSeeds) {
    await prisma.quotaPlan.upsert({
      where: {
        code: planSeed.code
      },
      update: {
        name: planSeed.name,
        description: planSeed.description,
        dailyTurnLimit: planSeed.dailyTurnLimit,
        dailyTokenLimit: planSeed.dailyTokenLimit,
        maxCharacterCount: planSeed.maxCharacterCount,
        maxActiveSessionCount: planSeed.maxActiveSessionCount,
        canUploadCustomWorld: planSeed.canUploadCustomWorld,
        canUsePremiumModels: planSeed.canUsePremiumModels
      },
      create: planSeed
    });
  }

  const rolePermissionMatrix: Record<string, string[]> = {
    ADMIN: permissionSeeds.map((permission) => permission.code),
    TESTER: [
      'auth.me.read',
      'user.read',
      'role.read',
      'feature.read',
      'quota.read',
      'game.play',
      'game.session.read',
      'world.read',
      'moderation.read',
      'ops.console.read',
      'release.read',
      'audit.read'
    ],
    USER: ['auth.me.read', 'game.play', 'game.session.read', 'world.read']
  };

  for (const [roleCode, permissionCodes] of Object.entries(rolePermissionMatrix)) {
    const roleId = roles.get(roleCode);
    if (!roleId) {
      throw new Error(`Missing role id for ${roleCode}`);
    }

    for (const permissionCode of permissionCodes) {
      const permissionId = permissions.get(permissionCode);
      if (!permissionId) {
        throw new Error(`Missing permission id for ${permissionCode}`);
      }

      await prisma.rolePermission.upsert({
        where: {
          roleId_permissionId: {
            roleId,
            permissionId
          }
        },
        update: {},
        create: {
          roleId,
          permissionId
        }
      });
    }
  }

  const seededUsers = new Map<string, string>();

  for (const accountSeed of accountSeeds) {
    const user = await prisma.user.upsert({
      where: {
        email: accountSeed.email
      },
      update: {
        nickname: accountSeed.nickname,
        passwordHash: hashPassword(accountSeed.password),
        role: accountSeed.userRole,
        status: 'ACTIVE',
        registerSource: 'ADMIN_CREATED',
        lastLoginAt: null,
        bannedReason: null
      },
      create: {
        email: accountSeed.email,
        nickname: accountSeed.nickname,
        passwordHash: hashPassword(accountSeed.password),
        role: accountSeed.userRole,
        status: 'ACTIVE',
        registerSource: 'ADMIN_CREATED'
      }
    });
    seededUsers.set(accountSeed.email, user.id);

    await prisma.playerProfile.upsert({
      where: {
        userId: user.id
      },
      update: {
        displayName: accountSeed.displayName,
        locale: 'zh-CN',
        timezone: 'Asia/Shanghai',
        preferencesJson: {
          seeded: true,
          source: 'seed-commercial-foundation'
        }
      },
      create: {
        userId: user.id,
        displayName: accountSeed.displayName,
        locale: 'zh-CN',
        timezone: 'Asia/Shanghai',
        preferencesJson: {
          seeded: true,
          source: 'seed-commercial-foundation'
        }
      }
    });

    await prisma.userAuthProvider.upsert({
      where: {
        provider_providerUserId: {
          provider: 'LOCAL',
          providerUserId: accountSeed.email
        }
      },
      update: {
        providerMetaJson: {
          seeded: true
        }
      },
      create: {
        userId: user.id,
        provider: 'LOCAL',
        providerUserId: accountSeed.email,
        providerMetaJson: {
          seeded: true
        }
      }
    });
  }

  const adminUserId = seededUsers.get('admin@example.com') ?? null;

  for (const accountSeed of accountSeeds) {
    const userId = seededUsers.get(accountSeed.email);
    const roleId = roles.get(accountSeed.roleCode);
    if (!userId || !roleId) {
      throw new Error(`Missing seeded role assignment for ${accountSeed.email}`);
    }

    await prisma.userRoleAssignment.upsert({
      where: {
        userId_roleId: {
          userId,
          roleId
        }
      },
      update: {
        assignedById: accountSeed.roleCode === 'ADMIN' ? null : adminUserId,
        assignmentSource: accountSeed.roleCode === 'ADMIN' ? 'SYSTEM' : 'ADMIN',
        assignedAt: now
      },
      create: {
        userId,
        roleId,
        assignedById: accountSeed.roleCode === 'ADMIN' ? null : adminUserId,
        assignmentSource: accountSeed.roleCode === 'ADMIN' ? 'SYSTEM' : 'ADMIN',
        assignedAt: now
      }
    });

    for (const featureCode of accountSeed.features) {
      const featureId = features.get(featureCode);
      if (!featureId) {
        throw new Error(`Missing feature id for ${featureCode}`);
      }

      await prisma.userFeatureAssignment.upsert({
        where: {
          userId_featureId: {
            userId,
            featureId
          }
        },
        update: {
          enabled: true,
          assignedById: accountSeed.roleCode === 'ADMIN' ? null : adminUserId,
          assignmentSource: accountSeed.roleCode === 'ADMIN' ? 'SYSTEM' : 'ADMIN',
          assignedAt: now
        },
        create: {
          userId,
          featureId,
          enabled: true,
          assignedById: accountSeed.roleCode === 'ADMIN' ? null : adminUserId,
          assignmentSource: accountSeed.roleCode === 'ADMIN' ? 'SYSTEM' : 'ADMIN',
          assignedAt: now
        }
      });
    }

    await upsertCurrentQuota(
      userId,
      accountSeed.planCode,
      accountSeed.roleCode === 'ADMIN' ? 'SYSTEM' : 'ADMIN',
      accountSeed.roleCode === 'ADMIN' ? null : adminUserId,
      now
    );
  }

  const dashboardMenu = await prisma.adminMenu.upsert({
    where: {
      code: 'dashboard'
    },
    update: {
      name: '仪表盘',
      path: '/admin/dashboard',
      icon: 'layout-dashboard',
      menuType: 'PAGE',
      sortNo: 10,
      requiredPermissionCode: 'auth.me.read',
      isVisible: true,
      createdById: adminUserId
    },
    create: {
      code: 'dashboard',
      name: '仪表盘',
      path: '/admin/dashboard',
      icon: 'layout-dashboard',
      menuType: 'PAGE',
      sortNo: 10,
      requiredPermissionCode: 'auth.me.read',
      isVisible: true,
      createdById: adminUserId
    }
  });

  const systemGroup = await prisma.adminMenu.upsert({
    where: {
      code: 'system'
    },
    update: {
      name: '系统管理',
      path: '/admin/system',
      icon: 'shield',
      menuType: 'GROUP',
      sortNo: 20,
      isVisible: true,
      createdById: adminUserId
    },
    create: {
      code: 'system',
      name: '系统管理',
      path: '/admin/system',
      icon: 'shield',
      menuType: 'GROUP',
      sortNo: 20,
      isVisible: true,
      createdById: adminUserId
    }
  });

  const contentGroup = await prisma.adminMenu.upsert({
    where: {
      code: 'content'
    },
    update: {
      name: '内容管理',
      path: '/admin/content',
      icon: 'book-open',
      menuType: 'GROUP',
      sortNo: 30,
      isVisible: true,
      createdById: adminUserId
    },
    create: {
      code: 'content',
      name: '内容管理',
      path: '/admin/content',
      icon: 'book-open',
      menuType: 'GROUP',
      sortNo: 30,
      isVisible: true,
      createdById: adminUserId
    }
  });

  const opsGroup = await prisma.adminMenu.upsert({
    where: {
      code: 'ops'
    },
    update: {
      name: '运维发布',
      path: '/admin/ops',
      icon: 'rocket',
      menuType: 'GROUP',
      sortNo: 40,
      isVisible: true,
      createdById: adminUserId
    },
    create: {
      code: 'ops',
      name: '运维发布',
      path: '/admin/ops',
      icon: 'rocket',
      menuType: 'GROUP',
      sortNo: 40,
      isVisible: true,
      createdById: adminUserId
    }
  });

  const menuSeeds = [
    { code: 'users', name: '用户管理', path: '/admin/users', icon: 'users', parentId: systemGroup.id, sortNo: 21, requiredPermissionCode: 'user.read' },
    { code: 'roles', name: '角色权限', path: '/admin/roles', icon: 'badge-check', parentId: systemGroup.id, sortNo: 22, requiredPermissionCode: 'role.read' },
    { code: 'features', name: '功能开关', path: '/admin/features', icon: 'toggle-right', parentId: systemGroup.id, sortNo: 23, requiredPermissionCode: 'feature.read' },
    { code: 'quotas', name: '配额方案', path: '/admin/quotas', icon: 'gauge', parentId: systemGroup.id, sortNo: 24, requiredPermissionCode: 'quota.read' },
    { code: 'worlds', name: '世界模板', path: '/admin/worlds', icon: 'map', parentId: contentGroup.id, sortNo: 31, requiredPermissionCode: 'world.read' },
    { code: 'sessions', name: '冒险会话', path: '/admin/sessions', icon: 'scroll-text', parentId: contentGroup.id, sortNo: 32, requiredPermissionCode: 'game.session.read' },
    { code: 'moderation', name: '审核工作台', path: '/admin/moderation', icon: 'shield-alert', parentId: contentGroup.id, sortNo: 33, requiredPermissionCode: 'moderation.read' },
    { code: 'ops-console', name: '流水线控制台', path: '/admin/ops/console', icon: 'workflow', parentId: opsGroup.id, sortNo: 41, requiredPermissionCode: 'ops.console.read' },
    { code: 'releases', name: '版本记录', path: '/admin/ops/releases', icon: 'git-branch', parentId: opsGroup.id, sortNo: 42, requiredPermissionCode: 'release.read' },
    { code: 'audit', name: '审计日志', path: '/admin/audit', icon: 'file-search', parentId: dashboardMenu.id, sortNo: 11, requiredPermissionCode: 'audit.read' }
  ];

  for (const menuSeed of menuSeeds) {
    await prisma.adminMenu.upsert({
      where: {
        code: menuSeed.code
      },
      update: {
        name: menuSeed.name,
        path: menuSeed.path,
        icon: menuSeed.icon,
        parentId: menuSeed.parentId,
        sortNo: menuSeed.sortNo,
        requiredPermissionCode: menuSeed.requiredPermissionCode,
        isVisible: true,
        createdById: adminUserId
      },
      create: {
        ...menuSeed,
        menuType: 'PAGE',
        isVisible: true,
        createdById: adminUserId
      }
    });
  }

  await seedOpsConsoleSampleData(prisma);

  console.log('Seeded commercial foundation data.');
}

main()
  .catch((error) => {
    console.error(error);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
