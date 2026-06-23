const baseUrl = process.env.AUTH_SMOKE_BASE_URL || 'http://127.0.0.1:3000';

async function request(path, init = {}) {
  const response = await fetch(`${baseUrl}${path}`, {
    headers: {
      'Content-Type': 'application/json',
      ...(init.headers || {})
    },
    ...init
  });

  const text = await response.text();
  let payload = null;

  try {
    payload = text ? JSON.parse(text) : null;
  } catch {
    payload = text;
  }

  return {
    ok: response.ok,
    status: response.status,
    payload
  };
}

async function main() {
  const loginResponse = await request('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({
      email: 'tester@example.com',
      password: 'Tester123456!'
    })
  });

  if (!loginResponse.ok) {
    throw new Error(`Login failed: ${loginResponse.status} ${JSON.stringify(loginResponse.payload)}`);
  }

  const { accessToken, refreshToken, capabilities } = loginResponse.payload;

  if (!accessToken || !refreshToken) {
    throw new Error('Login response did not include tokens.');
  }

  if (!capabilities?.roles?.includes('TESTER')) {
    throw new Error('Capability payload did not include TESTER role.');
  }

  if (!capabilities?.featureFlags?.['admin.portal']) {
    throw new Error('Tester account should have admin portal enabled.');
  }

  const meResponse = await request('/api/auth/me', {
    headers: {
      Authorization: `Bearer ${accessToken}`
    }
  });

  if (!meResponse.ok) {
    throw new Error(`GET /api/auth/me failed: ${meResponse.status} ${JSON.stringify(meResponse.payload)}`);
  }

  const refreshResponse = await request('/api/auth/refresh', {
    method: 'POST',
    body: JSON.stringify({
      refreshToken
    })
  });

  if (!refreshResponse.ok) {
    throw new Error(`Refresh failed: ${refreshResponse.status} ${JSON.stringify(refreshResponse.payload)}`);
  }

  if (refreshResponse.payload.accessToken === accessToken) {
    throw new Error('Refresh should rotate the access token.');
  }

  const logoutResponse = await request('/api/auth/logout', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${refreshResponse.payload.accessToken}`
    }
  });

  if (!logoutResponse.ok) {
    throw new Error(`Logout failed: ${logoutResponse.status} ${JSON.stringify(logoutResponse.payload)}`);
  }

  const meAfterLogout = await request('/api/auth/me', {
    headers: {
      Authorization: `Bearer ${refreshResponse.payload.accessToken}`
    }
  });

  if (meAfterLogout.status !== 401) {
    throw new Error(`Expected revoked token to fail with 401, got ${meAfterLogout.status}.`);
  }

  console.log(
    JSON.stringify(
      {
        ok: true,
        baseUrl,
        testerRoles: capabilities.roles,
        enabledFeatures: capabilities.enabledFeatures
      },
      null,
      2
    )
  );
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
