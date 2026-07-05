import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { PrismaModule } from '../prisma/prisma.module';
import { WorldTemplatesController } from './world-templates.controller';
import { WorldTemplatesService } from './world-templates.service';

@Module({
  imports: [PrismaModule, AuthModule],
  controllers: [WorldTemplatesController],
  providers: [WorldTemplatesService],
  exports: [WorldTemplatesService]
})
export class WorldTemplatesModule {}
