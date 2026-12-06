# Scripts

Helper scripts. Development helpers are written in Node.js so they run unchanged on Windows, macOS and Linux.

| Script | Purpose | Run with |
|---|---|---|
| `check-prerequisites.mjs` | Checks Node.js and Java versions and that `.env` exists | `node scripts/check-prerequisites.mjs` |

Production deployment scripts (Ubuntu only, docs/architecture.md §15.2) will be added under `scripts/deploy/` in the deployment phase. They are isolated from application code and are never needed for development.
