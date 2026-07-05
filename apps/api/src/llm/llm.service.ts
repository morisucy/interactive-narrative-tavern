import { Injectable, Logger } from '@nestjs/common';
import { LlmRequestStatus, Prisma } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { loadEnv } from '../config/env';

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

  constructor(private readonly prisma: PrismaService) {}

  async chatCompletion(params: ChatCompletionParams): Promise<ChatCompletionResult> {
    const { messages, temperature = 1.0, max_tokens = 2048, sessionId, turnId } = params;
    const url = `${this.env.llmBaseUrl}/chat/completions`;

    const body = {
      model: this.env.llmModel,
      messages,
      stream: false,
      temperature,
      max_tokens
    };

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
    }

    const latencyMs = Date.now() - startTime;

    // Log to LlmRequestLog
    try {
      await this.prisma.llmRequestLog.create({
        data: {
          sessionId,
          turnId: turnId || null,
          provider: this.env.llmModel,
          modelName: this.env.llmModel,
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
      throw new Error(`LLM request failed [${status}]: ${errorMessage}`);
    }

    return { content, promptTokens, completionTokens, latencyMs };
  }

  async *streamChatCompletion(params: ChatCompletionParams): AsyncGenerator<{ type: 'chunk' | 'done' | 'error'; data: string }> {
    const { messages, temperature = 1.0, max_tokens = 2048, sessionId, turnId } = params;
    const url = `${this.env.llmBaseUrl}/chat/completions`;

    const body = {
      model: this.env.llmModel,
      messages,
      stream: true,
      temperature,
      max_tokens
    };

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
    }

    const latencyMs = Date.now() - startTime;

    // Log to LlmRequestLog
    try {
      await this.prisma.llmRequestLog.create({
        data: {
          sessionId,
          turnId: turnId || null,
          provider: this.env.llmModel,
          modelName: this.env.llmModel,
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
   * Tries direct parse, then markdown code block extraction.
   */
  parseLlmResponse(text: string): {
    story_text: string;
    next_options: Array<{ text: string; impact?: Record<string, number> }>;
    score_changes: Record<string, number>;
    random_event: { triggered: boolean; event_desc: string };
    breakthrough_flags: Record<string, boolean>;
  } | null {
    try {
      let jsonStr = text.trim();
      // Strip think/thinking tags
      jsonStr = jsonStr.replace(/<think>[\s\S]*?<\/think>/gi, '');
      jsonStr = jsonStr.replace(/<thinking>[\s\S]*?<\/thinking>/gi, '');

      // Try to extract from markdown code block
      const codeBlockMatch = jsonStr.match(/```(?:json)?\s*([\s\S]*?)```/);
      if (codeBlockMatch) {
        jsonStr = codeBlockMatch[1].trim();
      }

      // Extract JSON object boundaries
      const firstBrace = jsonStr.indexOf('{');
      const lastBrace = jsonStr.lastIndexOf('}');
      if (firstBrace === -1 || lastBrace === -1) return null;
      jsonStr = jsonStr.substring(firstBrace, lastBrace + 1);

      const parsed = JSON.parse(jsonStr);

      if (
        typeof parsed.story_text !== 'string' ||
        !parsed.random_event ||
        typeof parsed.random_event.triggered !== 'boolean' ||
        !parsed.score_changes ||
        !Array.isArray(parsed.next_options) ||
        parsed.next_options.length === 0
      ) {
        return null;
      }

      const nextOptions = parsed.next_options.map(
        (opt: string | { text?: string; impact?: Record<string, number> }) => ({
          text: typeof opt === 'string' ? opt : (opt.text || ''),
          impact: typeof opt === 'string' ? {} : (opt.impact || {})
        })
      );

      return {
        story_text: parsed.story_text,
        next_options: nextOptions.slice(0, 3),
        score_changes: parsed.score_changes || {},
        random_event: parsed.random_event,
        breakthrough_flags: parsed.breakthrough_flags || {}
      };
    } catch {
      this.logger.warn('[LLM] parseLlmResponse failed — raw:', text.slice(0, 500));
      return null;
    }
  }
}
