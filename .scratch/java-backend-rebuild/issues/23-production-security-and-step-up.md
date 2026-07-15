Status: ready-for-agent
Milestone: M3
User stories: US-02, US-03, US-09, US-46, US-47, US-49, US-50, US-60

# Enforce production profiles, MFA, step-up, and secret rotation

## Parent

[Java Backend Rebuild PRD](../PRD.md)

## What to build

Harden the production security boundary. Production-like profiles must fail closed for unsafe configuration and test bypasses; privileged Accounts must enroll TOTP MFA and obtain a recent step-up before dangerous product operations; provider, signing, token, and encryption secrets must be referenceable and rotatable without appearing in Admin or logs.

## Acceptance criteria

- [ ] Production-like startup validates required secrets, HTTPS/cookie/origin policy, provider allowlists, mail, bootstrap state, and disabled Test Console/bypasses, and refuses unsafe configuration.
- [ ] Privileged Accounts enroll and verify TOTP with protected recovery codes and cannot use privileged Admin capabilities until enrollment policy is satisfied.
- [ ] Dangerous operations require a successful second factor within the prior 10 minutes in addition to Permission and Account status.
- [ ] Step-up applies to role/permission changes, configuration activation, Safety Block changes, quota policy changes, deletion completion, secret/key operations, and other cataloged dangerous commands.
- [ ] MFA reset and recovery are explicit, highly protected, audited support workflows without impersonation.
- [ ] Provider keys, webhook signing keys, token secrets, and encryption keys use deployment-managed references, are redacted everywhere, and support documented rotation with overlap where required.
- [ ] Session theft, stale step-up, replay, brute force, origin/CSRF, cookie, and secret exposure tests pass.
- [ ] Admin clearly communicates MFA/step-up requirements on mobile and desktop without weakening server enforcement.

## Blocked by

- [Issue 22](22-retire-nestjs-and-browser-cloud-providers.md)
