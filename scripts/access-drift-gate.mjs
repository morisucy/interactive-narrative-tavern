import assert from 'node:assert/strict'
import { readFile, readdir } from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const HTTP_METHODS = new Set(['GET', 'POST', 'PUT', 'PATCH', 'DELETE'])

export async function runAccessDriftGate(root = ROOT) {
  const contract = JSON.parse(await read(root, 'config/frontend-access-contract.json'))
  const catalog = await readPermissionCatalog(root)
  const controllers = await readControllerPermissions(root, catalog)
  const openApi = JSON.parse(await read(root, 'packages/api-client/openapi/java-api.json'))
  const frontendCalls = await readFrontendCalls(root)
  const menus = await readFinalClientMenus(root)
  const failures = []

  checkUnique(contract.surfaces.map(surface => surface.id), 'surface id', failures)
  const routes = contract.surfaces.flatMap(surface => surface.routes.map(route => ({ ...route, surface })))
  checkUnique(routes.map(route => `${route.surface.client} ${route.path}`), 'client route', failures)

  const menuOwners = new Map()
  for (const surface of contract.surfaces) {
    checkUnique(surface.menus, `${surface.id} menu`, failures)
    checkUnique(surface.permissions, `${surface.id} permission`, failures)
    checkUnique(surface.endpointPatterns, `${surface.id} endpoint pattern`, failures)
    const declared = new Set(surface.permissions)
    for (const permission of declared) {
      if (!catalog.has(permission)) failures.push(`${surface.id} declares unknown Permission ${permission}`)
    }
    for (const route of surface.routes) {
      if (route.mode !== undefined && route.mode !== 'any' && route.mode !== 'all') {
        failures.push(`${surface.id} route ${route.path} has invalid Permission mode ${route.mode}`)
      }
      for (const permission of route.permissions) {
        if (!declared.has(permission)) failures.push(`${surface.id} route ${route.path} uses undeclared Permission ${permission}`)
      }
    }
    for (const code of surface.menus) {
      const key = `${surface.client}:${code}`
      if (menuOwners.has(key)) failures.push(`menu ${key} is mapped by both ${menuOwners.get(key)} and ${surface.id}`)
      menuOwners.set(key, surface.id)
      const menu = menus.get(key)
      if (!menu) {
        failures.push(`${surface.id} references missing menu ${key}`)
        continue
      }
      const menuRoute = surface.routes.find(route => route.path === menu.path)
      if (!menuRoute) failures.push(`${key} path ${menu.path} has no route in ${surface.id}`)
      if (menu.permission && !declared.has(menu.permission)) failures.push(`${key} requires ${menu.permission}, absent from ${surface.id}`)
      if (menu.permission && menuRoute && !menuRoute.permissions.includes(menu.permission)) {
        failures.push(`${key} requires ${menu.permission}, absent from route ${menuRoute.path}`)
      }
    }

    for (const source of surface.sources) {
      const text = await read(root, source).catch(() => null)
      if (text === null) failures.push(`${surface.id} references missing source ${source}`)
      for (const permission of text?.matchAll(/hasPermission\(['"]([^'"]+)['"]\)/g) ?? []) {
        if (!declared.has(permission[1])) failures.push(`${source} uses ${permission[1]}, absent from ${surface.id}`)
      }
    }
  }
  for (const [key, menu] of menus) {
    if (menu.type === 'PAGE' && !menuOwners.has(key)) failures.push(`page menu ${key} is absent from every frontend surface`)
  }

  const protectedCalls = frontendCalls.filter(call => controllers.has(call.key))
  for (const call of frontendCalls) {
    const [method, endpoint] = call.key.split(' ', 2)
    if (!openApi.paths?.[endpoint]?.[method.toLowerCase()]) {
      failures.push(`frontend API ${call.key} from ${[...call.files].map(file => path.relative(root, file)).join(', ')} is missing from committed OpenAPI`)
    }
  }
  for (const call of protectedCalls) {
    const owners = contract.surfaces.filter(surface => surface.endpointPatterns.some(pattern => new RegExp(pattern).test(call.key)))
    if (owners.length === 0) {
      failures.push(`protected frontend API ${call.key} is not mapped to a surface`)
      continue
    }
    if (owners.length > 1) {
      failures.push(`protected frontend API ${call.key} has duplicate surface mappings: ${owners.map(owner => owner.id).join(', ')}`)
      continue
    }
    const required = controllers.get(call.key)
    for (const permission of required) {
      if (!owners[0].permissions.includes(permission)) failures.push(`${owners[0].id} calls ${call.key} but omits ${permission}`)
    }
    for (const file of call.files) {
      const relative = path.relative(root, file)
      if (!owners[0].sources.includes(relative)) failures.push(`${call.key} is called from ${relative}, absent from ${owners[0].id} sources`)
    }
  }

  for (const surface of contract.surfaces) {
    for (const pattern of surface.endpointPatterns) {
      if (!protectedCalls.some(call => new RegExp(pattern).test(call.key))) failures.push(`${surface.id} has orphan endpoint pattern ${pattern}`)
    }
  }

  for (const [key, permissions] of controllers) {
    const [method, endpoint] = key.split(' ', 2)
    if (!openApi.paths?.[endpoint]?.[method.toLowerCase()]) failures.push(`Java protected endpoint ${key} is missing from committed OpenAPI`)
    for (const permission of permissions) if (!catalog.has(permission)) failures.push(`${key} uses unknown Permission ${permission}`)
  }
  const enforcedPermissions = new Set([...controllers.values()].flatMap(permissions => [...permissions]))
  for (const permission of catalog) {
    if (!enforcedPermissions.has(permission)) failures.push(`catalog Permission ${permission} is not enforced by a Java endpoint`)
  }

  checkAdminRoutes(contract, await read(root, 'apps/admin/src/App.tsx'), failures)
  checkAdminSidebar(contract, await read(root, 'apps/admin/src/components/Sidebar.tsx'), failures)
  checkPlayerRoutes(
    contract,
    await read(root, 'apps/web/src/App.tsx'),
    await read(root, 'apps/web/src/services/playerQueries.ts'),
    failures,
  )
  await checkPermissionUsingSources(root, contract, catalog, failures)

  assert.deepEqual(failures, [], `Access drift gate failed:\n- ${failures.join('\n- ')}`)
  return { surfaces: contract.surfaces.length, protectedFrontendApis: protectedCalls.length, protectedJavaApis: controllers.size, menus: menuOwners.size }
}

