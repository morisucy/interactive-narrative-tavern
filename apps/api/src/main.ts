import 'dotenv/config';
import 'reflect-metadata';
import compression from 'compression';
import { NestFactory } from '@nestjs/core';
import cookieParser from 'cookie-parser';
import helmet from 'helmet';
import { AppModule } from './app.module';
import { loadEnv } from './config/env';
import { PrismaService } from './prisma/prisma.service';
import { AllExceptionsFilter } from './common';

async function bootstrap() {
  const env = loadEnv();
  const app = await NestFactory.create(AppModule, {
    cors: {
      origin: [env.frontendUrl],
      credentials: true
    }
  });

  app.use(helmet());
  app.use(compression());

  app.use(cookieParser());
  app.useGlobalFilters(new AllExceptionsFilter());

  const prisma = app.get(PrismaService);
  await prisma.enableShutdownHooks(app);

  await app.listen(env.port);

  console.log(`API listening on http://localhost:${env.port}`);
}

bootstrap().catch((error) => {
  console.error('Failed to bootstrap API', error);
  process.exit(1);
});
