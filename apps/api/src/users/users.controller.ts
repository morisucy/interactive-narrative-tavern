import { Controller, ForbiddenException, Get, Headers, Param } from '@nestjs/common';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import { GameSessionsService } from '../game-sessions/game-sessions.service';

@Controller('/api/users')
export class UsersController {
  constructor(
    private readonly authService: AuthService,
    private readonly gameSessionsService: GameSessionsService
  ) {}

  @Get('/me')
  async getMe(@Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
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

  @Get('/:userId/saves')
  async listSaves(@Param('userId') userId: string, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    if (user.id !== userId) {
      throw new ForbiddenException('You can only view your own saves.');
    }

    return this.gameSessionsService.listUserSessions(userId);
  }
}
