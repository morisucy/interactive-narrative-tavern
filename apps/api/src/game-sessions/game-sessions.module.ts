import { Module } from '@nestjs/common';
import { GameSessionsController } from './game-sessions.controller';

@Module({
  controllers: [GameSessionsController]
})
export class GameSessionsModule {}
