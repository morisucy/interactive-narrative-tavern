import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { PrismaModule } from '../prisma/prisma.module';
import { QuotaGuard } from './quota.guard';
import { QuotaService } from './quota.service';

@Module({
  imports: [PrismaModule, AuthModule],
  providers: [QuotaService, QuotaGuard],
  exports: [QuotaService, QuotaGuard]
})
export class QuotaModule {}
