import { Injectable } from '@nestjs/common';
import { PrismaService } from '../prisma/prisma.service';

const DEFAULT_DAILY_TURN_LIMIT = 50;
const DEFAULT_DAILY_TOKEN_LIMIT = 100000;

@Injectable()
export class QuotaService {
  constructor(private readonly prisma: PrismaService) {}

  async checkQuota(userId: string): Promise<{ allowed: boolean; remaining?: { turns: number; tokens: number } }> {
    const now = new Date();

    // 1. 查询用户当前有效的 UserQuota
    const quota = await this.prisma.userQuota.findFirst({
      where: {
        userId,
        effectiveFrom: { lte: now },
        OR: [{ effectiveTo: null }, { effectiveTo: { gt: now } }]
      },
      orderBy: { effectiveFrom: 'desc' }
    });

    const dailyTurnLimit = quota?.dailyTurnLimit ?? DEFAULT_DAILY_TURN_LIMIT;
    const dailyTokenLimit = quota?.dailyTokenLimit ?? DEFAULT_DAILY_TOKEN_LIMIT;

    // 2. 查询今日 UserUsageDaily 记录
    const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    const usage = await this.prisma.userUsageDaily.findUnique({
      where: {
        userId_usageDate: {
          userId,
          usageDate: todayStart
        }
      }
    });

    const turnCount = usage?.turnCount ?? 0;
    const totalTokens = (usage?.promptTokens ?? 0) + (usage?.completionTokens ?? 0);

    const remainingTurns = Math.max(0, dailyTurnLimit - turnCount);
    const remainingTokens = Math.max(0, dailyTokenLimit - totalTokens);

    const allowed = remainingTurns > 0 && remainingTokens > 0;

    return {
      allowed,
      remaining: { turns: remainingTurns, tokens: remainingTokens }
    };
  }

  async incrementUsage(userId: string, turns: number, promptTokens: number, completionTokens: number): Promise<void> {
    const now = new Date();
    const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate());

    await this.prisma.userUsageDaily.upsert({
      where: {
        userId_usageDate: {
          userId,
          usageDate: todayStart
        }
      },
      create: {
        userId,
        usageDate: todayStart,
        turnCount: turns,
        promptTokens,
        completionTokens
      },
      update: {
        turnCount: { increment: turns },
        promptTokens: { increment: promptTokens },
        completionTokens: { increment: completionTokens }
      }
    });
  }
}