async function readPermissionCatalog(root) {
  const source = await read(root, 'apps/server-java/src/main/java/com/intavern/security/PermissionCatalog.java')
  return new Set([...source.matchAll(/public static final String \w+ = "([^"]+)";/g)].map(match => match[1]))
}

async function readControllerPermissions(root, catalog) {
  const directory = path.join(root, 'apps/server-java/src/main/java')
  const files = await walk(directory)
  const constants = new Map([...catalog].map(code => [constantName(code), code]))
  const endpoints = new Map()
  for (const file of files.filter(file => file.endsWith('Controller.java'))) {
    const source = await readFile(file, 'utf8')
    const classIndex = source.indexOf('public class ')
    const classPrefix = classIndex < 0 ? source : source.slice(0, classIndex)
    const base = mappingPath(classPrefix.match(/@RequestMapping\(([^)]*)\)/s)?.[1] ?? '')
    const methodPattern = /@(Get|Post|Put|Patch|Delete)Mapping(?:\(([^)]*)\))?([\s\S]*?)\n\s*(?:public|ResponseEntity|SseEmitter)\s+/g
    for (const match of source.matchAll(methodPattern)) {
      const policy = match[3].match(/@SaCheckPermission\(([^)]*)\)/s)
      if (!policy) continue
      const method = match[1].toUpperCase()
      const endpoint = normalizePath(`${base}${mappingPath(match[2] ?? '')}`)
      const permissions = [...policy[1].matchAll(/PermissionCatalog\.(\w+)/g)].map(item => constants.get(item[1])).filter(Boolean)
      const key = `${method} ${endpoint}`
      if (endpoints.has(key)) throw new Error(`Duplicate Java endpoint ${key}`)
      endpoints.set(key, new Set(permissions))
    }
  }
  return endpoints
}

