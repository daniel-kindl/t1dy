# 0003: The Share login on the phone

Status: accepted, 2026-12-30
Requirements: R-026, R-038

## Context

Share has no tokens for other apps. A session ends after about a day, and the next
one needs the password again.

## Decision

- T1Dy checks a login with Share before it stores it.
- The user name and the password are in one file, encrypted like the database key
  ([0002](0002-encrypted-readings.md)) with a Keystore key of its own. A logout
  deletes the file and the key. The readings stay.
- The password is only in the request body, over HTTPS to one fixed address.
  T1Dy follows no redirect. Errors keep only their kind, because the address of a
  request has the session ID. T1Dy logs nothing of Share.
- After Share rejects a login, T1Dy does not send it again until the person logs
  in, also after a restart. More tries could lock the account.
- The password field is not part of the saved state of the app.

## Alternatives

- Store only the session: the person would log in every day, and readings would
  stop at night.
- Ask for the fingerprint before each use: a fetch in the background (slice 2)
  could not read the password.

## Consequences

- T1Dy has one owner (A-001), so a reading does not say which account it came
  from. After a login with another account, the readings of the first one stay,
  and a current one shows until it is 10 minutes old. Before T1Dy supports more
  than one person, readings need an account.
- Someone who controls the unlocked phone and its system can get the password.

Revisit when: Dexcom offers an official login for other apps.
