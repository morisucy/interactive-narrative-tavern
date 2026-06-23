export interface SessionSetupDto {
  playerName: string;
  playerClass: string;
  playerBio: string;
  worldType: string;
  age?: string;
  gender?: string;
  personality?: string;
  origin?: string;
}

export interface SessionAttributeDto {
  id: string;
  value: number;
}

export interface SessionOptionDto {
  text: string;
  impact?: Record<string, number>;
}

export interface CreateSessionDto {
  userId: string;
  setup: SessionSetupDto;
  attributes: SessionAttributeDto[];
  talents: string[];
  storyText?: string;
  pendingOptions?: SessionOptionDto[];
  pendingEvent?: string;
  customWorldConfig?: Record<string, unknown> | null;
  modelProvider?: string;
  modelName?: string;
}
