# T1Dy • Product specification

- Related area/domain: Personal glucose history and diabetes companion
- Complexity: Very High (time-sensitive health data across intermittently connected devices)
- Specification version: 0.3
- Status: BLOCKED
- Author: Codex for Daniel Kindl, revised by Claude
- Revision date: 2026-12-16
- Approval reference: none
- Independent review: v0.1 and v0.2 requested changes. v0.3 approved by Codex (gpt-6.3-astra), Gemini 4 Neon and Claude after four rounds, with Q1–Q8 left to the owner. Not owner approval.
- Approved snapshot: none
- Supersedes: none
- Revision reason: Resolve v0.2 review findings: make this file self-contained, tag open-question dependencies, tighten acceptance criteria.

## 1. Problem statement

Daniel wants to glance at a Pixel 9a or Galaxy Watch 7, understand how recent a glucose reading is, and later explore what happened around meals, workouts and sleep. A cached number can look current after a connection fails. A historical gap can also look like a stable night. Both errors undermine the value of an otherwise attractive chart.

The source is the owner's design conversation and audit, not a measured evaluation of an existing product. The main uncertainties are access to Share in Czechia, Android background behavior, watch delivery and independent updates.

## 2. Goal and intended outcome

Show the latest known observation and its age without navigation. Let the owner explain a missing reading, reconstruct a day and move years of records to a clean installation. The phone must still work without a watch, server or optional plugin. Disconnected operation covers retained data and local actions. Share still needs connectivity for new observations.

A successful round trip preserves distinct observations and explicit gaps, generates no repeated side effects and never represents a historical sample as a new alert. See R-001–R-073 for observable outcomes.

## 3. Use cases

1. **Morning glance.** See value, unit, time and trend on the watch. Lose contact with the phone. Inspect cached history and identify when the last observation was taken.
2. **Workout.** Log exercise offline. Reconnect twice. Find one event on the phone and compare the following night with similar sessions, including missing intervals.
3. **Interrupted monitoring.** Lose access to Share while the companion remains reachable. The dashboard distinguishes recent synchronization from old readings. Reauthentication recovers available data without replaying old alerts.
4. **Phone replacement.** Restore an encrypted backup, inspect conflicts, pair the watch again and resume ingestion without duplicating history.
5. **Appointment.** Select dates and metrics, generate a local PDF and verify which days have sufficient data.

## 4. Scope and boundaries

In scope: Personal Android and Wear OS apps, optional self-hosted companion and read-only web dashboard, local history, supplemental alerts, retrospective analysis, extensions and developer verification.

Out of scope: Insulin delivery, pump control, dosing, treatment guidance, prediction, replacement of primary Dexcom safety alerts, direct watch acquisition, independent server ingestion, runtime plugin downloads, public support commitments and an implementation in this revision.

Owner decisions: D-001 through D-073 come from the owner's design conversation of 16 December 2026. No separate decision log exists in this repository. Each R-NNN states the binding content of D-NNN. The audit qualifies D-005 (owner confirmation pending). Everyday display priority never implies replacing G7 safety monitoring. D-003 controls deletion, D-012 controls resolution. D-021 permits scoped event writes while D-025 restricts the web client. D-067 limits D-034 to historical observations. D-068 separates long-term scope from release scope.

Assumptions: A-001 assumes one owner and one authoritative phone at a time. How a replaced phone is fenced off is open (Q6). A-002 proposes encrypted, server-readable synchronized data separate from opaque backups. A-003 proposes owner-confirmed destructive restore and conservative fail-closed handling of uncertain timestamps. A-004 treats audit safeguards and detailed edge-case policies in planned supporting documents as proposals for review. These are not additional locked owner decisions. Resolution path: A-002 closes with Q4, A-003 with Q6, A-001 and A-004 with owner approval of this revision.

Open questions (owner decisions; rows that depend on one say so):

