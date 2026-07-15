# Retire dev bootstrap user in the target architecture

The current system still has development identity shortcuts such as `/api/dev/bootstrap-user`. We decided that these shortcuts are not part of the target Java architecture. During migration they may exist only behind a local development profile, and they must be unavailable in production-like profiles.

The canonical identity path is login, token validation, session capability calculation, permission checks, quota enforcement, and audit logging. Keeping a permanent bootstrap identity would create a parallel path around ownership, quota, and audit behavior, so Java migration work should remove frontend dependence on it as auth and user capabilities become available.
