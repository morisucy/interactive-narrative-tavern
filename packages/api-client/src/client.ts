import createClient from "openapi-fetch";
import type { paths } from "./generated/api-schema";

export type JavaApiClient = ReturnType<typeof createJavaApiClient>;

export function createJavaApiClient(baseUrl: string) {
  return createClient<paths>({ baseUrl });
}
