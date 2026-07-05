export interface QueryWorldTemplatesDto {
  type?: 'PRESET' | 'CUSTOM';
  visibility?: string;
  page?: number;
  limit?: number;
  search?: string;
}
