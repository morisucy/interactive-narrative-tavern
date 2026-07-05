import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  ForbiddenException,
  Get,
  NotFoundException,
  Param,
  Patch,
  Query,
  UseGuards
} from '@nestjs/common';
import { UserRole, WorldTemplateType } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { AdminGuard } from './admin.guard';

@Controller('/api/admin')
@UseGuards(AdminGuard)
export class AdminController {
  constructor(private readonly prisma: PrismaService) {}

  @Get('/users')
  async listUsers(
    @Query('page') page?: string,
    @Query('limit') limit?: string
  ) {
    const { page: normalizedPage, limit: normalizedLimit, skip } = this.parsePagination(page, limit);

    const [total, users] = await Promise.all([
      this.prisma.user.count(),
      this.prisma.user.findMany({
        select: {
          id: true,
          email: true,
          nickname: true,
          role: true,
          createdAt: true,
          lastLoginAt: true
        },
        orderBy: {
          createdAt: 'desc'
        },
        skip,
        take: normalizedLimit
      })
    ]);

    return {
      items: users,
      total,
      page: normalizedPage,
      limit: normalizedLimit
    };
  }

  @Get('/sessions')
  async listSessions(
    @Query('page') page?: string,
    @Query('limit') limit?: string
  ) {
    const { page: normalizedPage, limit: normalizedLimit, skip } = this.parsePagination(page, limit);

    const [total, sessions] = await Promise.all([
      this.prisma.gameSession.count(),
      this.prisma.gameSession.findMany({
        select: {
          id: true,
          userId: true,
          status: true,
          roundCount: true,
          createdAt: true,
          updatedAt: true,
          worldTemplate: {
            select: {
              type: true,
              theme: true
            }
          }
        },
        orderBy: {
          createdAt: 'desc'
        },
        skip,
        take: normalizedLimit
      })
    ]);

    return {
      items: sessions.map(({ roundCount, worldTemplate, ...session }) => ({
        ...session,
        turnCount: roundCount,
        worldType:
          worldTemplate.type === WorldTemplateType.CUSTOM
            ? 'custom_world'
            : worldTemplate.theme
      })),
      total,
      page: normalizedPage,
      limit: normalizedLimit
    };
  }

  @Patch('/users/:id/role')
  async updateUserRole(
    @Param('id') id: string,
    @Body() body: { role: 'USER' | 'ADMIN' }
  ) {
    const role = body?.role;
    if (!role || (role !== 'USER' && role !== 'ADMIN')) {
      throw new BadRequestException('role must be USER or ADMIN');
    }

    const targetUser = await this.prisma.user.findUnique({
      where: { id },
      select: { id: true, role: true }
    });

    if (!targetUser) {
      throw new NotFoundException(`User ${id} not found`);
    }

    if (targetUser.role === UserRole.ADMIN && role === 'USER') {
      const adminCount = await this.prisma.user.count({
        where: { role: UserRole.ADMIN }
      });
      if (adminCount <= 1) {
        throw new ForbiddenException('Cannot downgrade the last admin user.');
      }
    }

    const updated = await this.prisma.user.update({
      where: { id },
      data: { role: role as UserRole },
      select: {
        id: true,
        email: true,
        nickname: true,
        role: true,
        createdAt: true,
        lastLoginAt: true
      }
    });

    return updated;
  }

  @Delete('/sessions/:id')
  async deleteSession(@Param('id') id: string) {
    const existing = await this.prisma.gameSession.findUnique({
      where: { id },
      select: { id: true }
    });

    if (!existing) {
      throw new NotFoundException(`Session ${id} not found`);
    }

    await this.prisma.gameSession.delete({
      where: { id }
    });

    return {
      ok: true,
      sessionId: id
    };
  }

  private parsePagination(page?: string, limit?: string) {
    const parsedPage = Math.max(1, parseInt(page || '1', 10) || 1);
    const parsedLimit = Math.max(1, Math.min(parseInt(limit || '20', 10) || 20, 100));
    return {
      page: parsedPage,
      limit: parsedLimit,
      skip: (parsedPage - 1) * parsedLimit
    };
  }
}
