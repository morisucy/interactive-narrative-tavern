import { Module } from '@nestjs/common';
import { DevUsersController } from './dev-users.controller';

@Module({
  controllers: [DevUsersController]
})
export class DevUsersModule {}
