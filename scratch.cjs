const fs = require('fs');

let llmCode = fs.readFileSync('src/services/llmService.ts', 'utf8');
llmCode = llmCode.replace(/temperature: 1\.1,/g, "temperature: modelConfig.provider === 'minimax' ? 1.0 : 1.1,");
llmCode = llmCode.replace(/temperature: 1\.2,/g, "temperature: modelConfig.provider === 'minimax' ? 1.0 : 1.2,");
fs.writeFileSync('src/services/llmService.ts', llmCode);

let storeCode = fs.readFileSync('src/store/useGameStore.ts', 'utf8');
storeCode = storeCode.replace(/'deepseek-v4-flash'/g, "'deepseek-chat'");
fs.writeFileSync('src/store/useGameStore.ts', storeCode);
