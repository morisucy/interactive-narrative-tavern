import { Injectable, Logger, ServiceUnavailableException } from '@nestjs/common';
import { LlmRequestStatus, Prisma } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { loadEnv } from '../config/env';
import { LlmConcurrencyService } from './llm-concurrency.service';
import { LlmCircuitBreakerService } from './llm-circuit-breaker.service';

const REQUEST_TIMEOUT_MS = 120_000;

interface ChatMessage {
  role: 'system' | 'user' | 'assistant';
  content: string;
}

interface ChatCompletionParams {
  messages: ChatMessage[];
  temperature?: number;
  max_tokens?: number;
  sessionId: string;
  turnId?: string;
  baseUrl?: string;
  model?: string;
  thinkEnabled?: boolean;
}

interface ChatCompletionResult {
  content: string;
  promptTokens: number;
  completionTokens: number;
  latencyMs: number;
}

interface ChatCompletionResponse {
  choices?: Array<{ message?: { content?: string; reasoning_content?: string } }>;
  message?: { content?: string; reasoning_content?: string };
  usage?: { prompt_tokens?: number; completion_tokens?: number };
}

@Injectable()
export class LlmService {
  private readonly logger = new Logger(LlmService.name);
  private readonly env = loadEnv();

  constructor(
    private readonly prisma: PrismaService,
    private readonly concurrency: LlmConcurrencyService,
    private readonly circuitBreaker: LlmCircuitBreakerService
  ) {}

