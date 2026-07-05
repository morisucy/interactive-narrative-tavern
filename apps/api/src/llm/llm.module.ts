import { Module } from '@nestjs/common';
import { LlmService } from './llm.service';
import { LlmConcurrencyService } from './llm-concurrency.service';
import { LlmCircuitBreakerService } from './llm-circuit-breaker.service';

@Module({
  providers: [LlmService, LlmConcurrencyService, LlmCircuitBreakerService],
  exports: [LlmService]
})
export class LlmModule {}
