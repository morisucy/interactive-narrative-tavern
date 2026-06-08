const fs = require('fs');
let code = fs.readFileSync('src/services/llmService.ts', 'utf8');
code = code.replace(/temperature: 1\.2,/g, "temperature: modelConfig.provider === 'minimax' ? 1.0 : 1.2,");
fs.writeFileSync('src/services/llmService.ts', code);
