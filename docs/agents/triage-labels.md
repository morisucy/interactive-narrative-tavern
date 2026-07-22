# Triage Labels

The skills speak in terms of five canonical triage roles. This file maps those roles to the actual label strings used in this repo's issue tracker.

| Label in mattpocock/skills | Label in our tracker | Meaning                                  |
| -------------------------- | -------------------- | ---------------------------------------- |
| `needs-triage`             | `needs-triage`       | Maintainer needs to evaluate this issue  |
| `needs-info`               | `needs-info`         | Waiting on reporter for more information |
| `ready-for-agent`          | `ready-for-agent`    | Fully specified, ready for an AFK agent  |
| `ready-for-human`          | `ready-for-human`    | Requires human implementation or review  |
| `wontfix`                  | `wontfix`            | Will not be actioned                     |

When a skill mentions a role, such as "apply the AFK-ready triage label", use the corresponding label string from this table.

For locally tracked work implemented by an agent, `Status: ready-for-human` together with `Implementation: complete` means the code is awaiting human review or acceptance; it does not mean implementation is still missing.

Edit the right-hand column to match whatever vocabulary you actually use.
