# Models

## Pipeline agents

| role     | agent          | notes                                                     |
|----------|----------------|-----------------------------------------------------------|
| executor | stage-executor | implements one stage in `.claude/worktrees/stage-NN`      |
| reviewer | stage-reviewer | mechanical pass only; the coordinator owns the verdict    |

Model tiers per role live in `~/.claude/agent-roles.conf` (executor: reasoning tier).
