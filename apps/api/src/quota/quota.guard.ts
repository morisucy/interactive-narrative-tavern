import { CanActivate, ExecutionContext, HttpException, Injectable } from '@nestjs/common';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import { QuotaService } from './quota.service';

@Injectable()
export class QuotaGuard implements CanActivate {
  constructor(
    private readonly quotaService: QuotaService,
    private readonly authService: AuthService
  ) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const request = context.switchToHttp().getRequest();
    const authorization: string | undefined = request.headers['authorization'];

    const token = extractBearerToken(authorization);
    const { user } = await this.authService.authenticateAccessToken(token);

    const result = await this.quotaService.checkQuota(user.id);

    if (!result.allowed) {
      throw new HttpException(
        {
          code: 'RATE_LIMITED',
          message: '今日配额已用尽，请明天再试或升级配额计划。',
          details: { remaining: result.remaining }
        },
        429
      );
    }

    // 将 userId 挂载到 request 上，供后续使用
    request.quotaUserId = user.id;

    return true;
  }
}
