---
status: accepted
---

# Client disconnects do not cancel Generation Attempts

Once Java has persisted a Generation Attempt and its Quota Reservation, a browser refresh, closed page, timeout, or network disconnect does not cancel it. The client recovers status and the eventual result by `commandId` or by querying the Adventure's active attempt, and retrying the same command returns that attempt rather than invoking the provider or committing a Turn twice. M1 provides an explicit Generation Cancellation command: Java records the cancellation, attempts to abort the provider request, discards any result that loses the cancellation race before Turn commit, and releases the reservation without creating a Turn; cancellation cannot undo an already committed Turn, and process recovery must safely resume or terminate persisted attempts and settle their reservations.