- Q1 Which source cadence, stale cutoff and alert repeat defaults are justified by observed Share behavior?
- Q2 Which numeric analysis rules, conversion precision, day boundaries, gap handling and minimum data coverage should ship?
- Q3 What performance budgets, OS and peer-version compatibility window (beyond the R-055 minimums) and watch installation path pass physical testing?
- Q4 Which server trust model, server at-rest encryption and recovery-key procedure does the owner accept?
- Q5 Alert semantics: default alert thresholds, episode identity and resolution, acknowledgment versus snooze precedence across devices, trend alert basis (source arrow or computed rate), escalation mechanics, and which runtime alerts count as critical alerts.
- Q6 Record identity: how observations and events are identified across sources, how conflicting values and corrections are stored, whether observations can be edited, how deletions propagate, confirmation for destructive restore, handling of uncertain timestamps (A-003) and fencing of a replaced phone (A-001).
- Q7 Remote writes: which component accepts R-021 event creation, and whether it queues or rejects writes while the phone is unreachable.
- Q8 Health Connect: which record types are imported and exported, and the source of sleep data.

Closure evidence for each question is an owner decision recorded as an ADR (R-072), backed by prototype evidence (R-069) where the question names observed behavior.

Blockers: No independent sign-off on this revision or owner approval. Q1–Q8 preclude final readiness. The planned supporting documents in section 6 are not required for readiness of this file. External publication also needs a separate intended-use and distribution review. No prototype results are claimed.

## 5. Requirements and constraints

- C-001: Preserve official monitoring, make uncertainty visible and keep simulations separate. Source is the audit and D-039, D-067.
- C-002: Normal development must work without the Pixel or Watch 7. Physical validation gaps stay explicit. Source is D-039.
- C-003: One authoritative product document. Supporting files explain behavior, proposed defaults and evidence. Resolve contradictions here before changing behavior. Source is D-073.

Each row includes a public check and an evidence method. Numbers are permanent. Later splits receive new IDs. The trace token at the end of each row names the evidence method:

| Token | Evidence method and public boundary |
| --- | --- |
| contract | Automated tests against a public interface (source adapter, plugin API, HTTP API) with fixtures. |
| pair | Phone and watch together, emulated in CI, physical when C-002 requires it. Observed through UI and synchronized state. |
| data | Imports, exports, reports and analysis output compared with fixtures or independent recomputation. |
| device | An Android device or emulator with real OS settings, permissions and notifications. |
| ui | UI automation and accessibility-tree inspection on phone, watch or web. |
| fault | Injected failures under virtual time. Observed through UI, history and diagnostic export. |
| security | Inspection of produced artifacts (database copies, backups, bundles, packages) and tamper tests. |
| bench | Recorded measurements on the reference device against stored budgets. |
| build | Clean-checkout builds, build manifests and static architecture checks. |
| review | Inspection of documents, assets or PR records against the criterion, by a reviewer other than the author. |

TESTING.md (planned) may add detail. It cannot weaken a criterion here.

- R-001: Acquire from Dexcom Share first through a replaceable source interface. AC-001: Replay the same reading via Share fixture and local test adapter. Both produce the same timestamp, value and trend with distinct provenance. Trace: R-001 -> AC-001 -> contract.

- R-002: Route watch data through the phone only. Show source age even offline. AC-002: Disconnect phone, advance time and reopen watch. Age increases, no direct Share request occurs and reconnection refreshes once. A watch with no cached reading shows that no reading is known. Trace: R-002 -> AC-002 -> pair.

- R-003: Keep phone readings until explicit deletion and a rolling 24-hour watch cache. AC-003: Load 25 hours, reopen both devices and verify the oldest hour remains only on phone. Unsent events survive eviction. Trace: R-003 -> AC-003 -> pair.

- R-004: Recover obtainable gaps automatically and allow optional Clarity imports. AC-004: Remove three samples, recover one remotely and import another twice. Two distinct samples return, one gap stays visible. Reject malformed rows with reasons. No recovered or imported sample raises an alert or automation action. Identity and conflict rules depend on Q6. Trace: R-004 -> AC-004 -> data.

- R-005: Use T1Dy as the everyday visual display with supplemental threshold, trend, connection and stale alerts. Retain official G7 monitoring and alerts. AC-005: Exercise each condition and a source outage. Show the triggering reason and last reading age. Onboarding never asks to disable G7 alerts. Thresholds, trend basis and stale cutoff depend on Q1 and Q5. Trace: R-005 -> AC-005 -> device.

