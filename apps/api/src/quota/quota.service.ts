import { Injectable } from '@nestjs/common';
import { PrismaService } from '../prisma/prisma.service';
import { RedisService } from '../redis/redis.service';

const DEFAULT_DAILY_TURN_LIMIT = 50;
const DEFAULT_DAILY_TOKEN_LIMIT = 100000;
const QUOTA_PLAN_TTL_SECONDS = 60 * 60; // 1 hour
const QUOTA_USAGE_TTL_SECONDS = 5 * 60; // 5 minutes

interface CachedQuotaPlan {
  dailyTurnLimit: number;
  dailyTokenLimit: number;
}

interface CachedUsage {
  turnCount: number;
  totalTokens: number;
}

@Injectable()
export class QuotaService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly redis: RedisService
  ) {}

  async checkQuota(userId: string): Promise<{ allowed: boolean; remaining?: { turns: number; tokens: number } }> {
    const now = new Date();
    const today = this.formatDate(now);

    const { dailyTurnLimit, dailyTokenLimit } = await this.getPlanWithCache(userId, now);

    const { turnCount, totalTokens } = await this.getUsageWithCache(userId, today);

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

    await this.redis.del(`quota:${userId}:usage:${this.formatDate(now)}`).catch(() => {
      // Ignore cache deletion errors to avoid breaking usage tracking
    });
  }

  private async getPlanWithCache(userId: string, now: Date): Promise<CachedQuotaPlan> {
    const planKey = `quota:${userId}:plan`;

    const cached = await this.redis.get<CachedQuotaPlan>(planKey).catch(() => null);
    if (cached) {
      return cached;
    }

    const quota = await this.prisma.userQuota.findFirst({
      where: {
        userId,
        effectiveFrom: { lte: now },
        OR: [{ effectiveTo: null }, { effectiveTo: { gt: now } }]
      },
      orderBy: { effectiveFrom: 'desc' }
    });

    const plan: CachedQuotaPlan = {
      dailyTurnLimit: quota?.dailyTurnLimit ?? DEFAULT_DAILY_TURN_LIMIT,
      dailyTokenLimit: quota?.dailyTokenLimit ?? DEFAULT_DAILY_TOKEN_LIMIT
    };

    await this.redis.set(planKey, plan, QUOTA_PLAN_TTL_SECONDS).catch(() => {
      // Ignore cache write errors
    });

    return plan;
  }

  private async getUsageWithCache(userId: string, today: string): Promise<CachedUsage> {
    const usageKey = `quota:${userId}:usage:${today}`;

    const cached = await this.redis.get<CachedUsage>(usageKey).catch(() => null);
    if (cached) {
      return cached;
    }

    const [year, month, day] = today.split('-').map(Number);
    const todayStart = new Date(year, month - 1, day);

    const usage = await this.prisma.userUsageDaily.findUnique({
      where: {
        userId_usageDate: {
          userId,
          usageDate: todayStart
        }
      }
    });

    const result: CachedUsage = {
      turnCount: usage?.turnCount ?? 0,
      totalTokens: (usage?.promptTokens ?? 0) + (usage?.completionTokens ?? 0)
    };

    await this.redis.set(usageKey, result, QUOTA_USAGE_TTL_SECONDS).catch(() => {
      // Ignore cache write errors
    });

    return result;
  }

  private formatDate(date: Date): string {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  }
}
