import { Injectable, Logger } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { PrismaService } from '../prisma/prisma.service';

@Injectable()
export class SessionCleanupService {
  private readonly logger = new Logger(SessionCleanupService.name);

  constructor(private prisma: PrismaService) {}

  @Cron(CronExpression.EVERY_HOUR)
  async handleSessionCleanup() {
    const threshold = new Date();
    threshold.setHours(threshold.getHours() - 72);

    const result = await this.prisma.gameSession.updateMany({
      where: {
        status: 'ACTIVE',
        updatedAt: { lt: threshold },
      },
      data: { status: 'ABANDONED' },
    });

    if (result.count > 0) {
      this.logger.log(`Cleaned up ${result.count} stale session(s) (inactive > 72h)`);
    }
  }
}
