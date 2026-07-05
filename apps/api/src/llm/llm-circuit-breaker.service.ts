import { Injectable, Logger } from '@nestjs/common';

@Injectable()
export class LlmCircuitBreakerService {
  private readonly logger = new Logger(LlmCircuitBreakerService.name);
  private failureCount = 0;
  private lastFailureTime = 0;
  private readonly threshold = 5;
  private readonly cooldownMs = 30_000;

  isOpen(): boolean {
    if (this.failureCount >= this.threshold) {
      if (Date.now() - this.lastFailureTime < this.cooldownMs) {
        this.logger.warn(`[CircuitBreaker] OPEN — ${this.failureCount} failures, cooling down`);
        return true;
      }
      this.logger.log('[CircuitBreaker] half-open — resetting failure count');
      this.failureCount = 0;
    }
    return false;
  }

  recordFailure(): void {
    this.failureCount++;
    this.lastFailureTime = Date.now();
    this.logger.warn(`[CircuitBreaker] failure #${this.failureCount}`);
  }

  recordSuccess(): void {
    if (this.failureCount > 0) {
      this.logger.log('[CircuitBreaker] success — resetting failure count');
    }
    this.failureCount = 0;
  }
}
