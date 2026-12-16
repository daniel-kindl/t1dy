# Prototypes

Disposable prototypes for the feasibility questions of R-069. The
[plan](../docs/plans/r-069-prototypes.md) lists them, and the
[evidence records](../docs/evidence/prototypes/README.md) give their criteria
and verdicts.

## Rules

- **Disposable.** Prototype code is not product code. No product module
  depends on it, and the production slices are rebuilt under R-068 with the
  full quality gates.
- **Raw output stays local.** A prototype writes raw output, which can hold
  glucose readings, only to its git-ignored `out/` folder. Only aggregate
  statistics go into an evidence record.
- **No secrets.** Credentials and signing keys come from a secret prompt or
  a local file that `.gitignore` excludes. They never reach the repository, a
  log or a record.
- **Bounded Share load.** A live Share probe sends one latest-reading request
  every 5 minutes, plus only the gap and reference requests of its criteria.
  It never retries in a tight loop, so the owner's account is not locked.
- **Share prerequisite.** Share must be on in the G7 app with at least one
  follower before a live run. The owner confirms this.
- **Runs without a device.** Each prototype has a fake mode that builds and
  runs without a physical device or a Share account (C-002).
- **Frozen after the verdict.** When its record has a reviewed verdict, a
  prototype gets no new features. Only a fix needed to reproduce the record
  is allowed.
- **Own README.** Each prototype folder has a README with its build, run and
  summary commands.
