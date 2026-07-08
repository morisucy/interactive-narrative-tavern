package com.intavern.security;

import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.UserPayload;

public record AuthenticatedPrincipal(
  String userId,
  SessionPayload session,
  UserPayload user,
  CapabilitiesPayload capabilities
) {
}
