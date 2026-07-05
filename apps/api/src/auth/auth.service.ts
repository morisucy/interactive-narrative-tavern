import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  HttpException,
  HttpStatus,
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
import { AuditService } from '../audit/audit.service';
import { PrismaService } from '../prisma/prisma.service';
import type { LoginDto } from './dto/login.dto';
import type { RegisterDto } from './dto/register.dto';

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
  // 登录失败锁定：key=email, value={ count, lockedUntil }
  private readonly loginAttempts = new Map<string, { count: number; lockedUntil: Date | null }>();
  private static readonly MAX_FAILED_ATTEMPTS = 5;
  private static readonly LOCK_DURATION_MS = 15 * 60 * 1000; // 15分钟

  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService
  ) {}

  async login(dto: LoginDto, requestMeta: RequestMeta) {
    this.checkLoginLockout(dto.email);

    try {
      const user = await this.loadUserByEmail(dto.email);
      this.assertCanAuthenticate(user, dto.password);

      // 登录成功，清除失败记录
      this.loginAttempts.delete(dto.email);

      await this.auditService.log({ action: 'USER_LOGIN', targetType: 'User', targetId: user.id, operatorUserId: user.id });
      return this.issueSession(user, requestMeta);
    } catch (err) {
      if (err instanceof UnauthorizedException) {
        this.recordFailedLogin(dto.email);
      }
      throw err;
    }
  }

  async register(dto: RegisterDto, requestMeta: RequestMeta) {
    this.validateRegisterDto(dto);

    const existing = await this.prisma.user.findUnique({ where: { email: dto.email } });
    if (existing) {
      throw new ConflictException('Email is already registered.');
    }

    const passwordHash = hashPassword(dto.password);

    const user = await this.prisma.$transaction(async (tx) => {
      const created = await tx.user.create({
        data: {
          email: dto.email,
          nickname: dto.nickname,
          passwordHash,
          role: 'USER',
          status: 'ACTIVE',
          registerSource: 'LOCAL'
        }
      });

      await tx.userAuthProvider.create({
        data: {
          userId: created.id,
          provider: 'LOCAL',
          providerUserId: dto.email
        }
      });

      await tx.playerProfile.create({
        data: {
          userId: created.id,
          displayName: dto.nickname
        }
      });

      return tx.user.findUniqueOrThrow({
        where: { id: created.id },
        include: buildAuthUserInclude()
      });
    });

    await this.auditService.log({ action: 'USER_REGISTER', targetType: 'User', targetId: user.id, operatorUserId: user.id });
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
    const { accessToken, refreshToken, accessTokenHash, refreshTokenHash, accessTokenExpiresAt, refreshTokenExpiresAt, expiresAt } = createSessionTokens();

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
        accessTokenExpiresAt,
        lastActiveAt: new Date()
      }
    });

    return this.buildAuthResponse(user, session.id, accessToken, refreshToken, expiresAt);
  }

  private async rotateSession(user: AuthenticatedUser, sessionId: string, requestMeta: RequestMeta) {
    const { accessToken, refreshToken, accessTokenHash, refreshTokenHash, accessTokenExpiresAt, refreshTokenExpiresAt, expiresAt } = createSessionTokens();

    const session = await this.prisma.authSession.update({
      where: {
        id: sessionId
      },
      data: {
        sessionTokenHash: accessTokenHash,
        refreshTokenHash,
        expiresAt,
        accessTokenExpiresAt,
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

    if (!session || session.status !== 'ACTIVE' || session.accessTokenExpiresAt <= new Date()) {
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

  private validateRegisterDto(dto: RegisterDto) {
    if (!dto.email || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(dto.email)) {
      throw new BadRequestException('Invalid email format.');
    }
    this.assertPasswordComplexity(dto.password);
    if (!dto.nickname || dto.nickname.length < 2 || dto.nickname.length > 30) {
      throw new BadRequestException('Nickname must be between 2 and 30 characters.');
    }
  }

  private assertPasswordComplexity(password: string) {
    const errors: string[] = [];
    if (!password || password.length < 8) {
      errors.push('at least 8 characters');
    }
    if (!/[A-Z]/.test(password)) {
      errors.push('at least 1 uppercase letter');
    }
    if (!/\d/.test(password)) {
      errors.push('at least 1 digit');
    }
    if (!/[!@#$%^&*]/.test(password)) {
      errors.push('at least 1 special character (!@#$%^&*)');
    }
    if (errors.length > 0) {
      throw new BadRequestException(`Password does not meet requirements: ${errors.join('; ')}.`);
    }
  }

  private checkLoginLockout(email: string) {
    const record = this.loginAttempts.get(email);
    if (!record) return;
    if (record.lockedUntil && record.lockedUntil > new Date()) {
      const remainingSec = Math.ceil((record.lockedUntil.getTime() - Date.now()) / 1000);
      throw new HttpException(`Too many failed attempts. Account locked for ${remainingSec} seconds.`, HttpStatus.TOO_MANY_REQUESTS);
    }
    // 锁定已过期，清除记录
    if (record.lockedUntil && record.lockedUntil <= new Date()) {
      this.loginAttempts.delete(email);
    }
  }

  private recordFailedLogin(email: string) {
    const record = this.loginAttempts.get(email) ?? { count: 0, lockedUntil: null };
    record.count += 1;
    if (record.count >= AuthService.MAX_FAILED_ATTEMPTS) {
      record.lockedUntil = new Date(Date.now() + AuthService.LOCK_DURATION_MS);
    }
    this.loginAttempts.set(email, record);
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

function hashPassword(password: string) {
  const salt = randomBytes(16).toString('hex');
  const digest = scryptSync(password, salt, 64).toString('hex');
  return `scrypt$${salt}$${digest}`;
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
  const accessTokenExpiresAt = new Date(Date.now() + 24 * 60 * 60 * 1000);   // 24 hours
  const refreshTokenExpiresAt = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000); // 7 days

  return {
    accessToken,
    refreshToken,
    accessTokenHash: hashToken(accessToken),
    refreshTokenHash: hashToken(refreshToken),
    accessTokenExpiresAt,
    refreshTokenExpiresAt,
    expiresAt: refreshTokenExpiresAt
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
