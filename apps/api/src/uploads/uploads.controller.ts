import {
  BadRequestException,
  Body,
  Controller,
  ForbiddenException,
  Get,
  Headers,
  NotFoundException,
  Param,
  Post,
  UploadedFile,
  UseInterceptors
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import { UploadsService } from './uploads.service';

interface UploadedFileLike {
  fieldname: string;
  originalname: string;
  encoding: string;
  mimetype: string;
  size: number;
  buffer: Buffer;
}

@Controller('/api/uploads')
export class UploadsController {
  constructor(
    private readonly uploadsService: UploadsService,
    private readonly authService: AuthService
  ) {}

  @Post('/custom-world')
  @UseInterceptors(FileInterceptor('file'))
  async uploadCustomWorld(
    @Headers('authorization') authorization: string,
    @UploadedFile() file?: UploadedFileLike,
    @Body() body?: { text?: string }
  ) {
    const token = extractBearerToken(authorization);
    const { user } = await this.authService.authenticateAccessToken(token);

    if (!file && !body?.text) {
      throw new BadRequestException('Either file (multipart/form-data) or text (application/json) is required.');
    }

    return this.uploadsService.uploadCustomWorld(user.id, {
      file: file?.buffer,
      fileName: file?.originalname,
      text: body?.text
    });
  }

  @Get(':id/status')
  async getUploadStatus(@Headers('authorization') authorization: string, @Param('id') id: string) {
    const token = extractBearerToken(authorization);
    const { user } = await this.authService.authenticateAccessToken(token);

    const upload = await this.uploadsService.getUploadStatus(id);
    if (!upload) {
      throw new NotFoundException('Upload not found.');
    }
    if (upload.userId !== user.id) {
      throw new ForbiddenException('You are not allowed to access this upload.');
    }

    return upload;
  }
}
