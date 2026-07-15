# Server-owned LLM orchestration

The project currently has browser-side LLM prompt construction and provider calls alongside backend LLM services. We decided that all LLM orchestration belongs on the backend: prompt assembly, provider credentials, model routing, retries, circuit breaking, quota accounting, request logging, and response validation should not live in the browser.

The frontend should submit player intent and session context through stable API calls, then render the server response. This protects provider secrets, makes quota and audit behavior enforceable, and keeps the future Java backend as the single place where generation policy evolves.