- R-006: Support scheduled alert profiles, per-device preferences, snooze, repeats and escalation. AC-006: Cross a schedule boundary, snooze a test episode, advance past expiry and verify the configured repeat and escalation sequence on each device. Defaults depend on Q1, escalation mechanics on Q5. Trace: R-006 -> AC-006 -> pair.

- R-007: Evaluate alerts per device and synchronize explicit acknowledgments and snoozes. AC-007: During a split connection acknowledge episode A. Reconnect after episode B starts. A converges without silencing B or duplicating a bridged notification. Precedence of conflicting acknowledgments and snoozes depends on Q5. Trace: R-007 -> AC-007 -> pair.

- R-008: Offer configurable target bands, overlays, historical comparisons and chart appearance. AC-008: Compare two dates with different overlays, restart and verify saved bands and styles without changing raw values. Trace: R-008 -> AC-008 -> ui.

- R-009: Configure phone display surfaces independently. AC-009: Hide glucose on the lock screen while keeping the home widget and in-app chart visible. Reboot and verify privacy on every enabled surface. Trace: R-009 -> AC-009 -> device.

- R-010: Provide watch complications, tile and dedicated interactive chart. AC-010: Open all three from a paired watch, inspect a chart sample and verify each surface's displayed sample time after disconnection. Trace: R-010 -> AC-010 -> pair.

- R-011: Support CSV and JSON import/export, date filters, encrypted manual and scheduled local backups, merge and replace with conflict review. AC-011: Export one day and round-trip both formats. Create manual and scheduled encrypted backups and restore each into a populated installation. Merge twice and verify unrelated records survive without duplicates. After confirmation, replace and verify the resulting export matches the backup. Verify conflicts remain selectable and a wrong key leaves existing data unchanged. A corrupted backup and an interrupted restore also leave existing data unchanged. Imported and restored samples raise no alert or automation action. Depends on Q4 and Q6. Trace: R-011 -> AC-011 -> data.

- R-012: Preserve original resolution with precomputed aggregates. AC-012: Import old high-resolution history and correct a value. Raw export preserves every unaffected sample and summary agrees with independent recomputation. Correction semantics depend on Q6. Trace: R-012 -> AC-012 -> data.

- R-013: Show mean, extrema, time in ranges, variability, GMI, AGP, overnight, weekday, recurring patterns and custom trends. AC-013: Compare a fixed week with an independent reference including a missing night. Show coverage, denominator and unavailable metrics explicitly. Expected results come from versioned fixtures, including a daylight-saving change. Rules depend on Q2. Trace: R-013 -> AC-013 -> data.

- R-014: Log meals, carbs, insulin, exercise, notes and custom events with templates, annotations and optional Health Connect activity import. AC-014: Log from a template, edit and delete it, then repeat an activity import. Timeline and export agree on one activity and the edited or deleted event state. Imported record types, including sleep, depend on Q8. Identity and conflict rules depend on Q6. Trace: R-014 -> AC-014 -> data.

- R-015: Bundle plugins at compile time. Keep monitoring and alerts in core. AC-015: Run with every optional plugin disabled. A simulated reading still reaches core history and alert evaluation. No downloaded plugin code runs. Trace: R-015 -> AC-015 -> contract.

- R-016: Expose plugin settings, permissions, dependencies and health. Contain recoverable failures. AC-016: Deny access, remove a dependency and force a timeout. Show distinct reasons and continue core ingestion. Recorded retry attempts per plugin stay within the plugin's declared retry limit. Trace: R-016 -> AC-016 -> fault.

- R-017: Allow plugin settings, cards, overlays, screens, navigation, events and analytics. AC-017: Enable a fixture providing each extension, then disable it. Entries disappear, old records remain exportable and saved layouts still open. Trace: R-017 -> AC-017 -> ui.

- R-018: Support named layouts, resizable and reorderable cards, context switching and manual selection. AC-018: Rearrange a workout layout, trigger it, then return to the previous layout. Missing plugin cards leave the current reading, its age and navigation visible and usable. Trace: R-018 -> AC-018 -> ui.

