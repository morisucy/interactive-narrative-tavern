import { Controller, Get } from '@nestjs/common';

@Controller('/api/sessions')
export class GameSessionsController {
  @Get()
  listSessions() {
    return {
      items: [],
      message: 'Game sessions module placeholder. Persistence endpoints will be added next.'
    };
  }
}
