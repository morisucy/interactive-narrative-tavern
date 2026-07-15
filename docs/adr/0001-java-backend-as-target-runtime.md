# Java backend as the target runtime

The project currently has a working NestJS API and a newer Spring Boot skeleton. We decided that Java is the target backend runtime, while NestJS remains frozen as a reference implementation and temporary runnable backend during migration. New product capabilities should move through the Java backend path; NestJS should only receive fixes that unblock the current local stack or clarify behavior that Java needs to preserve.

This keeps the current product usable while aligning future backend work with the intended long-term maintenance environment.
