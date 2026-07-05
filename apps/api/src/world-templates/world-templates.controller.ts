import {
  Body,
  Controller,
  Delete,
  Get,
  Headers,
  Param,
  Patch,
  Post,
  Query
} from '@nestjs/common';
import { AuthService } from '../auth/auth.service';
import { extractBearerToken } from '../auth/bearer-token';
import type { CreateWorldTemplateDto } from './dto/create-world-template.dto';
import type { QueryWorldTemplatesDto } from './dto/query-world-templates.dto';
import type { UpdateWorldTemplateDto } from './dto/update-world-template.dto';
import { WorldTemplatesService } from './world-templates.service';

@Controller('/api/world-templates')
export class WorldTemplatesController {
  constructor(
    private readonly worldTemplatesService: WorldTemplatesService,
    private readonly authService: AuthService
  ) {}

  // Public list — no auth required
  @Get()
  async list(@Query() query: QueryWorldTemplatesDto) {
    return this.worldTemplatesService.list(query);
  }

  // Detail — optionally authenticated for visibility check
  @Get('/:id')
  async findById(
    @Param('id') id: string,
    @Headers('authorization') authorization?: string
  ) {
    let userId: string | undefined;
    if (authorization?.startsWith('Bearer ')) {
      try {
        const { user } = await this.authService.authenticateAccessToken(
          extractBearerToken(authorization)
        );
        userId = user.id;
      } catch {
        // Unauthenticated users can still access PUBLIC templates
      }
    }
    return this.worldTemplatesService.findById(id, userId);
  }

  // Create — requires auth
  @Post()
  async create(
    @Body() body: CreateWorldTemplateDto,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(
      extractBearerToken(authorization)
    );
    return this.worldTemplatesService.create(user.id, body);
  }

  // Update — requires auth, owner/admin
  @Patch('/:id')
  async update(
    @Param('id') id: string,
    @Body() body: UpdateWorldTemplateDto,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(
      extractBearerToken(authorization)
    );
    return this.worldTemplatesService.update(id, user.id, body);
  }

  // Delete — requires auth, owner/admin
  @Delete('/:id')
  async remove(
    @Param('id') id: string,
    @Headers('authorization') authorization?: string
  ) {
    const { user } = await this.authService.authenticateAccessToken(
      extractBearerToken(authorization)
    );
    return this.worldTemplatesService.remove(id, user.id);
  }
}
