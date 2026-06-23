import {
  ForbiddenException,
  Injectable,
  UnauthorizedException
} from '@nestjs/common';
import { createHash, randomBytes, scryptSync, timingSafeEqual } from 'node:crypto';
import type {
  FeatureFlag,
  Permission,
  PlayerProfile,
  Prisma,
  QuotaPlan,
  RoleDefinition,
  User,
  UserFeatureAssignment,
  UserRoleAssignment
} from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import type { LoginDto } from './dto/login.dto';

type AuthenticatedUser = User & {
  profile: PlayerProfile | null;
  roleAssignments: Array<
    UserRoleAssignment & {
      role: RoleDefinition & {
        rolePermissions: Array<{
          permission: Permission;
        }>;
      };
    }
  >;
  featureAssignments: Array<
    UserFeatureAssignment & {
      feature: FeatureFlag;
    }
  >;
  quotaPlans: Array<{
    id: string;
    effectiveFrom: Date;
    effectiveTo: Date | null;
    quotaPlan: QuotaPlan;
  }>;
};

@Injectable()
export class AuthService {
  constructor(private readonly prisma: PrismaService) {}

  async login(dto: LoginDto, requestMeta: RequestMeta) {
    const user = await this.loadUserByEmail(dto.email);
    this.assertCanAuthenticate(user, dto.password);
    return this.issueSession(user, requestMeta);
  }

  async refresh(refreshToken: string, requestMeta: RequestMeta) {
    const tokenHash = hashToken(refreshToken);
    const session = await this.prisma.authSession.findUnique({
      where: {
        refreshTokenHash: tokenHash
      }
    });

    if (!session || session.status !== 'ACTIVE' || session.expiresAt <= new Date()) {
      throw new UnauthorizedException('Refresh token is invalid or expired.');
    }

    const user = await this.loadUserById(session.userId);
    this.assertUserActive(user);

    return this.rotateSession(user, session.id, requestMeta);
  }

  async logout(accessToken: string) {
    const session = await this.resolveSessionFromAccessToken(accessToken);

    await this.prisma.authSession.update({
      where: {
        id: session.id
      },
      data: {
        status: 'REVOKED',
        lastActiveAt: new Date()
      }
    });

    return {
      ok: true
    };
  }

  async getMe(accessToken: string) {
    const { session, user } = await this.authenticateAccessToken(accessToken);
    const capabilities = await this.buildCapabilities(user);

    await this.prisma.authSession.update({
      where: {
        id: session.id
      },
      data: {
        lastActiveAt: new Date(),
        userAgent: session.userAgent
      }
    });

    return {
      authenticated: true,
      session: {
        sessionId: session.id,
        expiresAt: session.expiresAt,
        lastActiveAt: new Date()
      },
      user: formatUserPayload(user),
      capabilities
    };
  }

  async authenticateAccessToken(accessToken: string) {
    const session = await this.resolveSessionFromAccessToken(accessToken);
    const user = await this.loadUserById(session.userId);
    this.assertUserActive(user);

    return {
      session,
      user
    };
  }

  private async issueSession(user: AuthenticatedUser, requestMeta: RequestMeta) {
    const { accessToken, refreshToken, accessTokenHash, refreshTokenHash, expiresAt } = createSessionTokens();

    const session = await this.prisma.authSession.create({
      data: {
        userId: user.id,
        sessionTokenHash: accessTokenHash,
        refreshTokenHash,
        deviceInfo: {
          source: 'local-mvp-auth',
          ...requestMeta.deviceInfo
        },
        ipAddress: requestMeta.ipAddress,
        userAgent: requestMeta.userAgent,
        status: 'ACTIVE',
        expiresAt,
        lastActiveAt: new Date()
      }
    });

    return this.buildAuthResponse(user, session.id, accessToken, refreshToken, expiresAt);
  }

  private async rotateSession(user: AuthenticatedUser, sessionId: string, requestMeta: RequestMeta) {
    const { accessToken, refreshToken, accessTokenHash, refreshTokenHash, expiresAt } = createSessionTokens();

    const session = await this.prisma.authSession.update({
      where: {
        id: sessionId
      },
      data: {
        sessionTokenHash: accessTokenHash,
        refreshTokenHash,
        expiresAt,
        lastActiveAt: new Date(),
        ipAddress: requestMeta.ipAddress,
        userAgent: requestMeta.userAgent,
        deviceInfo: {
          source: 'local-mvp-auth',
          ...requestMeta.deviceInfo
        },
        status: 'ACTIVE'
      }
    });

    return this.buildAuthResponse(user, session.id, accessToken, refreshToken, expiresAt);
  }

  private async buildAuthResponse(
    user: AuthenticatedUser,
    sessionId: string,
    accessToken: string,
    refreshToken: string,
    expiresAt: Date
  ) {
    const capabilities = await this.buildCapabilities(user);

    return {
      accessToken,
      refreshToken,
      session: {
        sessionId,
        expiresAt
      },
      user: formatUserPayload(user),
      capabilities
    };
  }

