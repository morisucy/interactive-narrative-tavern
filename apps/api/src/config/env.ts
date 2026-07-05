export interface AppEnv {
  nodeEnv: string;
  port: number;
  frontendUrl: string;
  databaseUrl: string;
  redisUrl: string;
  s3Endpoint: string;
  s3AccessKey: string;
  s3SecretKey: string;
  s3Bucket: string;
  minioEndpoint: string;
  minioPort: number;
  minioAccessKey: string;
  minioSecretKey: string;
  minioUseSsl: boolean;
  jwtSecret: string;
  jwtRefreshSecret: string;
  defaultAdminEmail: string;
  defaultAdminPassword: string;
  modelRouteMode: string;
  ollamaBaseUrl?: string;
  llmBaseUrl: string;
  llmModel: string;
  llmApiKey: string;
  llmMaxConcurrency: number;
}

function requireEnv(name: string): string {
  const value = process.env[name];
  if (!value) {
    throw new Error(`Missing required environment variable: ${name}`);
  }
  return value;
}

export function loadEnv(): AppEnv {
  return {
    nodeEnv: process.env.NODE_ENV || 'development',
    port: Number(process.env.PORT || 3000),
    frontendUrl: process.env.FRONTEND_URL || 'http://localhost:5173',
    databaseUrl: requireEnv('DATABASE_URL'),
    redisUrl: process.env.REDIS_URL || 'redis://localhost:6379',
    s3Endpoint: process.env.S3_ENDPOINT || 'http://localhost:9000',
    s3AccessKey: process.env.S3_ACCESS_KEY || 'minioadmin',
    s3SecretKey: process.env.S3_SECRET_KEY || 'minioadmin123',
    s3Bucket: process.env.S3_BUCKET || 'interactive-narrative-tavern',
    minioEndpoint: process.env.MINIO_ENDPOINT || 'localhost',
    minioPort: Number(process.env.MINIO_PORT || 9000),
    minioAccessKey: process.env.MINIO_ACCESS_KEY || 'minioadmin',
    minioSecretKey: process.env.MINIO_SECRET_KEY || 'minioadmin123',
    minioUseSsl: process.env.MINIO_USE_SSL === 'true',
    jwtSecret: requireEnv('JWT_SECRET'),
    jwtRefreshSecret: requireEnv('JWT_REFRESH_SECRET'),
    defaultAdminEmail: process.env.DEFAULT_ADMIN_EMAIL || 'admin@intavern.local',
    defaultAdminPassword: process.env.DEFAULT_ADMIN_PASSWORD || 'admin123456',
    modelRouteMode: process.env.MODEL_ROUTE_MODE || 'ollama',
    ollamaBaseUrl: process.env.OLLAMA_BASE_URL,
    llmBaseUrl: process.env.LLM_BASE_URL || 'http://localhost:1234/v1',
    llmModel: process.env.LLM_MODEL || 'deepseek-r1',
    llmApiKey: process.env.LLM_API_KEY || 'lm-studio',
    llmMaxConcurrency: parseInt(process.env.LLM_MAX_CONCURRENCY || '5', 10)
  };
}
