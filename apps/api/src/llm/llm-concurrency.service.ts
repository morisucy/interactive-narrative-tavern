import { Injectable, Logger } from '@nestjs/common';
import { loadEnv } from '../config/env';

@Injectable()
export class LlmConcurrencyService {
  private readonly logger = new Logger(LlmConcurrencyService.name);
  private currentCount = 0;
  private readonly maxConcurrency: number;

  constructor() {
    const env = loadEnv();
    this.maxConcurrency = env.llmMaxConcurrency;
  }

  acquire(): boolean {
    if (this.currentCount >= this.maxConcurrency) {
      this.logger.warn(`[Concurrency] at capacity ${this.currentCount}/${this.maxConcurrency}`);
      return false;
    }
    this.currentCount++;
    this.logger.debug(`[Concurrency] acquired: ${this.currentCount}/${this.maxConcurrency}`);
    return true;
  }

  release(): void {
    if (this.currentCount > 0) {
      this.currentCount--;
      this.logger.debug(`[Concurrency] released: ${this.currentCount}/${this.maxConcurrency}`);
    }
  }

  get available(): number {
    return this.maxConcurrency - this.currentCount;
  }
}
