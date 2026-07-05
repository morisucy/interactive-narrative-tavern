import { BadRequestException, Injectable } from '@nestjs/common';
import type { CustomWorldUpload, Prisma } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { MinioService } from './minio.service';

const CUSTOM_WORLDS_BUCKET = 'custom-worlds';

export interface UploadCustomWorldInput {
  file?: Buffer;
  fileName?: string;
  text?: string;
}

@Injectable()
export class UploadsService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly minio: MinioService
  ) {}

  async uploadCustomWorld(userId: string, input: UploadCustomWorldInput): Promise<CustomWorldUpload> {
    const content = input.file ?? (input.text ? Buffer.from(input.text, 'utf-8') : undefined);
    if (!content) {
      throw new BadRequestException('Either file or text is required.');
    }

    const fileName = input.fileName ?? 'custom-world.json';
    const objectKey = `${userId}/${Date.now()}-${fileName}`;

    await this.minio.uploadFile(CUSTOM_WORLDS_BUCKET, objectKey, content, 'application/json');
    const sourceFileUrl = await this.minio.getFileUrl(CUSTOM_WORLDS_BUCKET, objectKey);

    let parsedWorldJson: Prisma.InputJsonValue | undefined;
    let status: 'UPLOADED' | 'PARSED' | 'FAILED' = 'UPLOADED';
    let failureReason: string | null = null;

    try {
      const textContent = content.toString('utf-8');
      parsedWorldJson = JSON.parse(textContent) as Prisma.InputJsonValue;
      status = 'PARSED';
    } catch (error) {
      status = 'FAILED';
      failureReason = error instanceof Error ? error.message : 'Failed to parse world JSON.';
    }

    return this.prisma.customWorldUpload.create({
      data: {
        userId,
        sourceFileUrl,
        sourceText: input.text ?? null,
        parsedWorldJson,
        status,
        failureReason
      }
    });
  }

  async getUploadStatus(id: string): Promise<CustomWorldUpload | null> {
    return this.prisma.customWorldUpload.findUnique({
      where: { id }
    });
  }
}
