import assert from 'node:assert/strict'
import { cp, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { runAccessDriftGate } from './access-drift-gate.mjs'

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')

test('current frontend access contract has no drift', async () => {
  const result = await runAccessDriftGate(ROOT)
  assert.ok(result.protectedFrontendApis > 0)
})

test('unknown permissions fail closed', async (t) => {
  const root = await copyInputs(t)
  const contractPath = path.join(root, 'config/frontend-access-contract.json')
  const contract = JSON.parse(await readFile(contractPath, 'utf8'))
  contract.surfaces[0].permissions.push('unknown.permission')
  await writeFile(contractPath, `${JSON.stringify(contract, null, 2)}\n`)
  await assert.rejects(() => runAccessDriftGate(root), /unknown Permission/)
})

test('duplicate API mappings fail closed', async (t) => {
  const root = await copyInputs(t)
  const contractPath = path.join(root, 'config/frontend-access-contract.json')
  const contract = JSON.parse(await readFile(contractPath, 'utf8'))
  contract.surfaces[1].endpointPatterns.push(contract.surfaces[0].endpointPatterns[0])
  await writeFile(contractPath, `${JSON.stringify(contract, null, 2)}\n`)
  await assert.rejects(() => runAccessDriftGate(root), /duplicate surface mappings/)
})

test('orphan API patterns fail closed', async (t) => {
  const root = await copyInputs(t)
  const contractPath = path.join(root, 'config/frontend-access-contract.json')
  const contract = JSON.parse(await readFile(contractPath, 'utf8'))
  contract.surfaces[0].endpointPatterns.push('^GET /api/v1/does-not-exist$')
  await writeFile(contractPath, `${JSON.stringify(contract, null, 2)}\n`)
  await assert.rejects(() => runAccessDriftGate(root), /orphan endpoint pattern/)
})

test('an undeclared protected Admin route fails closed', async (t) => {
  const root = await copyInputs(t)
  const appPath = path.join(root, 'apps/admin/src/App.tsx')
  const source = await readFile(appPath, 'utf8')
  await writeFile(appPath, source.replace(
    '<Route path="*"',
    '<Route path="hidden" element={<RequirePermission permission="audit.read"><AuditLogs /></RequirePermission>} />\n            <Route path="*"',
  ))
  await assert.rejects(() => runAccessDriftGate(root), /protected Admin route \/hidden is absent/)
})

test('an Admin route cannot weaken an all-Permissions guard to any', async (t) => {
  const root = await copyInputs(t)
  const appPath = path.join(root, 'apps/admin/src/App.tsx')
  const source = await readFile(appPath, 'utf8')
  await writeFile(appPath, source.replace(
    `permission={['account.read', 'account.support.manage']} mode="all"`,
    `permission={['account.read', 'account.support.manage']}`,
  ))
  await assert.rejects(() => runAccessDriftGate(root), /guard mode is any instead of all/)
})

test('Player routes must pass through the explicit resolver', async (t) => {
  const root = await copyInputs(t)
  const appPath = path.join(root, 'apps/web/src/App.tsx')
  const source = await readFile(appPath, 'utf8')
  await writeFile(appPath, source.replace('resolvePlayerRoute(activePath)', "activePath === '/account'"))
  await assert.rejects(() => runAccessDriftGate(root), /does not route its dynamic menu path through resolvePlayerRoute/)
})

test('action Permission use outside declared surface sources fails closed', async (t) => {
  const root = await copyInputs(t)
  const dashboardPath = path.join(root, 'apps/admin/src/pages/Dashboard.tsx')
  const source = await readFile(dashboardPath, 'utf8')
  await writeFile(dashboardPath, `${source}\nvoid hasPermission('audit.read')\n`)
  await assert.rejects(() => runAccessDriftGate(root), /absent from every surface source list/)
})

test('menu Permission must match its guarded route', async (t) => {
  const root = await copyInputs(t)
  const contractPath = path.join(root, 'config/frontend-access-contract.json')
  const contract = JSON.parse(await readFile(contractPath, 'utf8'))
  contract.surfaces[1].routes[0].permissions = ['quota.usage.read']
  await writeFile(contractPath, `${JSON.stringify(contract, null, 2)}\n`)
  await assert.rejects(() => runAccessDriftGate(root), /absent from route/)
})

test('API call source must belong to its declared surface', async (t) => {
  const root = await copyInputs(t)
  const contractPath = path.join(root, 'config/frontend-access-contract.json')
  const contract = JSON.parse(await readFile(contractPath, 'utf8'))
  contract.surfaces[0].sources = contract.surfaces[0].sources.filter(source => !source.endsWith('adventureClient.ts'))
  await writeFile(contractPath, `${JSON.stringify(contract, null, 2)}\n`)
  await assert.rejects(() => runAccessDriftGate(root), /absent from player-adventures sources/)
})

async function copyInputs(t) {
  const root = await mkdtemp(path.join(os.tmpdir(), 'intavern-access-gate-'))
  t.after(() => rm(root, { recursive: true, force: true }))
  for (const relative of ['config', 'apps/admin/src', 'apps/web/src', 'apps/server-java/src/main', 'packages/api-client/openapi']) {
    await cp(path.join(ROOT, relative), path.join(root, relative), { recursive: true })
  }
  return root
}
