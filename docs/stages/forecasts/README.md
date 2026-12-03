# Forecasts (branching stages)

Each stage from 12 on carries a sealed forecast of the pivots the coordinator expects:
`stage-NN-FORECAST.sealed` (gzip+base64) and `stage-NN-FORECAST.sha256` (the commitment),
committed in the same commit as `stage-NN-PROMPT.md`, before the stage launches. They MUST
NOT be unsealed until stage NN is merged or abandoned: an executor who can read the forecast
makes it self-fulfilling, and a coordinator who re-reads it anchors the review.

After the merge verdict, `stage-NN-FORECAST-RESOLVED.md` (readable, each prediction annotated
with outcome and a verbatim evidence quote, plus the sweep of pivots that were not forecast) is
committed beside the stage REPORT. Scores accumulate in the global ledger
`~/.claude/branching-stages/ledger.csv`.

`CHARTER.md` records the goal the forecasts are conditioned on, in the user's words; amendments
are dated and append-only.