- R-019: Support conditional automations, plugin triggers/actions, cooldowns and history. Protect critical alerts. AC-019: Replay a duplicated trigger inside cooldown. One action runs and skips are explained. Attempt to suppress a critical alert, disable core monitoring or change raw observations through both an automation rule and a fixture plugin. Both are rejected and the critical alert still reaches core delivery. The critical alert set depends on Q5. Trace: R-019 -> AC-019 -> fault.

- R-020: Offer a visual rule editor with nesting, reusable rules, historical simulation and dry runs. AC-020: Run a nested rule over a fixed day. Preview identifies expected matches while notifications, external calls and production records remain unchanged. Trace: R-020 -> AC-020 -> ui.

- R-021: Provide authenticated scoped reads, live subscriptions and controlled event creation. Exclude monitoring controls. AC-021: Seed permitted and out-of-scope records. Direct reads, collection responses and live subscriptions expose only records in the token's scope, and a subscription outside that scope is refused. A read-only token cannot create events. Retrying authorized creation produces one event. No token can change monitoring, alert rules or source settings. Expired and revoked tokens are refused and revocation ends the stream. Write routing while the phone is unreachable depends on Q7. Trace: R-021 -> AC-021 -> contract.

- R-022: Support same-device, LAN and optional private remote access via Tailscale or self-hosted relay. AC-022: Fresh install exposes no LAN or remote listener. Enable each independently, verify authorized access, refuse unauthorized requests and confirm disablement closes access, including established sessions and subscriptions. Remote trust depends on Q4. Trace: R-022 -> AC-022 -> contract.

- R-023: Keep the companion optional for backups, synchronization and remote API access. AC-023: Stop the server during sync. Phone monitoring continues, queued changes survive restart and converge once on reconnection. A deletion made while disconnected stays deleted after convergence. Depends on Q4 and Q6. Trace: R-023 -> AC-023 -> fault.

- R-024: Serve a responsive dashboard from the companion. AC-024: Open a clean server installation on narrow and desktop viewports without a separate frontend service. Render latest sync time on both. Trace: R-024 -> AC-024 -> ui.

- R-025: Keep web data read-only with live readings, interactive history, analytics, timeline and exports. AC-025: Disconnect phone, inspect historical events and export a range. Web shows stale sync state and its credentials cannot mutate events, rules or monitoring settings. Trace: R-025 -> AC-025 -> contract.

- R-026: Encrypt local databases, backups and credentials. Offer biometric lock, notification privacy and redacted diagnostics. AC-026: Seed secrets and glucose values. Copied databases, backups and the credential store reveal neither without the key. Locked notifications reveal neither. The decoded diagnostic bundle contains neither. Unlock failure reveals no protected details and does not halt monitoring. Server-side encryption depends on Q4. Trace: R-026 -> AC-026 -> security.

- R-027: Provide selective bidirectional Health Connect sync with ownership, deduplication and conflict handling. AC-027: Enable one supported type and disable another. Import an external activity twice and verify one local record. Export an eligible owned event and verify one matching Health Connect record. Disabled and unsupported types remain local. Introduce a conflict and verify it resolves by the Q6 policy. Revoke permission and retry. No further transfer, echo or third-party overwrite occurs. The supported type list depends on Q8. Identity and conflict rules depend on Q6. Trace: R-027 -> AC-027 -> device.

- R-028: Allow offline watch browsing and queued event entry with reconciliation. AC-028: Create an event offline, restart watch and reconnect twice. Exactly one matching event appears on phone and the pending indicator clears after durable receipt. Identity rules depend on Q6. Trace: R-028 -> AC-028 -> pair.

- R-029: Support touch, rotary scrolling, haptics and quick actions. AC-029: Navigate history by touch and rotary input, invoke a quick action once and verify haptics honor the device setting. Trace: R-029 -> AC-029 -> pair.

- R-030: Show current reading, unit, trend and age first with optional density and drill-down. AC-030: From default launch inspect these fields without scrolling and reach historical detail without enabling advanced mode. With empty history, or a sample time in the future or missing, the surface shows that no current reading is known. Storage of samples with uncertain timestamps depends on Q6. Trace: R-030 -> AC-030 -> ui.

- R-031: Use custom dark-first styling, AMOLED mode, native interactions and adjustable accents. AC-031: Switch themes, including AMOLED mode, and accent. Glucose labels and status meanings stay stable. System back returns to the preceding view. Trace: R-031 -> AC-031 -> ui.

