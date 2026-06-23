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
  jwtSecret: string;
  jwtRefreshSecret: string;
  defaultAdminEmail: string;
  defaultAdminPassword: string;
  modelRouteMode: string;
  ollamaBaseUrl?: string;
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
    jwtSecret: requireEnv('JWT_SECRET'),
    jwtRefreshSecret: requireEnv('JWT_REFRESH_SECRET'),
    defaultAdminEmail: process.env.DEFAULT_ADMIN_EMAIL || 'admin@intavern.local',
    defaultAdminPassword: process.env.DEFAULT_ADMIN_PASSWORD || 'admin123456',
    modelRouteMode: process.env.MODEL_ROUTE_MODE || 'ollama',
    ollamaBaseUrl: process.env.OLLAMA_BASE_URL
  };
}
