export interface CreateWorldTemplateDto {
  name: string;
  theme: string;
  type: 'PRESET' | 'CUSTOM';
  configJson: Record<string, unknown>;
  sourceText?: string;
  visibility?: 'PRIVATE' | 'UNLISTED' | 'PUBLIC';
}
