import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { GameSessionsModule } from '../game-sessions/game-sessions.module';
import { PrismaModule } from '../prisma/prisma.module';
import { UploadsModule } from '../uploads/uploads.module';
import { UsersController } from './users.controller';
import { UsersService } from './users.service';

@Module({
  imports: [GameSessionsModule, AuthModule, PrismaModule, UploadsModule],
  controllers: [UsersController],
  providers: [UsersService]
})
export class UsersModule {}
