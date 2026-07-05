import {
  Body,
  Controller,
  ForbiddenException,
  Get,
  Headers,
  Param,
  Patch,
  Post,
  Query,
  UploadedFile,
  UseInterceptors
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import { GameSessionsService } from '../game-sessions/game-sessions.service';
import type { UpdateProfileDto } from './dto/update-profile.dto';
import type { AvatarFile } from './users.service';
import { UsersService } from './users.service';

@Controller('/api/users')
export class UsersController {
  constructor(
    private readonly authService: AuthService,
    private readonly gameSessionsService: GameSessionsService,
    private readonly usersService: UsersService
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

  @Patch('/me')
  async updateProfile(@Body() body: UpdateProfileDto, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    const updated = await this.usersService.updateProfile(user.id, body);
    return {
      userId: updated.id,
      email: updated.email,
      nickname: updated.nickname,
      role: updated.role,
      status: updated.status,
      profile: updated.profile
        ? {
            displayName: updated.profile.displayName,
            locale: updated.profile.locale,
            timezone: updated.profile.timezone,
            avatarUrl: updated.profile.avatarUrl
          }
        : null
    };
  }

  @Post('/me/avatar')
  @UseInterceptors(FileInterceptor('file'))
  async uploadAvatar(
    @UploadedFile() file: AvatarFile,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    return this.usersService.uploadAvatar(user.id, file);
  }

  @Get('/me/usage')
  async getMyUsage(@Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    return this.usersService.getTodayUsage(user.id);
  }

  @Get('/:userId/saves')
  async listSaves(
    @Param('userId') userId: string,
    @Query('page') page?: string,
    @Query('limit') limit?: string,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    if (user.id !== userId) {
      throw new ForbiddenException('You can only view your own saves.');
    }

    return this.gameSessionsService.listUserSessions(userId, {
      page: page ? parseInt(page, 10) : undefined,
      limit: limit ? parseInt(limit, 10) : undefined
    });
  }
}
