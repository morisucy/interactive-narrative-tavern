export interface UpdateWorldTemplateDto {
  name?: string;
  theme?: string;
  configJson?: Record<string, unknown>;
  sourceText?: string;
  visibility?: 'PRIVATE' | 'UNLISTED' | 'PUBLIC';
}
