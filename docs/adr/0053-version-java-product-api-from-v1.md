---
status: accepted
---

# Version the Java product API from v1

All Java product endpoints use the `/api/v1` prefix from the rebuild onward, while Actuator, health probes, and API documentation remain outside the product API version namespace. The v1 contract is a draft until M1 cutover and is compatibility-frozen afterward: additive changes remain in v1, breaking resource or semantic changes require a new major path, and the unversioned Nest routes receive no permanent compatibility layer because there are no deployed external clients.
