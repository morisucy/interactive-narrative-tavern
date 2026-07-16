import { afterEach, describe, expect, it, vi } from 'vitest'
import { generateBrowserNarrative, probeBrowserModel } from './browserModels'

describe('probeBrowserModel', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('calls the Ollama tags route directly from the browser', async () => {
    const fetcher = vi.fn().mockResolvedValue(new Response(
      JSON.stringify({ models: [{ name: 'qwen3' }, { name: 'gemma3' }] }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    ))
    vi.stubGlobal('fetch', fetcher)

    await expect(probeBrowserModel('BROWSER_OLLAMA', 'http://127.0.0.1:11434'))
      .resolves.toEqual({ modelCount: 2, endpoint: 'http://127.0.0.1:11434/api/tags' })
    expect(fetcher).toHaveBeenCalledWith(
      'http://127.0.0.1:11434/api/tags',
      expect.objectContaining({ method: 'GET' }),
    )
  })

  it('calls the LM Studio models route and rejects non-loopback hosts', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(
      JSON.stringify({ data: [{ id: 'local-model' }] }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    )))

    await expect(probeBrowserModel('BROWSER_LM_STUDIO', 'http://localhost:1234/v1'))
      .resolves.toEqual({ modelCount: 1, endpoint: 'http://localhost:1234/v1/models' })
    await expect(probeBrowserModel('BROWSER_OLLAMA', 'https://provider.example'))
      .rejects.toThrow('allowlisted loopback')
  })

  it('generates through the selected browser-local model', async () => {
    const fetcher = vi.fn()
      .mockResolvedValueOnce(new Response(
        JSON.stringify({ message: { content: '{"narrative":"Ollama opening"}' } }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ))
      .mockResolvedValueOnce(new Response(
        JSON.stringify({ choices: [{ message: { content: '{"narrative":"LM Studio opening"}' } }] }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ))
    vi.stubGlobal('fetch', fetcher)

    await expect(generateBrowserNarrative(
      'BROWSER_OLLAMA',
      'http://127.0.0.1:11434',
      'qwen3',
      'Generate an opening',
    )).resolves.toBe('{"narrative":"Ollama opening"}')
    await expect(generateBrowserNarrative(
      'BROWSER_LM_STUDIO',
      'http://localhost:1234/v1',
      'local-model',
      'Generate an opening',
    )).resolves.toBe('{"narrative":"LM Studio opening"}')

    expect(fetcher).toHaveBeenNthCalledWith(
      1,
      'http://127.0.0.1:11434/api/chat',
      expect.objectContaining({ method: 'POST' }),
    )
    expect(fetcher).toHaveBeenNthCalledWith(
      2,
      'http://localhost:1234/v1/chat/completions',
      expect.objectContaining({ method: 'POST' }),
    )
  })
})
