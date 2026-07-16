package com.intavern.security;

import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.AccountPayload;

public record AuthenticatedPrincipal(
  String accountId,
  SessionPayload session,
  AccountPayload account,
  CapabilitiesPayload capabilities
) {
}
