export interface GenerateTurnDto {
  userActionType: 'OPTION' | 'FREE_TEXT';
  userActionText: string;
  narrativeLength?: 'concise' | 'balanced' | 'detailed';
  thinkEnabled?: boolean;
}
