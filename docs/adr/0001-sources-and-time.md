# 0001: Sources behind an interface, and one place for the time rules

Status: accepted, 2026-12-30
Requirements: R-001, R-030, R-038, R-042, Q1, Q6

## Context

T1Dy must never show an old reading as a current one. The Share API is unofficial
and can change or stop. The phone clock can be wrong.

## Decision

- `:core` is a plain JVM module with the rules and the interfaces: source, store,
  clock. It cannot depend on Android. `:share` is the Share adapter. `:app` has
  the storage, the platform parts and the screens.
- A source gives samples or a named failure, never an exception. An unknown
  failure stays "Reason unknown".
- One function decides the main screen from its inputs. A current value exists
  only in the state `Current`, so no other state can show one by mistake.
- The time rules of Q1 and Q6: current up to exactly 10 minutes. A sample more
  than 5 minutes ahead, or without a time, goes into a separate table.
- A quarantined sample that arrives again with a time in order is accepted.
  Otherwise the readings from before a clock correction would stay hidden.
- **Clock set back.** T1Dy stores the last trusted time together with the time
  since the start of the phone. It counts from there, and this time never runs
  backwards, so an old reading does not become current again. A difference of
  more than 1 minute shows "Phone clock looks wrong".
- **Clock corrected.** Only when the answer of the server shows that the trusted
  time was ahead does T1Dy take the phone time again. Without a server time, a
  new reading that fits the clock has to do.
- **Slow clock.** After a sample more than 5 minutes ahead, or a server time more
  than 5 minutes ahead, no reading is current until an answer shows neither. This
  also holds offline and after a restart of the app.
- **Restart of the phone.** The time since the start is lost, so a stored reading
  is not current until the source answers.
- A fetch runs on when the app is hidden, so that a rejected login is not lost.
- One limit of 30 seconds covers a whole fetch. The platform has no limit for a
  DNS lookup, so each request has its own thread that T1Dy can leave behind.

## Alternatives

- Trust the phone clock: a clock that is set back shows an old reading as new.
- Use only the time of the server: no use when the phone is offline. As a second
  opinion it is part of the decision. Share sends it (checked on 2026-12-30).
- OkHttp: one more dependency, for three requests.

## Consequences

- A phone clock that is up to 5 minutes slow makes a reading look up to 5 minutes
  younger. Q6 accepts this.
- One wrong future sample from Share hides the reading until its time is less
  than 5 minutes ahead. That is the safe side.

Revisit when: slice 2 fetches in the background, or Share sends a wrong time.