- R-032: Offer line, scatter and area charts, shading, dynamic colors, event markers and synchronized zoom and pan. AC-032: Inspect one timestamp across line, scatter and area styles after pan and zoom. Values, markers and overlays align and missing intervals remain apparent. Trace: R-032 -> AC-032 -> ui.

- R-033: Provide historical cursor, adjustable playback and synchronized side-by-side comparisons. AC-033: Pause two days at the same local time, change speed and inspect aligned events. Live alerts remain active and replay emits none. Trace: R-033 -> AC-033 -> ui.

- R-034: Explain recurring insights with supporting charts, confidence and dismissal. Avoid causal or treatment claims. AC-034: Inspect a pattern's contributing days, coverage and confidence basis. Sparse inputs withhold unsupported conclusions. Dismissal survives restart. Confidence and coverage thresholds depend on Q2. Trace: R-034 -> AC-034 -> data.

- R-035: Support saved compound filters by date, time, duration, events and glucose range plus comparison groups. AC-035: Save evening workouts followed by configured overnight lows. Reopen against fixtures containing one match, one near miss and one missing night. Distinguish unknown from negative. Overnight window and low definition depend on Q2. Trace: R-035 -> AC-035 -> data.

- R-036: Generate local PDF summaries, AGP, daily charts, templates, annotations and scheduled reports. AC-036: Schedule a custom period, reopen the resulting PDF offline and verify units, dates, selected metrics, annotations and gaps against fixtures. Each PDF states that it is a retrospective summary from a supplemental display, not a diagnosis, and names its data sources. Depends on Q2. Trace: R-036 -> AC-036 -> data.

- R-037: Expose health, sync and alert histories, gaps and redacted diagnostic export. AC-037: Block notifications and simulate a failed sync. Distinguish attempted, blocked and unknown delivery from acknowledgment. Export contains neither secrets nor raw health values. Trace: R-037 -> AC-037 -> fault.

- R-038: Handle degraded states, warnings, outage timelines, queued work and reconciliation. AC-038: Inject network loss, an ambiguous source failure, Share authentication expiry, Share rate limiting, a future sample time and a device clock rollback. Age of the last valid reading remains visible when one exists, each identifiable cause shows as a distinct state, unknown cause stays unknown and no surface presents an old or future-dated reading as current. Recovery preserves outage history and raises no alert or automation action for a historical observation. Stale cutoff depends on Q1. Storage of samples with uncertain timestamps depends on Q6. Trace: R-038 -> AC-038 -> fault.

- R-039: Isolate simulated data, virtual time, accelerated replay, failures and paired-device scenarios. AC-039: Advance simulated months across a clock change and watch outage. Repeat with same seed for matching results and verify no production writes or notifications. Trace: R-039 -> AC-039 -> fault.

- R-040: Budget startup, memory, battery and database performance on Galaxy A14 5G with automated regression checks. AC-040: Run a fixed history benchmark and real-time soak against recorded budgets. A deliberately slower build trips the gate. Missing budgets cannot yield a pass. Budgets depend on Q3. Trace: R-040 -> AC-040 -> bench.

- R-041: Use native Kotlin, Jetpack Compose and Compose for Wear OS. AC-041: Build phone and watch artifacts from a clean checkout and launch both on minimum supported platforms. The build manifest lists Kotlin, Jetpack Compose and Compose for Wear OS. Trace: R-041 -> AC-041 -> build.

- R-042: Use modular unidirectional state flow, typed events, ports, adapters and static plugin registration. AC-042: Substitute deterministic sources at the public adapter boundary. The same ordered inputs produce the same screen states. A forbidden dependency fixture fails validation. Trace: R-042 -> AC-042 -> build.

- R-043: Use Room with encrypted SQLite on phone, indexes, incremental aggregates and integrity checks. AC-043: Upgrade a populated database and compare exports and changed summaries. Corrupt a copy and verify recovery is offered without overwriting the original. Diagnostics report encryption, the defined indexes and the integrity check result. Trace: R-043 -> AC-043 -> data.

