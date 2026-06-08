import { generateOpening } from './src/services/llmService.js';
import { WORLD_CONFIGS } from './src/worldConfigs.js';

const setup = {
  playerName: 'test',
  playerClass: 'test',
  worldType: 'fantasy',
  playerBio: ''
};

// Assuming the user is using a fake or real API key but with wrong model name
const modelConfig = {
  provider: 'deepseek',
  modelName: 'deepseek-v4-flash',
  baseUrl: 'https://api.deepseek.com',
  apiKey: 'sk-12345678901234567890123456789012',
  thinkEnabled: false,
  thinkLevel: 1,
  narrativeLength: 'balanced'
};

async function test() {
  console.log("Calling generateOpening with fake API key...");
  const t1 = Date.now();
  const res = await generateOpening(setup, null, modelConfig);
  console.log("Result:", res);
  console.log("Time taken:", Date.now() - t1, "ms");
}

test().catch(console.error);
