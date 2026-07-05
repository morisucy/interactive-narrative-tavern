import 'dotenv/config';
import 'reflect-metadata';
import { NestFactory } from '@nestjs/core';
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
