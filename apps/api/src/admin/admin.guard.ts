import { CanActivate, ExecutionContext, ForbiddenException, Injectable } from '@nestjs/common';
import type { Request } from 'express';
import { UserRole } from '@prisma/client';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';

@Injectable()
export class AdminGuard implements CanActivate {
  constructor(private readonly authService: AuthService) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const request = context.switchToHttp().getRequest<Request>();
    const authorization = request.headers.authorization;
    const accessToken = extractBearerToken(authorization);

    const { user } = await this.authService.authenticateAccessToken(accessToken);

    if (user.role !== UserRole.ADMIN) {
      throw new ForbiddenException('Admin access required.');
    }

    (request as Request & { user: typeof user }).user = user;
    return true;
  }
}
