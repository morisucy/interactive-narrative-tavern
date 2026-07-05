import { Injectable } from '@nestjs/common';
import { Client } from 'minio';
import { loadEnv } from '../config/env';

@Injectable()
export class MinioService {
  private client: Client;
  private readonly endPoint: string;
  private readonly port: number;
  private readonly useSSL: boolean;

  constructor() {
    const env = loadEnv();
    this.endPoint = env.minioEndpoint;
    this.port = env.minioPort;
    this.useSSL = env.minioUseSsl;
    this.client = new Client({
      endPoint: this.endPoint,
      port: this.port,
      useSSL: this.useSSL,
      accessKey: env.minioAccessKey,
      secretKey: env.minioSecretKey
    });
  }

  async ensureBucket(bucket: string): Promise<void> {
    const exists = await this.client.bucketExists(bucket);
    if (!exists) {
      await this.client.makeBucket(bucket);
    }
  }

  async uploadFile(bucket: string, key: string, buffer: Buffer, contentType?: string): Promise<string> {
    await this.ensureBucket(bucket);
    const metadata = contentType ? { 'Content-Type': contentType } : undefined;
    await this.client.putObject(bucket, key, buffer, buffer.length, metadata);
    return key;
  }

  async getFileUrl(bucket: string, key: string, expiresIn = 3600): Promise<string> {
    return this.client.presignedGetObject(bucket, key, expiresIn);
  }

  getPublicUrl(bucket: string, key: string): string {
    const protocol = this.useSSL ? 'https' : 'http';
    return `${protocol}://${this.endPoint}:${this.port}/${bucket}/${key}`;
  }
}
