import { Body, Controller, Delete, ForbiddenException, Get, Headers, Param, Post, Res, UseGuards } from '@nestjs/common';
import type { Response } from 'express';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import type { CreateSessionDto } from './dto/create-session.dto';
import type { CreateTurnDto } from './dto/create-turn.dto';
import type { FinalizeSessionDto } from './dto/finalize-session.dto';
import type { GenerateTurnDto } from './dto/generate-turn.dto';
import { GameSessionsService } from './game-sessions.service';
import { QuotaGuard } from '../quota/quota.guard';
import { LlmService } from '../llm/llm.service';

@Controller('/api/sessions')
export class GameSessionsController {
  constructor(
    private readonly gameSessionsService: GameSessionsService,
    private readonly authService: AuthService,
    private readonly llmService: LlmService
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

  @Post('/:sessionId/generate-turn')
  @UseGuards(QuotaGuard)
  async generateTurn(
    @Param('sessionId') sessionId: string,
    @Body() body: GenerateTurnDto,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);
    return this.gameSessionsService.generateTurn(sessionId, body);
  }

  @Post('/:sessionId/generate-turn-stream')
  @UseGuards(QuotaGuard)
  async generateTurnStream(
    @Param('sessionId') sessionId: string,
    @Body() body: GenerateTurnDto,
    @Headers('authorization') authorization: string | undefined,
    @Res() res: Response
  ) {
    // Set SSE headers
    res.setHeader('Content-Type', 'text/event-stream');
    res.setHeader('Cache-Control', 'no-cache');
    res.setHeader('Connection', 'keep-alive');
    res.setHeader('X-Accel-Buffering', 'no');
    res.flushHeaders();

    // Set 120s timeout
    res.setTimeout(120_000);

    try {
      const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
      await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);

      const { messages, nextTurnNo, currentAttrs, userId } =
        await this.gameSessionsService.prepareGenerationContext(sessionId, {
          type: body.userActionType,
          text: body.userActionText
        });

      let fullContent = '';
      let hasError = false;

      const stream = this.llmService.streamChatCompletion({
        messages,
        temperature: 1.2,
        max_tokens: 2048,
        sessionId
      });

      for await (const event of stream) {
        if (event.type === 'chunk') {
          fullContent += event.data;
          res.write(`data: ${JSON.stringify({ type: 'chunk', data: event.data })}\n\n`);
        } else if (event.type === 'error') {
          hasError = true;
          res.write(`data: ${JSON.stringify({ type: 'error', data: { message: event.data } })}\n\n`);
          break;
        }
        // 'done' is handled below
      }

      if (!hasError && fullContent) {
        const turnData = await this.gameSessionsService.finalizeStreamTurn({
          sessionId,
          dto: body,
          fullContent,
          currentAttrs,
          nextTurnNo,
          userId
        });

        res.write(`data: ${JSON.stringify({ type: 'done', data: turnData })}\n\n`);
      } else if (!hasError) {
        res.write(`data: ${JSON.stringify({ type: 'error', data: { message: 'LLM returned empty content' } })}\n\n`);
      }
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : String(err);
      res.write(`data: ${JSON.stringify({ type: 'error', data: { message } })}\n\n`);
    } finally {
      res.end();
    }
  }

  @Delete('/:sessionId')
  async deleteSession(@Param('sessionId') sessionId: string, @Headers('authorization') authorization?: string) {
    const { user } = await this.authService.authenticateAccessToken(extractBearerToken(authorization));
    await this.gameSessionsService.assertSessionOwnership(sessionId, user.id);
    return this.gameSessionsService.deleteSession(sessionId);
  }
}
