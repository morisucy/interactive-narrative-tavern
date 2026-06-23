import { Controller, Post } from '@nestjs/common';
import { PrismaService } from '../prisma/prisma.service';

const DEV_EMAIL = 'local-player@intavern.local';
const DEV_DISPLAY_NAME = 'Local Player';

@Controller('/api/dev')
export class DevUsersController {
  constructor(private readonly prisma: PrismaService) {}

  @Post('/bootstrap-user')
  async bootstrapUser() {
    let user = await this.prisma.user.findUnique({
      where: { email: DEV_EMAIL },
      include: { profile: true }
    });

    if (!user) {
      user = await this.prisma.user.create({
        data: {
          email: DEV_EMAIL,
          nickname: DEV_DISPLAY_NAME,
          registerSource: 'LOCAL',
          role: 'USER',
          status: 'ACTIVE',
          profile: {
            create: {
              displayName: DEV_DISPLAY_NAME
            }
          }
        },
        include: {
          profile: true
        }
      });
    }

    return {
      userId: user.id,
      email: user.email,
      nickname: user.nickname,
      profile: user.profile
        ? {
            displayName: user.profile.displayName
          }
        : null
    };
  }
}