- R-044: Ship optional Go companion as one executable per ARM64 and x86-64 target with embedded dashboard. AC-044: Launch each binary with a clean data directory and no frontend runtime. Verify health endpoint and local dashboard after restart. Trace: R-044 -> AC-044 -> build.

- R-045: Build dashboard with React and TypeScript and embed static assets. AC-045: Build frontend from locked dependencies, package server and load chart assets with internet blocked. Trace: R-045 -> AC-045 -> build.

- R-046: Use server SQLite WAL, migrations, integrity checks and scheduled backups. AC-046: Back up during a write and restore on a fresh instance. Confirm a consistent committed snapshot. Failed migration prevents incompatible writes. Diagnostics report WAL mode and the integrity check result. At-rest encryption depends on Q4. Trace: R-046 -> AC-046 -> data.

- R-047: Maintain one t1dy monorepo with independent component builds and releases. AC-047: Change one component and build its versioned artifact without bumping others. Dashboard changes identify the server bundle containing them. Trace: R-047 -> AC-047 -> build.

- R-048: Version OpenAPI contracts, generate Kotlin and TypeScript clients and test compatibility. AC-048: Run both clients against supported server versions. Removing a required field fails CI. Unsupported peers receive an actionable incompatibility response. The supported version window depends on Q3. Trace: R-048 -> AC-048 -> contract.

- R-049: Use GitHub Releases with signed manifests, integrity checks, resumable downloads, explicit installation, pre-update backup and migration recovery. AC-049: Interrupt and resume download, tamper with a package, invalidate the manifest signature, fail the pre-update backup and fail migration. Reject tampering and signature failure before install, stop when the backup fails and demonstrate restoration. No silent installation. The watch update path depends on Q3. Trace: R-049 -> AC-049 -> security.

- R-050: Isolate stable, beta and nightly identities, storage and connections. AC-050: Install channels side by side. Simulator writes, test alerts and update checks in nightly leave stable records, pairing and credentials untouched. Trace: R-050 -> AC-050 -> device.

- R-051: Default to English and mmol/L. Support Czech, mg/dL, locale formats, first weekday and extensible translation. AC-051: Switch languages, units and week start twice. Decimal display and dates follow preferences while underlying observations and threshold comparisons stay constant. Conversion precision depends on Q2. Trace: R-051 -> AC-051 -> ui.

- R-052: Provide scalable type, TalkBack, contrast, color-independent status, colorblind palettes, reduced motion and chart summaries across surfaces. AC-052: At the largest system font size and web zoom of 200 %, read status and chart summary using assistive technology or web keyboard. Remove color and motion without losing meaning or controls. Text and status symbols meet WCAG 2.2 AA contrast in every theme, and each colorblind palette keeps statuses distinguishable. Trace: R-052 -> AC-052 -> ui.

- R-053: Guide setup, permissions, units, alerts, watch pairing, configuration import and connection/background tests. AC-053: Skip pairing, deny a permission and run test notifications. Show per-device results and remediation. A failed check never displays as successful. Trace: R-053 -> AC-053 -> device.

- R-054: Support searchable settings, named profiles, selective import/export, resets, change history and rollback. AC-054: Export only layout settings, change alerts and restore layout. Alerts remain unchanged. Reject malformed configuration atomically and allow undo of a valid change. Trace: R-054 -> AC-054 -> data.

- R-055: Support Android 14+ and Wear OS 5+. AC-055: Install and run baseline flows on each minimum and a current target. Unsupported versions cannot install. Missing optional features degrade visibly. The compatibility window beyond these minimums depends on Q3. Trace: R-055 -> AC-055 -> build.

- R-056: Keep the product personal-first and open source without official support commitments. AC-056: Inspect public-facing materials for personal scope, limitations, unsupported scenarios and absence of guaranteed monitoring or support claims. Trace: R-056 -> AC-056 -> review.

- R-057: License project-owned code under Apache-2.0. AC-057: Inspect source and release packages for license, applicable notices and third-party attribution. Trace: R-057 -> AC-057 -> review.

- R-058: Use a distinctive name with a subtle link to diabetes. AC-058: Verify the README explains the embedded T1D reference and the intended meaning of tidy. Trace: R-058 -> AC-058 -> review.

