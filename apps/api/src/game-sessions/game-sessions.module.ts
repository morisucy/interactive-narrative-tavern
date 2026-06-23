import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { GameSessionsController } from './game-sessions.controller';
import { GameSessionsService } from './game-sessions.service';

@Module({
  imports: [AuthModule],
  controllers: [GameSessionsController],
  providers: [GameSessionsService],
  exports: [GameSessionsService]
})
export class GameSessionsModule {}
