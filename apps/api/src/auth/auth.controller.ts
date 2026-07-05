import { Body, Controller, Get, Headers, Post, Req } from '@nestjs/common';
import type { LoginDto } from './dto/login.dto';
import type { RefreshDto } from './dto/refresh.dto';
import type { RegisterDto } from './dto/register.dto';
import { AuthService } from './auth.service';
import { extractBearerToken } from './bearer-token';

@Controller('/api/auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Post('/register')
  register(@Body() body: RegisterDto, @Req() request: any) {
    return this.authService.register(body, extractRequestMeta(request));
  }

  @Post('/login')
  login(@Body() body: LoginDto, @Req() request: any) {
    return this.authService.login(body, extractRequestMeta(request));
  }

  @Post('/refresh')
  refresh(@Body() body: RefreshDto, @Req() request: any) {
    return this.authService.refresh(body.refreshToken, extractRequestMeta(request));
  }

  @Post('/logout')
  logout(@Headers('authorization') authorization?: string) {
    return this.authService.logout(extractBearerToken(authorization));
  }

  @Get('/me')
  getMe(@Headers('authorization') authorization?: string) {
    return this.authService.getMe(extractBearerToken(authorization));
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
