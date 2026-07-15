---
status: accepted
---

# Correct quota with append-only Adjustments

Usage and Quota Reservation history is never edited or deleted to change an Account's remaining allowance. Exceptional corrections append an audited Quota Adjustment with its amount, reason, related Generation Attempt when applicable, effective period, and actor; ordinary failed or cancelled Attempts must release their reservations automatically in code. Effective allowance is calculated from the Quota Plan and Assignment plus Adjustments minus Usage, preserving both the original facts and the correction trail.
