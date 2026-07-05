import {
  Controller,
  ForbiddenException,
  Get,
  Headers,
  Query
} from '@nestjs/common';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import { AuditService } from './audit.service';

@Controller('/api/audit-logs')
export class AuditController {
  constructor(
    private readonly auditService: AuditService,
    private readonly authService: AuthService
  ) {}

  @Get()
  async listLogs(
    @Headers('authorization') authorization?: string,
    @Query('operatorUserId') operatorUserId?: string,
    @Query('targetType') targetType?: string,
    @Query('action') action?: string,
    @Query('from') from?: string,
    @Query('to') to?: string,
    @Query('page') page?: string,
    @Query('limit') limit?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(
      extractBearerToken(authorization)
    );

    if (user.role !== 'ADMIN') {
      throw new ForbiddenException('Admin access required.');
    }

    return this.auditService.query({
      operatorUserId: operatorUserId || undefined,
      targetType: targetType || undefined,
      action: action || undefined,
      from: from ? new Date(from) : undefined,
      to: to ? new Date(to) : undefined,
      page: page ? Number(page) : undefined,
      limit: limit ? Number(limit) : undefined
    });
  }
}
