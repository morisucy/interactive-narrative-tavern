import { Controller, Get } from '@nestjs/common';

@Controller('/api/users')
export class UsersController {
  @Get('/me')
  getMe() {
    return {
      message: 'User module placeholder. Auth wiring is the next implementation step.'
    };
  }
}
