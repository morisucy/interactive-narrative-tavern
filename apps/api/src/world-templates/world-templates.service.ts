import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  NotFoundException
} from '@nestjs/common';
import { Prisma, WorldVisibility } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import type { CreateWorldTemplateDto } from './dto/create-world-template.dto';
import type { QueryWorldTemplatesDto } from './dto/query-world-templates.dto';
import type { UpdateWorldTemplateDto } from './dto/update-world-template.dto';

@Injectable()
export class WorldTemplatesService {
  constructor(private readonly prisma: PrismaService) {}

  async list(query: QueryWorldTemplatesDto) {
    const page = Math.max(1, query.page ?? 1);
    const limit = Math.min(100, Math.max(1, query.limit ?? 20));
    const skip = (page - 1) * limit;

    const where: Prisma.WorldTemplateWhereInput = {
      status: { not: 'ARCHIVED' },
      AND: [
        {
          OR: [
            { visibility: 'PUBLIC' },
            { visibility: 'OFFICIAL' }
          ]
        },
        { moderationStatus: 'APPROVED' }
      ]
    };

    if (query.type) {
      where.type = query.type;
    }

    if (query.search) {
      where.OR = [
        { name: { contains: query.search, mode: 'insensitive' } },
        { theme: { contains: query.search, mode: 'insensitive' } }
      ];
    }

    const [items, total] = await Promise.all([
      this.prisma.worldTemplate.findMany({
        where,
        skip,
        take: limit,
        orderBy: { createdAt: 'desc' },
        select: {
          id: true,
          type: true,
          name: true,
          theme: true,
          configJson: true,
          visibility: true,
          moderationStatus: true,
          versionNo: true,
          createdAt: true,
          updatedAt: true,
          createdBy: {
            select: {
              id: true,
              nickname: true
            }
          }
        }
      }),
      this.prisma.worldTemplate.count({ where })
    ]);

    return {
      items,
      pagination: {
        page,
        limit,
        total,
        totalPages: Math.ceil(total / limit)
      }
    };
  }

  async findById(id: string, userId?: string) {
    const template = await this.prisma.worldTemplate.findUnique({
      where: { id },
      include: {
        createdBy: {
          select: {
            id: true,
            nickname: true
          }
        }
      }
    });

    if (!template || template.status === 'ARCHIVED') {
      throw new NotFoundException(`WorldTemplate ${id} not found`);
    }

    // Visibility check: PRIVATE only accessible by owner
    if (
      (template.visibility === WorldVisibility.PRIVATE ||
        template.visibility === WorldVisibility.UNLISTED) &&
      template.createdById !== userId
    ) {
      throw new ForbiddenException('You do not have permission to access this world template.');
    }

    return template;
  }

  async create(userId: string, dto: CreateWorldTemplateDto) {
    if (!dto.name || !dto.theme || !dto.type || !dto.configJson) {
      throw new BadRequestException('name, theme, type, and configJson are required.');
    }

    const template = await this.prisma.worldTemplate.create({
      data: {
        type: dto.type,
        name: dto.name,
        theme: dto.theme,
        sourceText: dto.sourceText ?? null,
        configJson: dto.configJson as unknown as Prisma.InputJsonValue,
        createdById: userId,
        status: 'ACTIVE',
        visibility: (dto.visibility as WorldVisibility) ?? WorldVisibility.PRIVATE,
        moderationStatus: dto.type === 'PRESET' ? 'APPROVED' : 'PENDING'
      },
      include: {
        createdBy: {
          select: {
            id: true,
            nickname: true
          }
        }
      }
    });

    return template;
  }

  async update(id: string, userId: string, dto: UpdateWorldTemplateDto) {
    const template = await this.prisma.worldTemplate.findUnique({
      where: { id }
    });

    if (!template || template.status === 'ARCHIVED') {
      throw new NotFoundException(`WorldTemplate ${id} not found`);
    }

    await this.assertOwnerOrAdmin(template, userId);

    const data: Prisma.WorldTemplateUpdateInput = {};
    if (dto.name !== undefined) data.name = dto.name;
    if (dto.theme !== undefined) data.theme = dto.theme;
    if (dto.sourceText !== undefined) data.sourceText = dto.sourceText;
    if (dto.configJson !== undefined) {
      data.configJson = dto.configJson as unknown as Prisma.InputJsonValue;
    }
    if (dto.visibility !== undefined) {
      data.visibility = dto.visibility as WorldVisibility;
    }

    const updated = await this.prisma.worldTemplate.update({
      where: { id },
      data,
      include: {
        createdBy: {
          select: {
            id: true,
            nickname: true
          }
        }
      }
    });

    return updated;
  }

  async remove(id: string, userId: string) {
    const template = await this.prisma.worldTemplate.findUnique({
      where: { id }
    });

    if (!template || template.status === 'ARCHIVED') {
      throw new NotFoundException(`WorldTemplate ${id} not found`);
    }

    await this.assertOwnerOrAdmin(template, userId);

    // Soft delete: mark as ARCHIVED
    await this.prisma.worldTemplate.update({
      where: { id },
      data: { status: 'ARCHIVED' }
    });

    return { ok: true, id };
  }

  private async assertOwnerOrAdmin(
    template: { createdById: string | null },
    userId: string
  ) {
    if (template.createdById === userId) {
      return;
    }

    // Check if user is ADMIN
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { role: true }
    });

    if (user?.role !== 'ADMIN') {
      throw new ForbiddenException('Only the owner or an admin can perform this action.');
    }
  }
}
