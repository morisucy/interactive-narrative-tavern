import { generateOpening } from './src/services/llmService.js';
import { WORLD_CONFIGS } from './src/worldConfigs.js';

const setup = {
  playerName: 'test',
  playerClass: 'test',
  worldType: 'fantasy',
  playerBio: ''
};

const modelConfig = {
  provider: 'deepseek',
  modelName: 'deepseek-v4-flash',
  baseUrl: 'https://api.deepseek.com',
  apiKey: 'sk-0bf7b5bca86e42b2913e710ea5210bfd', // using a real format key or something similar
  thinkEnabled: false,
  thinkLevel: 1,
  narrativeLength: 'balanced'
};

async function test() {
  console.log("Calling generateOpening with real looking API key...");
  const t1 = Date.now();
  const res = await generateOpening(setup, null, modelConfig);
  console.log("Result:", res);
  console.log("Time taken:", Date.now() - t1, "ms");
}

test().catch(console.error);
