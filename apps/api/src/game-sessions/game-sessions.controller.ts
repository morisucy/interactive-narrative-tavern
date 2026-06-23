import { Body, Controller, Delete, ForbiddenException, Get, Headers, Param, Post } from '@nestjs/common';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import type { CreateSessionDto } from './dto/create-session.dto';
import type { CreateTurnDto } from './dto/create-turn.dto';
import type { FinalizeSessionDto } from './dto/finalize-session.dto';
import { GameSessionsService } from './game-sessions.service';

@Controller('/api/sessions')
export class GameSessionsController {
  constructor(
    private readonly gameSessionsService: GameSessionsService,
    private readonly authService: AuthService
  ) {}

  @Get('/user/:userId')
  async listSessions(@Param('userId') userId: string, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    if (user.id !== userId) {
      throw new ForbiddenException('You can only access your own sessions.');
    }

    return this.gameSessionsService.listUserSessions(userId);
  }

  @Get('/:sessionId')
  async getSession(@Param('sessionId') sessionId: string, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);
    return this.gameSessionsService.getSession(sessionId);
  }

  @Post()
  async createSession(@Body() body: CreateSessionDto, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    return this.gameSessionsService.createSession({
      ...body,
      userId: user.id
    });
  }

  @Post('/:sessionId/turns')
  async appendTurn(
    @Param('sessionId') sessionId: string,
    @Body() body: CreateTurnDto,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);
    return this.gameSessionsService.appendTurn(sessionId, body);
  }

  @Post('/:sessionId/finalize')
  async finalizeSession(
    @Param('sessionId') sessionId: string,
    @Body() body: FinalizeSessionDto,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);
    return this.gameSessionsService.finalizeSession(sessionId, body);
  }

  @Delete('/:sessionId')
  async deleteSession(@Param('sessionId') sessionId: string, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);
    return this.gameSessionsService.deleteSession(sessionId);
  }
}