- R-059: Use T1Dy, pronounced Tidy, with repository slug t1dy. AC-059: Compare launcher, watch, dashboard, reports and documentation for exact capitalization and pronunciation guidance. Trace: R-059 -> AC-059 -> review.

- R-060: Use a minimal modern technical identity with restrained personality. AC-060: Compare each platform's default screen with the reference selected under AC-066. Current status leads and advanced controls remain secondary. Trace: R-060 -> AC-060 -> review.

- R-061: Use emerald #10B981 with mint accents independent of glucose status. AC-061: Inspect default theme tokens and compare normal, high, low and stale displays with accent changed. Text and symbols still identify each state. Trace: R-061 -> AC-061 -> ui.

- R-062: Use a custom T1D monogram incorporating a glucose curve. AC-062: Review monochrome and full-color launcher and watch previews at actual size for legibility and clipping. Trace: R-062 -> AC-062 -> review.

- R-063: Use Geist for interface text and Geist Mono for numerical data. AC-063: Inspect rendered samples including Czech diacritics, readings and timestamps. Verify offline font availability on app-controlled surfaces. Trace: R-063 -> AC-063 -> ui.

- R-064: Share design tokens and visual principles across customized Material 3, Wear and web components. AC-064: Compare a token change across platform previews and verify native input and accessibility behavior survives. Trace: R-064 -> AC-064 -> ui.

- R-065: Support subtle contextual motion, configurable intensity, haptics and reduced motion. AC-065: Replay a new reading and critical alert at each intensity. Critical information appears without waiting for animation. Reduced motion skips transitions. Which alerts are critical depends on Q5. Trace: R-065 -> AC-065 -> ui.

- R-066: Explore multiple visual directions and interactive prototypes with the owner before production UI work. AC-066: Record at least two alternatives, feedback and selected revisions for phone, watch and web flows. Do not treat this document as visual approval. Trace: R-066 -> AC-066 -> review.

- R-067: Cover diabetes logging and retrospective correlations including exercise and sleep. Exclude forecasts, dosing and treatment advice. AC-067: Inspect insights, reports, API, automation actions, plugin outputs and onboarding using extreme synthetic inputs. No future glucose estimate, suggested dose or treatment action is produced. Trace: R-067 -> AC-067 -> review.

- R-068: Deliver independently useful vertical slices with production-quality foundations. AC-068: For each released slice demonstrate its user journey, failure recovery and verification in isolation with optional future components absent. Trace: R-068 -> AC-068 -> review.

- R-069: Validate Share recovery, Android background behavior, watch sync and update distribution through disposable prototypes. AC-069: Review four reproducible evidence records with observed limitations and proceed, revise or stop verdicts before committing to affected designs. Trace: R-069 -> AC-069 -> review.

- R-070: Use unit, integration, E2E, property, mutation, fuzz, fault, simulation, performance and architecture tests proportionate to risk. AC-070: Seed a duplicate, stale display and broken authorization check. Independent tests detect all three and retain minimal reproductions. CI reports results per test layer named in R-070, and a layer without results shows as not run. Trace: R-070 -> AC-070 -> build.

- R-071: Use dkstack, protected acceptance tests, TDD, autonomous repair, CI, independent review and human approval of critical changes. AC-071: Inspect PR evidence for initial failure, passing rerun, unchanged protected expectations and independent review. Missing critical approval prevents merge. Trace: R-071 -> AC-071 -> review.

- R-072: Keep short ADRs for consequential decisions. AC-072: Inspect each consequential change for alternatives, evidence, consequences, revisit trigger and link to superseded decisions where applicable. Trace: R-072 -> AC-072 -> review.

- R-073: Keep SPEC.md authoritative with focused supporting documents. AC-073: Resolve every reference in the revision. A link to a document not yet written is marked planned. Every decision maps to one stable requirement and acceptance ID. No secondary document silently overrides scope. Trace: R-073 -> AC-073 -> review.

## 6. High-level architecture and codebase context

Greenfield specification. No T1Dy repository state or existing implementation is assumed. The phone owns ingestion, local history and policy. Wear receives phone observations and retains a bounded cache plus pending actions. The optional Go service stores authorized replicas and serves the React dashboard. The web session has read-only privileges. Local monitoring never waits on these clients.

