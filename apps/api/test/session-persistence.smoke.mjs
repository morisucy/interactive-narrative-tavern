const baseUrl = process.env.API_BASE_URL || 'http://127.0.0.1:3000';

async function expectJson(response, label) {
  const text = await response.text();
  let body;

  try {
    body = JSON.parse(text);
  } catch {
    throw new Error(`${label} did not return JSON: ${text}`);
  }

  return body;
}

async function run() {
  const loginResponse = await fetch(`${baseUrl}/api/auth/login`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      email: 'tester@example.com',
      password: 'Tester123456!'
    })
  });

  if (!loginResponse.ok) {
    throw new Error(`login failed with status ${loginResponse.status}`);
  }

  const loginBody = await expectJson(loginResponse, 'login');
  if (!loginBody.accessToken || !loginBody.user?.userId) {
    throw new Error(`login response missing auth payload: ${JSON.stringify(loginBody)}`);
  }

  const sessionResponse = await fetch(`${baseUrl}/api/sessions`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${loginBody.accessToken}`
    },
    body: JSON.stringify({
      setup: {
        playerName: 'Smoke Hero',
        playerClass: 'Scout',
        playerBio: 'phase1 smoke test',
        worldType: 'fantasy'
      },
      attributes: [
        { id: 'strength', value: 3 },
        { id: 'wisdom', value: 4 }
      ],
      talents: ['Quick Step'],
      storyText: 'A cold wind crosses the ruined gate.',
      pendingOptions: [
        { text: 'Enter the gate', impact: { wisdom: 1 } },
        { text: 'Scout the walls', impact: { strength: 1 } }
      ],
      pendingEvent: 'wind'
    })
  });

  if (!sessionResponse.ok) {
    throw new Error(`create session failed with status ${sessionResponse.status}`);
  }

  const sessionBody = await expectJson(sessionResponse, 'create session');
  if (!sessionBody.sessionId) {
    throw new Error(`create session response missing sessionId: ${JSON.stringify(sessionBody)}`);
  }

  const savesResponse = await fetch(`${baseUrl}/api/users/${loginBody.user.userId}/saves`, {
    headers: {
      Authorization: `Bearer ${loginBody.accessToken}`
    }
  });
  if (!savesResponse.ok) {
    throw new Error(`list saves failed with status ${savesResponse.status}`);
  }

  const savesBody = await expectJson(savesResponse, 'list saves');
  if (!Array.isArray(savesBody.items) || savesBody.items.length === 0) {
    throw new Error(`list saves response missing items: ${JSON.stringify(savesBody)}`);
  }

  const sessionDetailResponse = await fetch(`${baseUrl}/api/sessions/${sessionBody.sessionId}`, {
    headers: {
      Authorization: `Bearer ${loginBody.accessToken}`
    }
  });
  if (!sessionDetailResponse.ok) {
    throw new Error(`get session failed with status ${sessionDetailResponse.status}`);
  }

  const sessionDetailBody = await expectJson(sessionDetailResponse, 'get session');
  if (!Array.isArray(sessionDetailBody.turns) || sessionDetailBody.turns.length === 0) {
    throw new Error(`get session response missing turns: ${JSON.stringify(sessionDetailBody)}`);
  }

  console.log(JSON.stringify({
    ok: true,
    userId: loginBody.user.userId,
    sessionId: sessionBody.sessionId,
    saveCount: savesBody.items.length
  }));
}

run().catch((error) => {
  console.error(error.message || error);
  process.exit(1);
});