  private async buildCapabilities(user: AuthenticatedUser) {
    const roleCodes = Array.from(
      new Set([
        user.role,
        ...user.roleAssignments.map((assignment) => assignment.role.code)
      ])
    ).sort();

    const permissionCodes = Array.from(
      new Set(
        user.roleAssignments.flatMap((assignment) =>
          assignment.role.rolePermissions.map((rolePermission) => rolePermission.permission.code)
        )
      )
    ).sort();

    const featureCatalog = await this.prisma.featureFlag.findMany({
      orderBy: [{ category: 'asc' }, { code: 'asc' }]
    });
    const assignedFeatureMap = new Map(
      user.featureAssignments.map((assignment) => [assignment.feature.code, assignment.enabled] as const)
    );

    const featureFlags = Object.fromEntries(
      featureCatalog.map((feature) => [feature.code, assignedFeatureMap.get(feature.code) ?? feature.defaultEnabled])
    );

    const currentQuotaAssignment = user.quotaPlans
      .filter((assignment) => assignment.effectiveFrom <= new Date())
      .sort((left, right) => right.effectiveFrom.getTime() - left.effectiveFrom.getTime())[0];

    const currentQuota = currentQuotaAssignment
      ? {
          planCode: currentQuotaAssignment.quotaPlan.code,
          planName: currentQuotaAssignment.quotaPlan.name,
          dailyTurnLimit: currentQuotaAssignment.quotaPlan.dailyTurnLimit,
          dailyTokenLimit: currentQuotaAssignment.quotaPlan.dailyTokenLimit,
          maxCharacterCount: currentQuotaAssignment.quotaPlan.maxCharacterCount,
          maxActiveSessionCount: currentQuotaAssignment.quotaPlan.maxActiveSessionCount,
          canUploadCustomWorld: currentQuotaAssignment.quotaPlan.canUploadCustomWorld,
          canUsePremiumModels: currentQuotaAssignment.quotaPlan.canUsePremiumModels,
          effectiveFrom: currentQuotaAssignment.effectiveFrom,
          effectiveTo: currentQuotaAssignment.effectiveTo
        }
      : null;

    const visibleMenus = await this.prisma.adminMenu.findMany({
      where: {
        isVisible: true
      },
      orderBy: [{ sortNo: 'asc' }, { createdAt: 'asc' }]
    });

    const menus =
      featureFlags['admin.portal'] === true
        ? visibleMenus
            .filter(
              (menu) =>
                !menu.requiredPermissionCode || permissionCodes.includes(menu.requiredPermissionCode)
            )
            .map((menu) => ({
              code: menu.code,
              name: menu.name,
              path: menu.path,
              icon: menu.icon,
              parentId: menu.parentId,
              menuType: menu.menuType,
              sortNo: menu.sortNo
            }))
        : [];

    return {
      roles: roleCodes,
      permissionCodes,
      featureFlags,
      enabledFeatures: Object.entries(featureFlags)
        .filter(([, enabled]) => enabled)
        .map(([code]) => code)
        .sort(),
      currentQuota,
      menus
    };
  }

  private async resolveSessionFromAccessToken(accessToken: string) {
    const tokenHash = hashToken(accessToken);
    const session = await this.prisma.authSession.findUnique({
      where: {
        sessionTokenHash: tokenHash
      }
    });

    if (!session || session.status !== 'ACTIVE' || session.expiresAt <= new Date()) {
      throw new UnauthorizedException('Access token is invalid or expired.');
    }

    return session;
  }

  private async loadUserByEmail(email: string) {
    const user = await this.prisma.user.findUnique({
      where: {
        email
      },
      include: buildAuthUserInclude()
    });

    if (!user) {
      throw new UnauthorizedException('Invalid email or password.');
    }

    return user;
  }

  private async loadUserById(userId: string) {
    const user = await this.prisma.user.findUnique({
      where: {
        id: userId
      },
      include: buildAuthUserInclude()
    });

    if (!user) {
      throw new UnauthorizedException('User does not exist.');
    }

    return user;
  }

  private assertCanAuthenticate(user: AuthenticatedUser, password: string) {
    this.assertUserActive(user);

    if (!user.passwordHash || !verifyPassword(password, user.passwordHash)) {
      throw new UnauthorizedException('Invalid email or password.');
    }
  }

  private assertUserActive(user: AuthenticatedUser) {
    if (user.status !== 'ACTIVE') {
      throw new ForbiddenException(`User status ${user.status} cannot sign in.`);
    }
  }
}

function buildAuthUserInclude() {
  return {
    profile: true,
    roleAssignments: {
      include: {
        role: {
          include: {
            rolePermissions: {
              include: {
                permission: true
              }
            }
          }
        }
      }
    },
    featureAssignments: {
      include: {
        feature: true
      }
    },
    quotaPlans: {
      where: {
        OR: [{ effectiveTo: null }, { effectiveTo: { gt: new Date() } }]
      },
      include: {
        quotaPlan: true
      }
    }
  } satisfies Prisma.UserInclude;
}

function formatUserPayload(user: AuthenticatedUser) {
  return {
    userId: user.id,
    email: user.email,
    nickname: user.nickname,
    role: user.role,
    status: user.status,
    profile: user.profile
      ? {
          displayName: user.profile.displayName,
          locale: user.profile.locale,
          timezone: user.profile.timezone
        }
      : null
  };
}

function verifyPassword(password: string, storedHash: string) {
  const [scheme, salt, expectedDigest] = storedHash.split('$');
  if (scheme !== 'scrypt' || !salt || !expectedDigest) {
    return false;
  }

  const actualDigest = scryptSync(password, salt, 64).toString('hex');
  return timingSafeEqual(Buffer.from(actualDigest, 'hex'), Buffer.from(expectedDigest, 'hex'));
}

function createSessionTokens() {
  const accessToken = randomBytes(32).toString('base64url');
  const refreshToken = randomBytes(48).toString('base64url');
  const expiresAt = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000);

  return {
    accessToken,
    refreshToken,
    accessTokenHash: hashToken(accessToken),
    refreshTokenHash: hashToken(refreshToken),
    expiresAt
  };
}

function hashToken(value: string) {
  return createHash('sha256').update(value).digest('hex');
}

interface RequestMeta {
  ipAddress?: string | null;
  userAgent?: string | null;
  deviceInfo?: Record<string, unknown>;
}