  async chatCompletion(params: ChatCompletionParams): Promise<ChatCompletionResult> {
    if (this.circuitBreaker.isOpen()) {
      throw new ServiceUnavailableException('LLM service temporarily unavailable');
    }
    if (!this.concurrency.acquire()) {
      throw new ServiceUnavailableException('LLM service at capacity');
    }

    const { messages, temperature = 1.0, max_tokens = 2048, sessionId, turnId, baseUrl, model, thinkEnabled } = params;
    const safeMaxTokens = Math.min(max_tokens || 2048, 4096);
    const effectiveModel = model || this.env.llmModel;
    const url = `${baseUrl || this.env.llmBaseUrl}/chat/completions`;

    const body: Record<string, unknown> = {
      model: effectiveModel,
      messages,
      stream: false,
      temperature,
      max_tokens: safeMaxTokens
    };

    if (thinkEnabled) {
      body.thinking = { type: 'enabled', budget_tokens: 4096 };
    }

    const startTime = Date.now();
    let status: LlmRequestStatus = 'SUCCESS';
    let errorMessage: string | null = null;
    let promptTokens = 0;
    let completionTokens = 0;
    let content = '';

    try {
      const controller = new AbortController();
      const timeout = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);

      const response = await fetch(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${this.env.llmApiKey}`
        },
        body: JSON.stringify(body),
        signal: controller.signal
      });
      clearTimeout(timeout);

      if (!response.ok) {
        const errText = await response.text().catch(() => '');
        throw new Error(`LLM API returned ${response.status}: ${errText}`);
      }

      const data = (await response.json()) as ChatCompletionResponse;
      const msg = data.message || data.choices?.[0]?.message;
      content = msg?.content || msg?.reasoning_content || '';

      promptTokens = data.usage?.prompt_tokens ?? 0;
      completionTokens = data.usage?.completion_tokens ?? 0;

      if (!content) {
        status = 'PARSE_ERROR';
        errorMessage = 'LLM returned empty content';
      }
    } catch (err: unknown) {
      const error = err as Error;
      if (error.name === 'AbortError') {
        status = 'TIMEOUT';
        errorMessage = `Request timed out after ${REQUEST_TIMEOUT_MS}ms`;
      } else {
        status = 'FAILED';
        errorMessage = error.message || String(err);
      }
      this.logger.error(`[LLM] chatCompletion failed: ${errorMessage}`);
    } finally {
      this.concurrency.release();
    }

    const latencyMs = Date.now() - startTime;

    // Log to LlmRequestLog
    try {
      await this.prisma.llmRequestLog.create({
        data: {
          sessionId,
          turnId: turnId || null,
          provider: effectiveModel,
          modelName: effectiveModel,
          requestPayloadJson: body as unknown as object,
          responsePayloadJson: content ? ({ content } as unknown as Prisma.InputJsonValue) : Prisma.JsonNull,
          promptTokens,
          completionTokens,
          latencyMs,
          status,
          errorMessage
        }
      });
    } catch (logErr) {
      this.logger.error(`[LLM] Failed to write LlmRequestLog: ${logErr}`);
    }

    if (status !== 'SUCCESS') {
      this.circuitBreaker.recordFailure();
      throw new Error(`LLM request failed [${status}]: ${errorMessage}`);
    }

    this.circuitBreaker.recordSuccess();
    return { content, promptTokens, completionTokens, latencyMs };
  }

  async *streamChatCompletion(params: ChatCompletionParams): AsyncGenerator<{ type: 'chunk' | 'done' | 'error'; data: string }> {
    if (this.circuitBreaker.isOpen()) {
      yield { type: 'error', data: 'LLM service temporarily unavailable' };
      return;
    }
    if (!this.concurrency.acquire()) {
      yield { type: 'error', data: 'LLM service at capacity' };
      return;
    }

    const { messages, temperature = 1.0, max_tokens = 2048, sessionId, turnId, baseUrl, model, thinkEnabled } = params;
    const safeMaxTokens = Math.min(max_tokens || 2048, 4096);
    const effectiveModel = model || this.env.llmModel;
    const url = `${baseUrl || this.env.llmBaseUrl}/chat/completions`;

    const body: Record<string, unknown> = {
      model: effectiveModel,
      messages,
      stream: true,
      temperature,
      max_tokens: safeMaxTokens
    };

    if (thinkEnabled) {
      body.thinking = { type: 'enabled', budget_tokens: 4096 };
    }

    const startTime = Date.now();
    let status: LlmRequestStatus = 'SUCCESS';
    let errorMessage: string | null = null;
    let promptTokens = 0;
    let completionTokens = 0;
    let fullContent = '';

    try {
      const controller = new AbortController();
      const timeout = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);

      const response = await fetch(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${this.env.llmApiKey}`
        },
        body: JSON.stringify(body),
        signal: controller.signal
      });
      clearTimeout(timeout);

      if (!response.ok) {
        const errText = await response.text().catch(() => '');
        throw new Error(`LLM API returned ${response.status}: ${errText}`);
      }

      const reader = response.body?.getReader();
      if (!reader) {
        throw new Error('Response body is not readable');
      }

      const decoder = new TextDecoder();
      let buffer = '';

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;

        buffer += decoder.decode(value, { stream: true });
        const lines = buffer.split('\n');
        buffer = lines.pop() || '';

        for (const line of lines) {
          const trimmed = line.trim();
          if (!trimmed || !trimmed.startsWith('data: ')) continue;

          const payload = trimmed.slice(6);
          if (payload === '[DONE]') continue;

          try {
            const parsed = JSON.parse(payload);
            const delta = parsed.choices?.[0]?.delta?.content
              || parsed.choices?.[0]?.delta?.reasoning_content
              || '';

            if (delta) {
              fullContent += delta;
              yield { type: 'chunk', data: delta };
            }

            // Capture usage from the last chunk if available
            if (parsed.usage) {
              promptTokens = parsed.usage.prompt_tokens ?? 0;
              completionTokens = parsed.usage.completion_tokens ?? 0;
            }
          } catch {
            // skip malformed JSON lines
          }
        }
      }

      if (!fullContent) {
        status = 'PARSE_ERROR';
        errorMessage = 'LLM returned empty content';
      }

      yield { type: 'done', data: fullContent };
    } catch (err: unknown) {
      const error = err as Error;
      if (error.name === 'AbortError') {
        status = 'TIMEOUT';
        errorMessage = `Request timed out after ${REQUEST_TIMEOUT_MS}ms`;
      } else {
        status = 'FAILED';
        errorMessage = error.message || String(err);
      }
      this.logger.error(`[LLM] streamChatCompletion failed: ${errorMessage}`);
      yield { type: 'error', data: errorMessage };
    } finally {
      this.concurrency.release();
    }

    if (status === 'SUCCESS') {
      this.circuitBreaker.recordSuccess();
    } else {
      this.circuitBreaker.recordFailure();
    }

    const latencyMs = Date.now() - startTime;

    // Log to LlmRequestLog
    try {
      await this.prisma.llmRequestLog.create({
        data: {
          sessionId,
          turnId: turnId || null,
          provider: effectiveModel,
          modelName: effectiveModel,
          requestPayloadJson: body as unknown as object,
          responsePayloadJson: fullContent ? ({ content: fullContent } as unknown as Prisma.InputJsonValue) : Prisma.JsonNull,
          promptTokens,
          completionTokens,
          latencyMs,
          status,
          errorMessage
        }
      });
    } catch (logErr) {
      this.logger.error(`[LLM] Failed to write LlmRequestLog: ${logErr}`);
    }
  }

  /**
   * Parse LLM response text into structured JSON.
   * 多层回退策略：直接解析 → markdown 代码块提取 → 花括号边界提取 → 字段降级填充。
   */
  parseLlmResponse(text: string): {
    story_text: string;
    next_options: Array<{ text: string; impact?: Record<string, number> }>;
    score_changes: Record<string, number>;
    random_event: { triggered: boolean; event_desc: string };
    breakthrough_flags: Record<string, boolean>;
  } | null {
    let jsonStr = text.trim();
    // 1. 剥离 think/thinking 标签
    jsonStr = jsonStr.replace(/<think>[\s\S]*?<\/think>/gi, '');
    jsonStr = jsonStr.replace(/<thinking>[\s\S]*?<\/thinking>/gi, '');

    // 2. 尝试直接 JSON.parse
    let parsed: Record<string, unknown> | null = this.tryParseJson(jsonStr);

    // 3. 尝试提取 markdown 代码块中的 JSON
    if (!parsed) {
      const codeBlockMatch = jsonStr.match(/```(?:json)?\s*([\s\S]*?)```/);
      if (codeBlockMatch) {
        parsed = this.tryParseJson(codeBlockMatch[1].trim());
      }
    }

    // 4. 尝试提取第一个 { 到最后一个 } 之间的内容
    if (!parsed) {
      const start = jsonStr.indexOf('{');
      const end = jsonStr.lastIndexOf('}');
      if (start !== -1 && end > start) {
        parsed = this.tryParseJson(jsonStr.slice(start, end + 1));
      }
    }

    if (!parsed) {
      this.logger.error(`[LLM Parse] Failed to parse response. First 500 chars: ${jsonStr.slice(0, 500)}`);
      return null;
    }

    // 5. 字段验证和降级填充
    const storyText = (parsed.story_text || parsed.narrative || parsed.text || '（叙事生成异常，请重试）') as string;

    const rawOptions = Array.isArray(parsed.next_options) ? parsed.next_options :
                       Array.isArray(parsed.options) ? parsed.options : [];
    let nextOptions = rawOptions
      .map((opt: unknown) => {
        if (typeof opt === 'string') return { text: opt, impact: {} };
        if (opt && typeof opt === 'object' && 'text' in opt) {
          return {
            text: (opt as { text: string }).text,
            impact: (opt as { impact?: Record<string, number> }).impact || {}
          };
        }
        return null;
      })
      .filter(
        (opt: { text: string; impact: Record<string, number> } | null): opt is { text: string; impact: Record<string, number> } =>
          opt !== null && !!opt.text
      );

    if (nextOptions.length === 0) {
      nextOptions = [{ text: '继续探索', impact: {} }];
    }

    const scoreChanges = (parsed.score_changes || parsed.attribute_changes || {}) as Record<string, number>;
    const randomEvent = (parsed.random_event || parsed.event || { triggered: false, event_desc: '' }) as { triggered: boolean; event_desc: string };
    const breakthroughFlags = (parsed.breakthrough_flags || parsed.breakthroughs || {}) as Record<string, boolean>;

    return {
      story_text: storyText,
      next_options: nextOptions.slice(0, 3),
      score_changes: scoreChanges,
      random_event: randomEvent,
      breakthrough_flags: breakthroughFlags
    };
  }

  private tryParseJson(text: string): Record<string, unknown> | null {
    try { return JSON.parse(text); } catch { return null; }
  }
}
