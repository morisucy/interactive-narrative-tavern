import { Injectable } from '@nestjs/common';
import type { AuditLog } from '@prisma/client';
import { Prisma } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';

export interface AuditLogParams {
  action: string;
  targetType: string;
  targetId?: string;
  operatorUserId?: string;
  requestId?: string;
  detail?: Record<string, unknown>;
}

export interface AuditQueryFilters {
  operatorUserId?: string;
  targetType?: string;
  action?: string;
  from?: Date;
  to?: Date;
  page?: number;
  limit?: number;
}

export interface AuditQueryResult {
  items: AuditLog[];
  total: number;
}

@Injectable()
export class AuditService {
  constructor(private readonly prisma: PrismaService) {}

  async log(params: AuditLogParams): Promise<void> {
    const detailJson = params.detail
      ? (params.detail as Prisma.InputJsonValue)
      : Prisma.JsonNull;

    await this.prisma.auditLog.create({
      data: {
        action: params.action,
        targetType: params.targetType,
        targetId: params.targetId ?? null,
        operatorUserId: params.operatorUserId ?? null,
        requestId: params.requestId ?? null,
        detailJson
      }
    });
  }

  async query(filters: AuditQueryFilters): Promise<AuditQueryResult> {
    const page = filters.page && filters.page > 0 ? filters.page : 1;
    const limit = filters.limit && filters.limit > 0 ? filters.limit : 50;
    const skip = (page - 1) * limit;

    const where: Prisma.AuditLogWhereInput = {};

    if (filters.operatorUserId) {
      where.operatorUserId = filters.operatorUserId;
    }
    if (filters.targetType) {
      where.targetType = filters.targetType;
    }
    if (filters.action) {
      where.action = filters.action;
    }
    if (filters.from || filters.to) {
      where.createdAt = {};
      if (filters.from) {
        where.createdAt.gte = filters.from;
      }
      if (filters.to) {
        where.createdAt.lte = filters.to;
      }
    }

    const [items, total] = await Promise.all([
      this.prisma.auditLog.findMany({
        where,
        orderBy: { createdAt: 'desc' },
        skip,
        take: limit
      }),
      this.prisma.auditLog.count({ where })
    ]);

    return { items, total };
  }
}
