import { BadRequestException, Injectable } from '@nestjs/common';
import { PrismaService } from '../prisma/prisma.service';
import { MinioService } from '../uploads/minio.service';
import type { UpdateProfileDto } from './dto/update-profile.dto';

const AVATARS_BUCKET = 'avatars';
const MAX_AVATAR_SIZE_BYTES = 2 * 1024 * 1024;

export interface AvatarFile {
  originalname: string;
  mimetype: string;
  size: number;
  buffer: Buffer;
}

@Injectable()
export class UsersService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly minio: MinioService
  ) {}

  async updateProfile(userId: string, dto: UpdateProfileDto) {
    if (dto.nickname !== undefined && (dto.nickname.length < 2 || dto.nickname.length > 30)) {
      throw new BadRequestException('Nickname must be between 2 and 30 characters.');
    }

    return this.prisma.$transaction(async (tx) => {
      if (dto.nickname !== undefined) {
        await tx.user.update({
          where: { id: userId },
          data: { nickname: dto.nickname }
        });
      }

      const profileUpdate: {
        displayName?: string;
        locale?: string;
        timezone?: string;
      } = {};
      if (dto.displayName !== undefined) profileUpdate.displayName = dto.displayName;
      if (dto.locale !== undefined) profileUpdate.locale = dto.locale;
      if (dto.timezone !== undefined) profileUpdate.timezone = dto.timezone;

      if (Object.keys(profileUpdate).length > 0) {
        await tx.playerProfile.upsert({
          where: { userId },
          update: profileUpdate,
          create: {
            userId,
            displayName: dto.displayName ?? (await tx.user.findUniqueOrThrow({ where: { id: userId } })).nickname,
            locale: dto.locale,
            timezone: dto.timezone
          }
        });
      }

      return tx.user.findUniqueOrThrow({
        where: { id: userId },
        include: { profile: true }
      });
    });
  }

  async uploadAvatar(userId: string, file: AvatarFile) {
    if (!file) {
      throw new BadRequestException('Avatar file is required.');
    }
    if (!file.mimetype.startsWith('image/')) {
      throw new BadRequestException('Only image files are allowed.');
    }
    if (file.size > MAX_AVATAR_SIZE_BYTES) {
      throw new BadRequestException('Avatar file must not exceed 2MB.');
    }

    const ext = file.mimetype.split('/').pop()?.toLowerCase() || 'bin';
    const objectKey = `${userId}/${Date.now()}.${ext}`;

    await this.minio.uploadFile(AVATARS_BUCKET, objectKey, file.buffer, file.mimetype);
    const avatarUrl = this.minio.getPublicUrl(AVATARS_BUCKET, objectKey);

    await this.prisma.playerProfile.upsert({
      where: { userId },
      update: { avatarUrl },
      create: {
        userId,
        displayName: (await this.prisma.user.findUniqueOrThrow({ where: { id: userId } })).nickname,
        avatarUrl
      }
    });

    return { avatarUrl };
  }

  async getTodayUsage(userId: string) {
    const today = new Date();
    today.setHours(0, 0, 0, 0);

    const usage = await this.prisma.userUsageDaily.findUnique({
      where: { userId_usageDate: { userId, usageDate: today } }
    });

    if (!usage) {
      return {
        turnCount: 0,
        promptTokens: 0,
        completionTokens: 0,
        date: today.toISOString().split('T')[0]
      };
    }

    return {
      turnCount: usage.turnCount,
      promptTokens: usage.promptTokens,
      completionTokens: usage.completionTokens,
      date: usage.usageDate.toISOString().split('T')[0]
    };
  }
}
