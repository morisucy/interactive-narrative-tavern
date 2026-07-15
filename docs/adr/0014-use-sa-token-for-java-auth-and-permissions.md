# Use Sa-Token for Java auth and permissions

The Java backend will use Sa-Token for authentication and authorization. This includes login state management, protected route checks, role and permission enforcement, session invalidation, and future admin permission behavior.

Sa-Token fits the rebuild better than continuing a hand-rolled token/session implementation because the project needs a maintainable Java-native auth model with annotation-based permission checks and management-console-friendly session control. The existing capability payload can still be preserved at the API boundary while Sa-Token owns backend enforcement.
