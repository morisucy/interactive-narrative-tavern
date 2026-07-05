import { Module } from '@nestjs/common';
import { PrismaModule } from '../prisma/prisma.module';
import { SessionCleanupService } from './session-cleanup.service';

@Module({
  imports: [PrismaModule],
  providers: [SessionCleanupService],
})
export class TasksModule {}