async function readFrontendCalls(root) {
  const files = [
    ...(await walk(path.join(root, 'apps/admin/src'))),
    ...(await walk(path.join(root, 'apps/web/src'))),
  ].filter(file => /\.(ts|tsx)$/.test(file) && !/\.test\./.test(file))
  const calls = new Map()
  for (const file of files) {
    const source = await readFile(file, 'utf8')
    for (const match of source.matchAll(/javaApi\.(GET|POST|PUT|PATCH|DELETE)\(\s*['"]([^'"]+)['"]/g)) {
      addCall(calls, match[1], match[2], file)
    }
    for (const match of source.matchAll(/apiRequest(?:<[^;]+?>)?\(\s*[`'"](\/api\/v1\/[^`'"?]+)/g)) {
      const tail = source.slice(match.index, match.index + 600)
      const method = tail.match(/method:\s*['"](GET|POST|PUT|PATCH|DELETE)['"]/)?.[1] ?? 'GET'
      addCall(calls, method, templatePath(match[1]), file)
    }
    for (const match of source.matchAll(/fetch\(\s*`(\/api\/v1\/[^`?]+)/g)) {
      const tail = source.slice(match.index, match.index + 600)
      const method = tail.match(/method:\s*['"](GET|POST|PUT|PATCH|DELETE)['"]/)?.[1] ?? 'GET'
      addCall(calls, method, templatePath(match[1]), file)
    }
  }
  return [...calls.values()]
}

async function readFinalClientMenus(root) {
  const directory = path.join(root, 'apps/server-java/src/main/resources/db/migration')
  const files = (await readdir(directory)).filter(file => /^V\d+__.*\.sql$/.test(file)).sort((a, b) => Number(a.match(/^V(\d+)/)[1]) - Number(b.match(/^V(\d+)/)[1]))
  const menus = new Map()
  for (const name of files) {
    const source = await readFile(path.join(directory, name), 'utf8')
    for (const match of source.matchAll(/\(\s*'client-menu-(player|admin)-[^;]+?\)/gs)) {
      const values = [...match[0].matchAll(/'([^']*)'|\bNULL\b/g)].map(item => item[1] ?? null)
      if (values.length < 9 || !values[0]?.startsWith('client-menu-')) continue
      const client = values[1] === 'client-player-web' ? 'PLAYER_WEB' : values[1] === 'client-admin-console' ? 'ADMIN_CONSOLE' : null
      if (client) menus.set(`${client}:${values[2]}`, { id: values[0], path: values[4], type: values[7], permission: values[8] })
    }
    for (const match of source.matchAll(/UPDATE "Permission"[\s\S]*?SET[\s\S]*?"code"\s*=\s*'([^']+)'[\s\S]*?WHERE "code"\s*=\s*'([^']+)'\s*;/g)) {
      for (const menu of menus.values()) if (menu.permission === match[2]) menu.permission = match[1]
    }
    for (const match of source.matchAll(/UPDATE "ClientMenu"\s+SET ([\s\S]*?)WHERE "id"\s*=\s*'([^']+)'\s*;/g)) {
      const menu = [...menus.values()].find(candidate => candidate.id === match[2])
      if (!menu) continue
      menu.path = match[1].match(/"path"\s*=\s*'([^']+)'/)?.[1] ?? menu.path
      const permission = match[1].match(/"requiredPermissionCode"\s*=\s*(NULL|'([^']+)')/)
      if (permission) menu.permission = permission[1] === 'NULL' ? null : permission[2]
    }
    for (const match of source.matchAll(/DELETE FROM "ClientMenu"[\s\S]*?WHERE "id" IN \(([^)]+)\)/g)) {
      for (const id of match[1].matchAll(/'([^']+)'/g)) {
        for (const [key, menu] of menus) if (menu.id === id[1]) menus.delete(key)
      }
    }
  }
  return menus
}

function checkAdminRoutes(contract, source, failures) {
  const adminRoutes = contract.surfaces.filter(surface => surface.client === 'ADMIN_CONSOLE').flatMap(surface => surface.routes.map(route => ({ ...route, surface: surface.id })))
  const actualRoutes = new Map()
  for (const routeElement of source.matchAll(/<Route\b([\s\S]*?)\/>/g)) {
    const routePath = routeElement[1].match(/path=["']([^"']+)["']/)?.[1]
    const guard = routeElement[1].match(/<RequirePermission\s+permission=(?:["']([^"']+)["']|\{\[([^\]]+)]})/)
    if (!routePath || !guard) continue
    const permissions = guard[1]
      ? [guard[1]]
      : [...guard[2].matchAll(/["']([^"']+)["']/g)].map(item => item[1])
    const mode = routeElement[1].match(/\bmode=["'](any|all)["']/)?.[1] ?? 'any'
    actualRoutes.set(`/${routePath.replace(/^\//, '')}`, { permissions, mode })
  }
  for (const route of adminRoutes) {
    const actual = actualRoutes.get(route.path)
    if (!actual) failures.push(`${route.surface} route ${route.path} is absent from Admin App`)
    else if (!sameSet(actual.permissions, route.permissions)) {
      failures.push(`${route.surface} route ${route.path} guard is [${actual.permissions}] instead of [${route.permissions}]`)
    } else if (actual.mode !== (route.mode ?? 'any')) {
      failures.push(`${route.surface} route ${route.path} guard mode is ${actual.mode} instead of ${route.mode ?? 'any'}`)
    }
  }
  const declaredPaths = new Set(adminRoutes.map(route => route.path))
  for (const routePath of actualRoutes.keys()) {
    if (!declaredPaths.has(routePath)) failures.push(`protected Admin route ${routePath} is absent from the access contract`)
  }
}

function checkAdminSidebar(contract, source, failures) {
  const expected = contract.surfaces.filter(surface => surface.client === 'ADMIN_CONSOLE').flatMap(surface => surface.menus.map(code => `${surface.routes[0].path}|${code}`))
  const actual = []
  for (const match of source.matchAll(/\{ to: '([^']+)', label: '[^']+', menuCodes: \[([^\]]+)] }/g)) {
    for (const code of match[2].matchAll(/'([^']+)'/g)) actual.push(`${match[1]}|${code[1]}`)
  }
  if (!sameSet(actual, expected)) failures.push(`Admin Sidebar entries drifted: actual [${actual}] expected [${expected}]`)
}

function checkPlayerRoutes(contract, appSource, routeSource, failures) {
  const block = routeSource.match(/export const PLAYER_ROUTE_PATHS\s*=\s*\{([\s\S]*?)}\s+as const/)?.[1] ?? ''
  const actual = [...block.matchAll(/\w+:\s*['"]([^'"]+)['"]/g)].map(match => match[1])
  const expected = contract.surfaces.filter(surface => surface.client === 'PLAYER_WEB').flatMap(surface => surface.routes.map(route => route.path))
  if (!sameSet(actual, expected)) failures.push(`Player route catalog drifted: actual [${actual}] expected [${expected}]`)
  if (!appSource.includes('resolvePlayerRoute(activePath)')) {
    failures.push('Player App does not route its dynamic menu path through resolvePlayerRoute')
  }
}

async function checkPermissionUsingSources(root, contract, catalog, failures) {
  const files = (await walk(path.join(root, 'apps/admin/src'))).filter(file => /\.(ts|tsx)$/.test(file) && !/\.test\./.test(file))
  for (const file of files) {
    const source = await readFile(file, 'utf8')
    const permissions = [...source.matchAll(/hasPermission\(['"]([^'"]+)['"]\)/g)].map(match => match[1])
    if (permissions.length === 0) continue
    const relative = path.relative(root, file)
    const owners = contract.surfaces.filter(surface => surface.sources.includes(relative))
    if (owners.length === 0) failures.push(`${relative} uses action Permissions but is absent from every surface source list`)
    if (owners.length > 1) failures.push(`${relative} uses action Permissions but belongs to multiple surfaces: ${owners.map(owner => owner.id).join(', ')}`)
    for (const permission of permissions) {
      if (!catalog.has(permission)) failures.push(`${relative} uses unknown Permission ${permission}`)
      if (owners.length === 1 && !owners[0].permissions.includes(permission)) failures.push(`${relative} uses ${permission}, absent from ${owners[0].id}`)
    }
  }
}

function mappingPath(annotation) {
  if (!annotation) return ''
  return annotation.match(/(?:value\s*=\s*)?["']([^"']+)["']/)?.[1] ?? ''
}

function constantName(code) {
  return code.replaceAll('-', '_').replaceAll('.', '_').toUpperCase()
}

function templatePath(value) {
  return value.replace(/\$\{encodeURIComponent\(([^)]+)\)}/g, '{$1}').replace(/\$\{([^}]+)}/g, '{$1}')
}

function normalizePath(value) {
  const normalized = value.replace(/\/+/g, '/')
  return normalized.length > 1 ? normalized.replace(/\/$/, '') : normalized
}

function addCall(calls, method, endpoint, file) {
  if (!HTTP_METHODS.has(method) || !endpoint.startsWith('/api/v1/')) return
  const key = `${method} ${endpoint}`
  const call = calls.get(key) ?? { key, files: new Set() }
  call.files.add(file)
  calls.set(key, call)
}

function checkUnique(values, label, failures) {
  const seen = new Set()
  for (const value of values) {
    if (seen.has(value)) failures.push(`duplicate ${label}: ${value}`)
    seen.add(value)
  }
}

function sameSet(left, right) {
  return left.length === right.length && left.every(value => right.includes(value))
}

async function walk(directory) {
  const entries = await readdir(directory, { withFileTypes: true })
  const nested = await Promise.all(entries.map(entry => entry.isDirectory() ? walk(path.join(directory, entry.name)) : [path.join(directory, entry.name)]))
  return nested.flat()
}

function read(root, file) {
  return readFile(path.join(root, file), 'utf8')
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  runAccessDriftGate().then(result => console.log(`Access drift gate passed: ${result.surfaces} surfaces, ${result.menus} menus, ${result.protectedFrontendApis} frontend APIs, ${result.protectedJavaApis} Java APIs.`)).catch(error => {
    console.error(error.message)
    process.exitCode = 1
  })
}
