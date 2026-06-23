import type { SessionAttributeDto, SessionOptionDto } from './create-session.dto';

export interface CreateTurnDto {
  userActionType: 'OPENING' | 'OPTION' | 'FREE_TEXT' | 'ENDING' | 'SYSTEM';
  userActionText?: string;
  storyText: string;
  randomEvent?: Record<string, unknown> | null;
  scoreChanges?: Record<string, number> | null;
  breakthroughFlags?: Record<string, boolean> | null;
  options?: SessionOptionDto[];
  attributesBefore?: SessionAttributeDto[];
  attributesAfter?: SessionAttributeDto[];
  requestTraceId?: string;
  rawLlmResponse?: Record<string, unknown> | null;
  promptVersion?: string;
  pendingEvent?: string;
}
