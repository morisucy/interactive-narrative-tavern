import { Injectable, Logger, NestMiddleware } from '@nestjs/common';
import { Request, Response, NextFunction } from 'express';
import crypto from 'node:crypto';

@Injectable()
export class RequestLoggerMiddleware implements NestMiddleware {
  private readonly logger = new Logger('HTTP');

  use(req: Request, res: Response, next: NextFunction) {
    const start = Date.now();
    const traceId =
      (req.headers['x-trace-id'] as string | undefined) ?? crypto.randomUUID();

    req.headers['x-trace-id'] = traceId;
    res.setHeader('X-Trace-Id', traceId);

    res.on('finish', () => {
      const durationMs = Date.now() - start;
      this.logger.log(
        `${req.method} ${req.originalUrl} ${res.statusCode} ${durationMs}ms [${traceId}]`,
      );
    });

    next();
  }
}
