# Commands

`core.api.command`. Brigadier literal/argument builders stay plain; module owns root assembly, gates, targets, feedback.

| class | surface |
|---|---|
| `CommandRoot` | `create(name, gate, aliases...)`; `contribute(id, prio, Consumer<LiteralArgumentBuilder>)`; `sub(id, prio, Supplier<LiteralArgumentBuilder>)`; `register(dispatcher)`; `success(src, msg)` -> 1; `failure(src, msg)` -> 0 |
| `CommandGates` | `OPS` (`hasPermission(2)`); `DEV` server predicate; `devClient()` client dist only |
| `CommandTargets` | `self(ctx)` = invoking player; `players(ctx)` = `EntityArgument.players()` named `targets` |

- Contributors: `OrderedRegistry` `<name>:subcommand`; priority desc, then registration; frozen at startup => late `contribute`/`sub` throws.
- Aliases: `redirect` to root node; same gate.
- Feedback prefix `[<name>] `; `sendSuccess(.., false)` (no op broadcast).
- Dev gate = `!FMLEnvironment.production || singleplayer || op`. `client.DebugGate.allowed()` == `devClient()`.
- `DEV` reads `src.getServer()`; null server (test stack) => NPE; test `CommandGates.dev(devRun, sp, op)`.
- Forwarded by `redirect`: aliases show root's children only; per-alias arguments FORBIDDEN.
- Adopter: `labs/LabsCommands`.
