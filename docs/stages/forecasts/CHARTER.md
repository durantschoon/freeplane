# Goal charter

Interview of 2026-12-02 (Durant, in the efreeplane-customizations session). Answers verbatim;
amendments go at the end, dated, never edited in place.

## Destination milestone

**Live REPL milestone.** Done when CIDER from Spacemacs and a Babashka client both evaluate
against the selected node in the running Mac app, with Scripting permissions enforced and both
switches listed in `FREEPLANE_PERMISSIONS.md`. Stages 12-14.

Offered and not chosen: "Reading view milestone" (webview plugin now, REPL acceptance waits);
"Both in one horizon" (one seal across stages 12-17).

## Stage 12 design (stage 11 open question 1)

**Two loaders.** nREPL and CIDER load under a `ScriptClassLoader` with the permissive set; each
session's `DynamicClassLoader` parents on a second, restricted loader that the middleware
refreshes. D-001 gets a dated amendment.

Offered and not chosen: "Document network-on as a precondition" (no code change);
"Decide after the manual acceptance".

## Quality bar (sacred gates)

All four offered gates chosen:

- Existing JUnit + clojure.test suites green (Clojure plugin and script plugin on the Mac JDK 21
  preamble, counts from the XML after `cleanTest`).
- Java 8 API rule in production code.
- Automated in-app acceptance: the stage starts the real Freeplane with a throwaway profile (as
  the JFX spike did), connects a bencode client, and proves permissions off/on behave. Opens a
  window on the screen.
- Durant's manual CIDER acceptance before merge: no stage merges until he has connected from
  Spacemacs himself and run the acceptance list in the stage 11 report.

## Non-goals

- No upstream-PR decision yet: whether nREPL ships in the upstream PR or stays on the fork is
  decided at Phase 4, not in these stages.
- No Rama work: Part B stays untouched.
- No new permission switches: only the two nREPL preferences from D-001; the Scripting page stays
  the single permission list.

Offered and NOT chosen as a non-goal: "No webview or JFX code". Webview work is therefore not
excluded by the charter, but it is outside this milestone's done-condition.

## Appetite

**3 working days** actually spent (stages 12-14 plus the acceptance). Past that, stop and
re-plan instead of pushing.

## Known unknowns (to price or scout, never ignore)

- OSGi loader topology in the real app: only reasoned about so far; nrepl/cider source jars
  inside the bundle may not resolve the way the unit tests show.
- SecurityManager behaviour on the app's JRE: the bundled OpenJDK 21.0.11 allows a manager;
  enforcement has never been observed under the policy for REPL code.
- Freeplane window stealing focus overnight: the automated acceptance opens the app; a stuck
  dialog could hold the executor until morning.
- Mac memory with Gradle + Freeplane + agents: 16 GB shared; a stage that runs the app while
  Gradle daemons live may swap.

## Amendments

(none yet)

- **2026-12-04 (Durant, "merge both"):** stage 12 (fork) and stage 01 (private extensions) were merged on
  Durant's instruction before his Spacemacs CIDER acceptance had been run. The quality-bar answer "Durant's
  manual CIDER acceptance before merge" is superseded for these two stages by this entry; the acceptance
  itself stays part of the milestone's done-condition (it is the "CIDER from Spacemacs" half).