Planned supporting documents. None is written yet. Until one exists, this file alone defines behavior, and none may override it (C-003).

| Read when working on | Supporting document |
| --- | --- |
| Data contracts, synchronization, alert semantics | `ARCHITECTURE.md` (planned) |
| Interaction, accessibility, analysis and visual exploration | `UX.md` (planned) |
| Permissions, encryption, recovery and release trust | `SECURITY.md` (planned) |
| Acceptance evidence, test devices and failure scenarios | `TESTING.md` (planned) |
| Prototype gates, slices and decision records | `DELIVERY.md` (planned) |

## 7. High-level implementation sequence

After separate authorization, validate uncertain platform behavior and explore visuals. Deliver a trustworthy phone glance, then continuity and recovery, then paired watch workflows. Expand historical analysis, extensions and private sharing only as their prerequisites are verified. DELIVERY.md (planned) will propose release boundaries. A failed prototype changes the affected design before production work.

## 8. Evidence-based definition of done

Each slice must identify its applicable AC IDs, demonstrate outcomes through the evidence method named in section 5, preserve prior results and document residual risk. Reopen persisted state after failure and compare exports independently. An omitted or unrun test never counts as a pass. Claim complete product scope only when AC-001 through AC-073 have evidence for the same compatible release set.

Specification readiness requires answers to Q1–Q8, resolved findings, independent review of the exact revision and explicit owner approval of that revision. Approval alone does not authorize implementation.

## Terminology changes

- **Observation** means one source reading at its original sample time. Receipt, processing and synchronization have distinct times.
- **Freshness** describes the observation. **Connectivity** describes a transport. Neither proves the other.
- **Episode** groups occurrences of one alert condition until resolved. Acknowledgment records an action, never a clinical outcome.
- **AGP** means ambulatory glucose profile. **GMI** means glucose management indicator. Both are retrospective.
- **Critical change** covers changes to source integrity, freshness, alerts, storage loss, recovery, authorization, privacy, signing and their acceptance tests. R-071 requires human approval for these.
- **Critical alert** is a runtime alert that automations and plugins cannot suppress (R-019). The set is open (Q5).

## Research evidence and references

Design inputs from the 16 December 2026 conversation and platform audit. Links accessed 16 December 2026. Recheck at feasibility time. These sources establish constraints, not evidence that T1Dy works.

- [Dexcom G7 sharing](https://www.dexcom.com/faqs/how-do-i-share-my-dexcom-g7-glucose-data-with-followers) explains connectivity and primary display guidance. It does not document a supported third-party Share contract.
- [Android periodic work](https://developer.android.com/reference/androidx/work/PeriodicWorkRequest) and [foreground timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout) constrain scheduling. No guaranteed polling interval is assumed.
- [Wear communication](https://developer.android.com/training/wearables/data/overview), [notifications](https://developer.android.com/training/wearables/notifications) and [packaging](https://developer.android.com/training/wearables/packaging) inform pairing, duplicate prevention and independent updates.
- [Health Connect integration](https://developer.android.com/codelabs/health-connect) and [write guidance](https://developer.android.com/health-and-fitness/health-connect/write-data) inform permission checks and ownership.
- [dk-spec](https://github.com/daniel-kindl/dkstack/tree/main/skills/dk-spec) provides the specification and review workflow.

## Revision history

| Version | Status | Author/date | Changed IDs/reason | Snapshot | Independent review | Owner approval |
| --- | --- | --- | --- | --- | --- | --- |
| 0.1 | DRAFT | Codex 2026-12-16 | R-001–073 initial consolidation | not kept | changes requested | none |
| 0.2 | DRAFT | Codex 2026-12-16 | D-006, 014, 028, 069 sequencing and feasibility clarification | not kept | changes requested (Codex, Gemini, Claude) | none |
| 0.3 | BLOCKED on Q1–Q8 | Claude 2026-12-16 | Self-contained evidence methods; Q5–Q8 added; Q dependencies tagged; AC-002, 004, 011, 014, 016, 018, 019, 021–023, 025–027, 030–032, 036, 038, 041, 043, 046, 049, 052, 058, 060, 065, 067, 070, 073 tightened; critical term split | git history of SPEC.md | approved (Codex, Gemini, Claude) | none |
