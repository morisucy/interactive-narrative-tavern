import { MiddlewareConsumer, Module, NestModule } from '@nestjs/common';
import { APP_GUARD } from '@nestjs/core';
import { ScheduleModule } from '@nestjs/schedule';
import { ThrottlerGuard, ThrottlerModule } from '@nestjs/throttler';
import { AdminModule } from './admin/admin.module';
import { AuditModule } from './audit/audit.module';
import { AuthModule } from './auth/auth.module';
import { RequestLoggerMiddleware } from './common';
import { DevUsersModule } from './dev-users/dev-users.module';
import { GameSessionsModule } from './game-sessions/game-sessions.module';
import { HealthModule } from './health/health.module';
import { LlmModule } from './llm/llm.module';
import { OpsConsoleModule } from './ops-console/ops-console.module';
import { PrismaModule } from './prisma/prisma.module';
import { QuotaModule } from './quota/quota.module';
import { RedisModule } from './redis/redis.module';
import { TasksModule } from './tasks/tasks.module';
import { UploadsModule } from './uploads/uploads.module';
import { UsersModule } from './users/users.module';
import { WorldTemplatesModule } from './world-templates/world-templates.module';

@Module({
  imports: [ScheduleModule.forRoot(), ThrottlerModule.forRoot([{
    ttl: 60000,
    limit: 60
  }]), PrismaModule, RedisModule, HealthModule, UsersModule, GameSessionsModule, OpsConsoleModule, DevUsersModule, AuthModule, AdminModule, TasksModule, LlmModule, QuotaModule, WorldTemplatesModule, UploadsModule, AuditModule],
  providers: [
    {
      provide: APP_GUARD,
      useClass: ThrottlerGuard,
    },
  ]
})
export class AppModule implements NestModule {
  configure(consumer: MiddlewareConsumer) {
    consumer.apply(RequestLoggerMiddleware).forRoutes('*');
  }
}
