export type BrowserModelScenario = 'BROWSER_OLLAMA' | 'BROWSER_LM_STUDIO'

export type BrowserModelProbe = {
  modelCount: number
  endpoint: string
}

export async function probeBrowserModel(
  scenario: BrowserModelScenario,
  baseUrl: string,
): Promise<BrowserModelProbe> {
  const base = requireLoopbackBaseUrl(scenario, baseUrl)
  const suffix = scenario === 'BROWSER_OLLAMA' ? '/api/tags' : '/models'
  const endpoint = `${base.toString().replace(/\/$/, '')}${suffix}`
  const response = await fetch(endpoint, {
    method: 'GET',
    headers: { Accept: 'application/json' },
    signal: AbortSignal.timeout(5_000),
  })
  if (!response.ok) {
    throw new Error(`Local model endpoint returned HTTP ${response.status}`)
  }
  const payload = await response.json() as { models?: unknown[]; data?: unknown[] }
  const models = scenario === 'BROWSER_OLLAMA' ? payload.models : payload.data
  if (!Array.isArray(models)) {
    throw new Error('Local model endpoint returned an invalid catalog')
  }
  return { modelCount: models.length, endpoint }
}

export async function generateBrowserNarrative(
  scenario: BrowserModelScenario,
  baseUrl: string,
  model: string,
  prompt: string,
): Promise<string> {
  const base = requireLoopbackBaseUrl(scenario, baseUrl)
  const selectedModel = model.trim()
  if (!selectedModel || selectedModel.length > 160 || !prompt.trim()) {
    throw new Error('Browser model generation requires a model and prompt')
  }
  const ollama = scenario === 'BROWSER_OLLAMA'
  const endpoint = `${base.toString().replace(/\/$/, '')}${ollama ? '/api/chat' : '/chat/completions'}`
  const body = ollama
    ? {
        model: selectedModel,
        messages: [{ role: 'user', content: prompt }],
        stream: false,
        format: 'json',
      }
    : {
        model: selectedModel,
        messages: [{ role: 'user', content: prompt }],
        stream: false,
        temperature: 0,
      }
  const response = await fetch(endpoint, {
    method: 'POST',
    headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(120_000),
  })
  if (!response.ok) {
    throw new Error(`Local model endpoint returned HTTP ${response.status}`)
  }
  const payload = await response.json() as {
    message?: { content?: unknown }
    choices?: Array<{ message?: { content?: unknown } }>
  }
  const output = ollama
    ? payload.message?.content
    : payload.choices?.[0]?.message?.content
  if (typeof output !== 'string' || !output.trim()) {
    throw new Error('Local model endpoint returned no generated content')
  }
  return output
}

function requireLoopbackBaseUrl(scenario: BrowserModelScenario, value: string): URL {
  const endpoint = new URL(value)
  const hostname = endpoint.hostname.replace(/^\[|\]$/g, '')
  const loopback = hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '::1'
  const expectedPort = scenario === 'BROWSER_OLLAMA' ? '11434' : '1234'
  if (endpoint.protocol !== 'http:'
    || !loopback
    || endpoint.port !== expectedPort
    || endpoint.username
    || endpoint.password
    || endpoint.search
    || endpoint.hash) {
    throw new Error('Browser model endpoint is not an allowlisted loopback route')
  }
  return endpoint
}
