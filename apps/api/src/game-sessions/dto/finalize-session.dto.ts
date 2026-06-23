import type { SessionAttributeDto } from './create-session.dto';

export interface FinalizeSessionDto {
  finalTitle: string;
  finalComment: string;
  currentAttributes?: SessionAttributeDto[];
}
