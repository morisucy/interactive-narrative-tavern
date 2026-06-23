import { UnauthorizedException } from '@nestjs/common';

export function extractBearerToken(authorization?: string) {
  if (!authorization?.startsWith('Bearer ')) {
    throw new UnauthorizedException('Missing Bearer token.');
  }

  return authorization.slice('Bearer '.length).trim();
}
