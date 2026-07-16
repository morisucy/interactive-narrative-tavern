import createClient from "openapi-fetch";
import type { paths } from "./generated/api-schema";

export type JavaApiClient = ReturnType<typeof createJavaApiClient>;

export interface AccessTokenStore {
  get(): string | null;
  set(accessToken: string): void;
  clear(): void;
}

export function createMemoryAccessTokenStore(): AccessTokenStore {
  let accessToken: string | null = null;
  return {
    get: () => accessToken,
    set: (nextAccessToken) => {
      accessToken = nextAccessToken;
    },
    clear: () => {
      accessToken = null;
    },
  };
}

export function createJavaApiClient(baseUrl: string, accessTokens?: AccessTokenStore) {
  const client = createClient<paths>({ baseUrl, credentials: "include" });
  if (accessTokens) {
    client.use({
      onRequest({ request }) {
        const accessToken = accessTokens.get();
        if (accessToken) {
          request.headers.set("Authorization", `Bearer ${accessToken}`);
        }
        return request;
      },
    });
  }
  return client;
}
