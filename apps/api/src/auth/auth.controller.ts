import { Body, Controller, Get, Headers, Post, Req, Res, UnauthorizedException } from '@nestjs/common';
import type { Response } from 'express';
import type { LoginDto } from './dto/login.dto';
import type { RegisterDto } from './dto/register.dto';
import { AuthService } from './auth.service';
import { extractBearerToken } from './bearer-token';

const REFRESH_COOKIE_OPTIONS = {
  httpOnly: true,
  secure: process.env.NODE_ENV === 'production',
  sameSite: 'strict' as const,
  path: '/api/auth',
  maxAge: 7 * 24 * 60 * 60 * 1000 // 7天
};

@Controller('/api/auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Post('/register')
  async register(@Body() body: RegisterDto, @Req() request: any, @Res({ passthrough: true }) res: Response) {
    const result = await this.authService.register(body, extractRequestMeta(request));
    this.setRefreshCookie(res, result.refreshToken);
    return this.stripRefreshToken(result);
  }

  @Post('/login')
  async login(@Body() body: LoginDto, @Req() request: any, @Res({ passthrough: true }) res: Response) {
    const result = await this.authService.login(body, extractRequestMeta(request));
    this.setRefreshCookie(res, result.refreshToken);
    return this.stripRefreshToken(result);
  }

  @Post('/refresh')
  async refresh(@Req() req: any, @Res({ passthrough: true }) res: Response) {
    const refreshToken = req.cookies?.['refresh_token'];
    if (!refreshToken) throw new UnauthorizedException('No refresh token');

    const result = await this.authService.refresh(refreshToken, extractRequestMeta(req));
    this.setRefreshCookie(res, result.refreshToken);
    return this.stripRefreshToken(result);
  }

  @Post('/logout')
  async logout(
    @Headers('authorization') authorization: string | undefined,
    @Res({ passthrough: true }) res: Response
  ) {
    const result = await this.authService.logout(extractBearerToken(authorization));
    res.clearCookie('refresh_token', { path: '/api/auth' });
    return result;
  }

  @Get('/me')
  getMe(@Headers('authorization') authorization?: string) {
    return this.authService.getMe(extractBearerToken(authorization));
  }

  private setRefreshCookie(res: Response, refreshToken: string) {
    res.cookie('refresh_token', refreshToken, REFRESH_COOKIE_OPTIONS);
  }

  private stripRefreshToken(result: Record<string, unknown>) {
    const { refreshToken: _rt, ...rest } = result;
    return rest;
  }
}

function extractRequestMeta(request: any) {
  return {
    ipAddress: request?.ip ?? request?.socket?.remoteAddress ?? null,
    userAgent: request?.headers?.['user-agent'] ?? null,
    deviceInfo: {
      host: request?.hostname ?? null,
      origin: request?.headers?.origin ?? null
    }
  };
}
