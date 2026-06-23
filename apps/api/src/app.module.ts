import { Module } from '@nestjs/common';
import { AuthModule } from './auth/auth.module';
import { DevUsersModule } from './dev-users/dev-users.module';
import { GameSessionsModule } from './game-sessions/game-sessions.module';
import { HealthModule } from './health/health.module';
import { OpsConsoleModule } from './ops-console/ops-console.module';
import { PrismaModule } from './prisma/prisma.module';
import { UsersModule } from './users/users.module';

@Module({
  imports: [PrismaModule, HealthModule, UsersModule, GameSessionsModule, OpsConsoleModule, DevUsersModule, AuthModule]
})
export class AppModule {}
