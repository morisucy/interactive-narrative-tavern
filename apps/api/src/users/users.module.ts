import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { GameSessionsModule } from '../game-sessions/game-sessions.module';
import { UsersController } from './users.controller';

@Module({
  imports: [GameSessionsModule, AuthModule],
  controllers: [UsersController]
})
export class UsersModule {}
